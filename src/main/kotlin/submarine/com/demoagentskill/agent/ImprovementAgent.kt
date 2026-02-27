package submarine.com.demoagentskill.agent

import com.fasterxml.jackson.annotation.JsonClassDescription
import com.fasterxml.jackson.annotation.JsonPropertyDescription
import com.openai.client.OpenAIClient
import com.openai.models.chat.completions.ChatCompletionCreateParams
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import submarine.com.demoagentskill.model.ImprovementResponse
import submarine.com.demoagentskill.model.ImprovementType
import submarine.com.demoagentskill.service.ChunkingService
import submarine.com.demoagentskill.skill.AgentSkill
import submarine.com.demoagentskill.skill.SkillResult
import submarine.com.demoagentskill.tool.LoadDocumentTool

/**
 * Агент классификации доработок.
 *
 * Порядок работы:
 *  1. Agentic loop: LLM вызывает load_document через tool_call.
 *     Мы читаем файл и НЕ отдаём текст обратно в LLM — экономим токены.
 *  2. ChunkingService разбивает текст на чанки — без LLM.
 *  3. Агент сам вызывает скилы по порядку (@Order):
 *     - @Order(1) DocumentAnalysisTool — per-chunk TECHNICAL/BUSINESS
 *     - @Order(2) SummarySkill         — текстовое резюме
 *  4. Тип определяется majority vote по результатам DocumentAnalysisTool.
 *  5. Explanation берётся из SummarySkill.
 */
