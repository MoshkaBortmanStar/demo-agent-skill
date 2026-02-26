package submarine.com.demoagentskill.model

/**
 * Входящий запрос от клиента.
 *
 * @property fileName имя .md файла из папки resources/docs/
 *                    Пример: "feature-request.md"
 */
data class ImprovementRequest(
    val fileName: String
)
