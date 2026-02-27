package submarine.com.demoagentskill.skill

import com.openai.client.OpenAIClient
import com.openai.models.chat.completions.ChatCompletionCreateParams
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component

/**
 * Скил создания краткого текстового резюме документа.
 *
 * @Order(2) — запускается ВТОРЫМ, после DocumentAnalysisTool.
 * Получает чанки, делает один LLM-вызов и возвращает резюме на русском.
 * Классификацией (TECHNICAL/BUSINESS) не занимается — это делает агент
 * на основе результатов DocumentAnalysisTool (majority vote).
 */
@Order(2)
@Component
class SummarySkill(
    private val openAiClient: OpenAIClient
) : AgentSkill {
    private val logger = KotlinLogging.logger {}

    @Value("\${ollama.model}")
    private lateinit var model: String

    override val name = "summary"
    override val description = "Создаёт краткое текстовое резюме документа"

    /** Лимит символов — защита от перерасхода токенов */
    private val maxInputChars = 3000

    private val systemPrompt = """
        Ты аналитик документов. Тебе дадут фрагменты текста описания доработки ПО.
        Напиши краткое резюме в 3-5 предложениях на русском языке.
        Укажи: о чём документ, что предлагается сделать, какова цель изменений.
        Отвечай только резюме — без вступлений и лишних пояснений.
    """.trimIndent()

    /**
     * Склеивает чанки → один LLM-вызов → возвращает текстовое резюме.
     * Используем новый builder API (4.x): .addSystemMessage() / .addUserMessage()
     */
    override fun execute(chunks: List<String>): SkillResult {
        logger.info { "Скил [$name]: начинаю суммаризацию ${chunks.size} чанков" }
        // Склеиваем все чанки, обрезаем если слишком большой текст
        val combinedText = chunks.joinToString("\n\n").take(maxInputChars)
        logger.info { "Скил [$name]: объединённый текст ${combinedText.length} символов (лимит $maxInputChars)" }

        val params = ChatCompletionCreateParams.builder()
            .model(model)
            .addSystemMessage(systemPrompt)
            .addUserMessage("Документ:\n\n$combinedText")
            .build()

        val summary = openAiClient.chat().completions().create(params)
            .choices().first().message().content().orElse("Резюме недоступно")

        logger.info { "Скил [$name]: резюме сгенерировано, длина ${summary.length} символов" }
        return SkillResult(skillName = name, output = summary)
    }
}