@Component
class ImprovementAgent(
    private val openAiClient: OpenAIClient,
    private val loadDocumentTool: LoadDocumentTool,
    private val chunkingService: ChunkingService,
    // Spring инжектит все реализации AgentSkill отсортированные по @Order
    private val skills: List<AgentSkill>
) {
    private val logger = KotlinLogging.logger {}

    @Value("\${ollama.model}")
    private lateinit var model: String

    private val maxIterations = 5

    private val loadingSystemPrompt = """
        Ты агент загрузки документов.
        Твоя единственная задача: вызови функцию LoadDocumentRequest,
        передав ей имя файла которое указал пользователь.
        Не добавляй путей и папок — только имя файла как оно есть.
    """.trimIndent()

    // ── Точка входа ──────────────────────────────────────────────────────────────

    fun analyze(fileName: String): ImprovementResponse {
        logger.info { "Начинаю анализ документа: $fileName" }

        // Шаг 1: LLM через tool_call говорит "загрузи файл" → мы читаем его сами
        val documentContent = runLoadingLoop(fileName)
        logger.info { "Документ загружен, размер: ${documentContent.length} символов" }

        // Шаг 2: разбиваем на чанки сами — без LLM
        val chunks = chunkingService.execute(documentContent)
        logger.info { "Документ разбит на ${chunks.size} чанков" }

        // Шаг 3: вызываем скилы по порядку @Order — МЫ управляем, не LLM
        logger.info { "Запускаю ${skills.size} скилов: ${skills.map { it.name }}" }
        val skillResults = skills.map { skill -> skill.execute(chunks) }
        logger.info { "Все скилы завершены" }

        // Шаг 4: тип — majority vote по меткам DocumentAnalysisTool
        val type = extractTypeByMajority(skillResults)
        logger.info { "Majority vote результат: $type" }

        // Шаг 5: объяснение — берём из SummarySkill, фолбэк на classification
        val explanation = skillResults.find { it.skillName == "summary" }?.output
            ?: skillResults.find { it.skillName == "classification" }?.output
            ?: "Объяснение недоступно"

        logger.info { "Анализ завершён. Тип: $type" }
        return ImprovementResponse(
            type = type,
            explanation = explanation,
            skillResults = skillResults
        )
    }

    // ── Agentic loop для загрузки документа ──────────────────────────────────────

    /**
     * Запускает agentic loop: LLM получает tool definition и решает вызвать load_document.
     *
     * SDK 4.x: builder накапливает историю через addMessage().
     * .addTool(Class) — SDK сам строит JSON Schema из Jackson-аннотаций на классе.
     *
     * После того как LLM вызвала tool_call — мы загружаем файл и СРАЗУ возвращаем.
     * Текст документа в LLM не уходит → токены не тратим.
     */
    private fun runLoadingLoop(fileName: String): String {
        logger.info { "Запускаю agentic loop для загрузки файла: $fileName" }
        // Builder используем как накопитель истории — добавляем сообщения в цикле
        val paramsBuilder = ChatCompletionCreateParams.builder()
            .model(model)
            .addTool(LoadDocumentRequest::class.java)  // SDK генерирует схему из аннотаций
            .addSystemMessage(loadingSystemPrompt)
            .addUserMessage("Загрузи документ: $fileName")

        for (iteration in 1..maxIterations) {
            logger.info { "Agentic loop итерация $iteration/$maxIterations" }
            val response = openAiClient.chat().completions().create(paramsBuilder.build())
            val message = response.choices().first().message()

            // Добавляем ответ ассистента в историю для следующей итерации
            paramsBuilder.addMessage(message)

            val toolCalls = message.toolCalls().orElse(emptyList())

            // LLM не вызвала tool — ответила текстом, выходим
            if (toolCalls.isEmpty()) {
                logger.info { "LLM ответила текстом без tool_call, выхожу из loop" }
                break
            }

            for (toolCall in toolCalls) {
                val fn = toolCall.asFunction()

                // Имя функции = имя класса LoadDocumentRequest
                if (fn.function().name() == LoadDocumentRequest::class.simpleName) {
                    // SDK десериализует JSON-аргументы tool_call в наш класс
                    val request = fn.function().arguments(LoadDocumentRequest::class.java)
                    logger.info { "LLM вызвала tool_call: LoadDocumentRequest(fileName=${request.fileName})" }

                    // Загружаем файл и сразу возвращаем — LLM содержимое не видит
                    return loadDocumentTool.execute(request.fileName)
                }
            }
        }

        // Fallback: LLM не вызвала инструмент за maxIterations — загружаем сами
        logger.info { "Fallback: LLM не вызвала инструмент за $maxIterations итераций, загружаю файл напрямую" }
        return loadDocumentTool.execute(fileName)
    }

    // ── Majority vote по результатам DocumentAnalysisTool ────────────────────────

    /**
     * Считает голоса TECHNICAL и BUSINESS из построчного вывода скила "classification".
     *
     * Формат вывода DocumentAnalysisTool:
     *   "Фрагмент 1: TECHNICAL
     *    Фрагмент 2: BUSINESS
     *    Фрагмент 3: TECHNICAL"
     *
     * При равенстве побеждает TECHNICAL.
     */
    private fun extractTypeByMajority(skillResults: List<SkillResult>): ImprovementType {
        val output = skillResults
            .find { it.skillName == "classification" }?.output
            ?: return ImprovementType.BUSINESS

        val lines = output.split("\n").filter { it.isNotBlank() }
        val technical = lines.count { it.contains("TECHNICAL") }
        val business = lines.count { it.contains("BUSINESS") }

        return if (technical >= business) ImprovementType.TECHNICAL else ImprovementType.BUSINESS
    }

}

// ── Параметры tool call для функции load_document ────────────────────────────────

/**
 * SDK 4.x читает аннотации и автоматически строит JSON Schema для tool calling.
 * Имя функции в tool_call будет "LoadDocumentRequest" (имя класса).
 *
 * Аннотации из com.fasterxml.jackson (Jackson 2.x) — SDK тянет их как зависимость.
 */
@JsonClassDescription("Загружает markdown-документ из папки docs/ по имени файла")
class LoadDocumentRequest {

    @JsonPropertyDescription("Имя .md файла без пути. Пример: feature-request.md")
    var fileName: String = ""
}
