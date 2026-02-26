package submarine.com.demoagentskill.tool

import org.springframework.core.io.ClassPathResource
import org.springframework.stereotype.Component

/*
*  * LLM-тул загрузки документа по имени файла.
 *
 * Это инструмент который LLM вызывает через tool_call.
 * LLM получает fileName → наш код читает файл из resources/docs/ → возвращает контент LLM.
 *
 * Документы должны лежать в: src/main/resources/docs.md
* */
@Component
class LoadDocumentTool {

    // ── Метаданные функции — модель читает их чтобы понять как вызывать ──────────

    val name = "load_document"

    val description = """
        Загружает содержимое markdown-документа по имени файла.
        Файлы хранятся в папке docs/. Передай только имя файла с расширением.
        Пример: load_document("feature-request.md")
    """.trimIndent()

    val parametersSchema: Map<String, Any> = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "fileName" to mapOf(
                "type" to "string",
                "description" to "Имя .md файла для загрузки. Пример: feature-request.md"
            )
        ),
        "required" to listOf("fileName")
    )

    // ── Логика выполнения ────────────────────────────────────────────────────────

    /**
     * Загружает MD-файл из classpath:docs/[fileName].
     *
     * Вызывается агентом когда LLM возвращает tool_call с name="load_document".
     *
     * @param fileName имя файла, пришедшее из аргументов tool_call
     * @return содержимое файла в виде строки
     * @throws IllegalArgumentException если файл не найден
     */
    fun execute(fileName: String): String {
        // Защита от path traversal: не позволяем выйти за пределы docs/
        val safeName = fileName.replace("..", "").replace("/", "").replace("\\", "")

        val resource = ClassPathResource("docs/$safeName")

        require(resource.exists()) {
            "Документ '$safeName' не найден в папке resources/docs/"
        }

        return resource.inputStream.bufferedReader(Charsets.UTF_8).readText()
    }
}




