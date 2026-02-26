package submarine.com.demoagentskill.config

import com.openai.client.OpenAIClient
import com.openai.client.okhttp.OpenAIOkHttpClient
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * Конфигурация OpenAI-клиента для работы с Ollama.
 *
 * Ollama запускает OpenAI-совместимый HTTP-сервер (endpoint /v1),
 * поэтому стандартный openai-java SDK работает с ним без изменений —
 * достаточно переопределить baseUrl.
 */
@Configuration
class OllamaConfig {

    /** Базовый URL Ollama-сервера, задаётся в application.yml */
    @Value("\${ollama.base-url}")
    private lateinit var baseUrl: String

    /** API-ключ (Ollama его игнорирует, но SDK требует непустое значение) */
    @Value("\${ollama.api-key}")
    private lateinit var apiKey: String

    /**
     * Создаём OpenAI-клиент, направленный на локальный Ollama-сервер.
     * OpenAIOkHttpClient — реализация на базе OkHttp, входит в com.openai:openai-java.
     */
    @Bean
    fun openAiClient(): OpenAIClient =
        OpenAIOkHttpClient.builder()
            .apiKey(apiKey)      // произвольный ключ — Ollama не проверяет
            .baseUrl(baseUrl)    // http://localhost:11434/v1
            .build()
}
