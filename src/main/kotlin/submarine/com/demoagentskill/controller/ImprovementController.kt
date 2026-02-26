package submarine.com.demoagentskill.controller

import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import submarine.com.demoagentskill.agent.ImprovementAgent
import submarine.com.demoagentskill.model.ImprovementRequest
import submarine.com.demoagentskill.model.ImprovementResponse

/**
 * REST контроллер — единственная точка входа в приложение.
 *
 * POST /api/improvements
 * Body: { "fileName": "feature-request.md" }
 *
 * Документы должны лежать в: src/main/resources/docs/
 */
@RestController
@RequestMapping("/api/improvements")
class ImprovementController(
    private val improvementAgent: ImprovementAgent
) {

    /**
     * Принимает имя файла, запускает агент и возвращает классификацию.
     *
     * @param request содержит fileName — имя .md файла из resources/docs/
     * @return тип доработки (TECHNICAL/BUSINESS), объяснение и список чанков
     */
    @PostMapping
    fun analyze(@RequestBody request: ImprovementRequest): ResponseEntity<ImprovementResponse> {
        val response = improvementAgent.analyze(request.fileName)
        return ResponseEntity.ok(response)
    }
}
