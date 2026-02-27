package submarine.com.demoagentskill.tool

import com.openai.client.OpenAIClient
import com.openai.models.chat.completions.ChatCompletionCreateParams
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import submarine.com.demoagentskill.skill.AgentSkill
import submarine.com.demoagentskill.skill.SkillResult

/**
 * Скил классификации каждого чанка по отдельности.
 *
 * @Order(1) — запускается ПЕРВЫМ среди всех скилов.
 * Результат: построчный список "Фрагмент N: TECHNICAL/BUSINESS"
 * Финального summary-вызова здесь НЕТ — это задача агента (majority vote).
 * SummarySkill (@Order 2) запускается следующим и делает текстовое резюме.
 */
@Order(1)
@Component
class DocumentAnalysisTool(
    private val openAiClient: OpenAIClient
) : AgentSkill {
    private val logger = KotlinLogging.logger {}

    @Value("\${ollama.model}")
    private lateinit var model: String

    override val name = "classification"
    override val description = "Классифицирует каждый чанк как TECHNICAL или BUSINESS"

    // Промпт для анализа одного чанка — модель отвечает строго одним словом
    private val systemPrompt = """
        Ты анализируешь фрагмент текста требований к доработке ПО.
        Определи: этот фрагмент скорее ТЕХНИЧЕСКИЙ или БИЗНЕСОВЫЙ?

        TECHNICAL — код, архитектура, API, БД, инфраструктура, CI/CD, рефакторинг.
        BUSINESS  — функциональность для пользователей, бизнес-процессы, UI/UX, отчёты.

        Ответь СТРОГО одним словом: TECHNICAL или BUSINESS.
    """.trimIndent()

    /**
     * Анализирует каждый чанк отдельным вызовом LLM.
     * Возвращает построчный список оценок — агент сделает majority vote.
     */
    override fun execute(chunks: List<String>): SkillResult {
        logger.info { "Скил [$name]: начинаю классификацию ${chunks.size} чанков" }
        val chunkResults = chunks.mapIndexed { index, chunk ->
            val label = classifyChunk(index + 1, chunk)
            logger.info { "Скил [$name]: Фрагмент ${index + 1} → $label" }
            "Фрагмент ${index + 1}: $label"
        }

        val result = SkillResult(
            skillName = name,
            output = chunkResults.joinToString("\n")
        )
        logger.info { "Скил [$name]: классификация завершена" }
        return result
    }

    /**
     * Один LLM-вызов на один чанк.
     * Используем новый builder API (4.x): .addSystemMessage() / .addUserMessage()
     */
    private fun classifyChunk(number: Int, chunk: String): String {
        val params = ChatCompletionCreateParams.builder()
            .model(model)
            .addSystemMessage(systemPrompt)
            .addUserMessage("Фрагмент #$number:\n\n$chunk")
            .build()

        val answer = openAiClient.chat().completions().create(params)
            .choices().first().message().content().orElse("BUSINESS")
            .trim().uppercase()

        return if (answer.contains("TECHNICAL")) "TECHNICAL" else "BUSINESS"
    }
}
