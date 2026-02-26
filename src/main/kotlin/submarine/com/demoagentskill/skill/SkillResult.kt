package submarine.com.demoagentskill.skill

/**
 * Результат выполнения скила.
 *
 * @property skillName имя скила который сгенерировал этот результат
 * @property output    текстовый результат работы скила
 */
data class SkillResult(
    val skillName: String,
    val output: String
)
