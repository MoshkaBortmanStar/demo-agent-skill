package submarine.com.demoagentskill.model

import submarine.com.demoagentskill.skill.SkillResult

/**
 * Ответ агента клиенту.
 *
 * @property type         итоговый тип доработки — извлекается из результата classification скила
 * @property explanation  объяснение от LLM почему такой тип
 * @property skillResults результаты всех выполненных скилов (classification, summary, и др.)
 */
data class ImprovementResponse(
    val type: ImprovementType,
    val explanation: String,
    val skillResults: List<SkillResult>
)
