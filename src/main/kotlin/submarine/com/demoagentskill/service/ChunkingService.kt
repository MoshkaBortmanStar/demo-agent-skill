package submarine.com.demoagentskill.service

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service

/**
 * Сервис разбивки текста на чанки.
 *
 * Вызывается агентом НАПРЯМУЮ (не через LLM tool_call) — экономим токены.
 * Размер чанка задаётся в application.yml → agent.chunk-size.
 */
@Service
class ChunkingService {

    @Value("\${agent.chunk-size}")
    var chunkSize: Int = 500

    /**
     * Разбивает [text] на чанки по [chunkSize] символов.
     * Старается не резать слова — ищет последний пробел внутри окна.
     *
     * @param text исходный текст (содержимое MD-файла)
     * @return список непустых чанков
     */
    fun execute(text: String): List<String> {
        if (text.length <= chunkSize) return listOf(text)

        val chunks = mutableListOf<String>()
        var start = 0

        while (start < text.length) {
            val end = minOf(start + chunkSize, text.length)

            // Ищем последний пробел в окне, чтобы не резать слово посередине
            val breakPoint = if (end < text.length) {
                val lastSpace = text.lastIndexOf(' ', end)
                if (lastSpace > start) lastSpace else end
            } else {
                end
            }

            val chunk = text.substring(start, breakPoint).trim()
            if (chunk.isNotBlank()) chunks.add(chunk)

            start = breakPoint + 1
        }

        return chunks
    }
}
