# Память технического писателя

## Проект: demo-agent-skill

Документация создана: 2026-02-26. Файл: ARCHITECTURE.md (корень проекта).

### Стек
Kotlin 2.2.21 + Spring Boot 4.0.3 + OpenAI Java SDK 4.23.0 + Ollama (локальный LLM).
Сборка: Gradle 9.3.1, JVM 17.

### Архитектура
Паттерн "Агент со Скилами". Слои: Controller → Agent → Skill/Tool → Service/Config.
LLM управляет только загрузкой документа (agentic loop, max 5 итераций).
Анализ (чанкинг, классификация, резюмирование, majority vote) — само приложение.

### Ключевые файлы
- Точка входа: `src/main/kotlin/submarine/com/demoagentskill/DemoAgentSkillApplication.kt`
- Агент-оркестратор: `src/main/kotlin/submarine/com/demoagentskill/agent/ImprovementAgent.kt`
- REST API: `src/main/kotlin/submarine/com/demoagentskill/controller/ImprovementController.kt`
- Конфигурация: `src/main/resources/application.yml`
- Пример документа: `src/main/resources/docs/example-technical.md`

### Эндпоинт
POST /api/improvements — принимает `{fileName}`, возвращает `{type, explanation, chunks, skillResults}`.

### Скилы (реализуют AgentSkill)
- `DocumentAnalysisTool` @Order(1) — классифицирует каждый чанк (TECHNICAL/BUSINESS)
- `SummarySkill` @Order(2) — резюмирует документ на русском

### Особенности
- Документы хранятся в `classpath:docs/`
- Защита от path traversal в LoadDocumentTool
- Chunk-size = 500 символов (настраивается)
- При равенстве голосов majority vote выбирает TECHNICAL
