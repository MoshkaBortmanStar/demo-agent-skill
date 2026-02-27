 # Документация проекта: demo-agent-skill

## 1. Обзор проекта

### 1.1 Описание

**demo-agent-skill** — это демонстрационное Spring Boot приложение, реализующее агентную систему на основе LLM для автоматической классификации документов с описанием доработок программного обеспечения. Агент определяет, является ли описанная доработка технической (TECHNICAL) или бизнесовой (BUSINESS).

Проект демонстрирует паттерн "агент со скилами" (Agent Skills Pattern), где LLM управляет загрузкой документа через механизм tool calling, а дальнейший анализ выполняется самим приложением через набор скилов без передачи полного содержимого документа в LLM — это позволяет экономить токены.

### 1.2 Проблема

При разработке ПО поступают заявки на доработки различного характера: одни касаются технической реализации (архитектура, код, инфраструктура), другие — бизнес-функциональности (UX, бизнес-процессы, отчёты). Ручная классификация требует времени аналитика. Данный проект автоматизирует этот процесс с помощью LLM.

### 1.3 Цели и задачи

- Автоматически классифицировать документы с описанием доработок ПО на два типа: TECHNICAL и BUSINESS
- Генерировать краткое текстовое резюме документа на русском языке
- Демонстрировать паттерн агентного вызова инструментов (agentic tool calling loop)
- Демонстрировать паттерн разбиения на скилы с сортировкой по порядку выполнения (@Order)
- Экономить токены LLM: документ не передаётся в модель целиком — используются чанки и majority vote

### 1.4 Целевая аудитория

- Разработчики, изучающие паттерны интеграции LLM в Spring Boot приложения
- Команды, желающие автоматизировать классификацию технической документации
- Аналитики и менеджеры продуктов, работающие с потоком заявок на доработки

### 1.5 Ключевые функции

- Приём имени Markdown-файла через REST API
- Загрузка документа с защитой от path traversal атак
- Разбивка текста на чанки без участия LLM (с учётом границ слов)
- Классификация каждого чанка отдельным LLM-вызовом (DocumentAnalysisTool)
- Определение итогового типа методом majority vote
- Генерация краткого резюме документа (SummarySkill)
- Возврат полного результата: тип, объяснение, чанки, результаты скилов

### 1.6 Технологический стек

| Компонент | Технология | Версия |
|---|---|---|
| Язык программирования | Kotlin | 2.2.21 |
| Платформа | JVM | Java 17 |
| Фреймворк | Spring Boot | 4.0.3 |
| Веб-слой | Spring MVC (WebMVC) | 4.0.3 |
| Сборщик | Gradle | 9.3.1 |
| LLM SDK | OpenAI Java SDK | 4.23.0 |
| HTTP-клиент (внутри SDK) | OkHttp | (транзитивно) |
| Сериализация JSON | Jackson + jackson-module-kotlin | (транзитивно) |
| LLM-провайдер (локальный) | Ollama (OpenAI-compatible API) | любая версия |
| Модель по умолчанию | gpt-oss:20b (через Ollama) | — |
| Тестирование | JUnit 5 + Spring Boot Test | 4.0.3 |

---

## 2. Архитектура

### 2.1 Архитектурный паттерн

Проект реализует **слоистую (Layered) архитектуру** в сочетании с **паттерном Агент со Скилами (Agent + Skills Pattern)**:

- **Controller Layer** — принимает HTTP-запросы, делегирует агенту
- **Agent Layer** — оркестрирует процесс: управляет agentic loop, вызывает скилы, агрегирует результаты
- **Skill Layer** — набор специализированных способностей агента (классификация, резюмирование), реализованных через интерфейс `AgentSkill`
- **Tool Layer** — низкоуровневые инструменты: загрузка файлов, вызовы LLM
- **Service Layer** — вспомогательные сервисы (разбивка на чанки)
- **Config Layer** — конфигурация внешних клиентов (OpenAI/Ollama)

Ключевая особенность архитектуры: **LLM управляет только загрузкой документа** (через tool calling loop). Все остальные шаги — разбивка на чанки, запуск скилов, majority vote — выполняет **само приложение**, не LLM. Это позволяет снизить расход токенов и сохранить предсказуемость поведения.

### 2.2 Компоненты системы

| Компонент | Класс | Ответственность |
|---|---|---|
| REST-контроллер | `ImprovementController` | Принимает POST /api/improvements, делегирует агенту |
| Агент | `ImprovementAgent` | Оркестрирует весь процесс анализа документа |
| Скил классификации | `DocumentAnalysisTool` | Классифицирует каждый чанк как TECHNICAL/BUSINESS (@Order 1) |
| Скил резюмирования | `SummarySkill` | Создаёт текстовое резюме документа (@Order 2) |
| Инструмент загрузки | `LoadDocumentTool` | Читает MD-файл из classpath:docs/ |
| Сервис чанкинга | `ChunkingService` | Разбивает текст на фрагменты заданного размера |
| Конфигурация | `OllamaConfig` | Создаёт бин OpenAIClient, направленный на Ollama |
| Модели | `ImprovementRequest/Response`, `ImprovementType` | DTO запроса/ответа и перечисление типов |
| Интерфейс скила | `AgentSkill` | Контракт для всех скилов агента |
| Результат скила | `SkillResult` | DTO результата выполнения скила |

### 2.3 Диаграмма архитектуры

```mermaid
graph TB
    Client["HTTP-клиент\ncurl / Postman"] -->|"POST /api/improvements\n{fileName}"| Controller

    subgraph "Spring Boot Application"
        Controller[ImprovementController] -->|fileName| Agent

        subgraph "Agent Layer"
            Agent[ImprovementAgent\nОркестратор]
        end

        subgraph "Skill Layer (упорядочены по @Order)"
            Skill1["DocumentAnalysisTool\n@Order(1)\nКлассификация чанков"]
            Skill2["SummarySkill\n@Order(2)\nРезюмирование"]
        end

        subgraph "Tool Layer"
            LoadTool[LoadDocumentTool\nЗагрузка файлов]
        end

        subgraph "Service Layer"
            Chunking[ChunkingService\nРазбивка на чанки]
        end

        subgraph "Config Layer"
            Config[OllamaConfig\nСоздание OpenAIClient]
        end
    end

    subgraph "Внешние зависимости"
        Ollama[Ollama LLM Server\nlocalhost:11434/v1\nOpenAI-compatible API]
        Docs[resources/docs/\nMarkdown-файлы]
    end

    Agent -->|Agentic loop: tool_call| Ollama
    Agent -->|execute chunks| Skill1
    Agent -->|execute chunks| Skill2
    Skill1 -->|classifyChunk| Ollama
    Skill2 -->|summarize| Ollama
    Agent -->|execute fileName| LoadTool
    LoadTool -->|читает файл| Docs
    Agent -->|execute text| Chunking
    Config -->|bean| Agent
    Config -->|bean| Skill1
    Config -->|bean| Skill2
```

### 2.4 Потоки данных

**Входной поток:**
```
HTTP POST /api/improvements
  → { "fileName": "example-technical.md" }
  → ImprovementController
  → ImprovementAgent.analyze(fileName)
```

**Внутренний поток обработки:**
```
ImprovementAgent
  1. runLoadingLoop(fileName)
     → OpenAI API (Ollama): системный промпт + tool definition
     → LLM возвращает tool_call: LoadDocumentRequest(fileName)
     → LoadDocumentTool.execute(fileName)
     → читает classpath:docs/{fileName}
     → возвращает текст документа (НЕ передаётся в LLM)

  2. ChunkingService.execute(documentContent)
     → разбивает текст на чанки по 500 символов
     → возвращает List<String>

  3. DocumentAnalysisTool.execute(chunks)  [@Order(1)]
     → для каждого чанка: один LLM-вызов → TECHNICAL/BUSINESS
     → возвращает SkillResult("classification", "Фрагмент 1: TECHNICAL\n...")

  4. SummarySkill.execute(chunks)  [@Order(2)]
     → один LLM-вызов (объединённый текст до 3000 символов)
     → возвращает SkillResult("summary", "краткое резюме...")

  5. extractTypeByMajority(skillResults)
     → считает голоса из результата "classification"
     → TECHNICAL >= BUSINESS → TECHNICAL, иначе BUSINESS

  6. Составляет ImprovementResponse
```

**Выходной поток:**
```
ImprovementResponse {
  type: TECHNICAL | BUSINESS,
  explanation: "текст резюме от SummarySkill",
  chunks: ["фрагмент1", "фрагмент2", ...],
  skillResults: [
    { skillName: "classification", output: "Фрагмент 1: TECHNICAL\n..." },
    { skillName: "summary",        output: "Краткое резюме..." }
  ]
}
  → HTTP 200 OK (JSON)
```

---

## 3. Структура проекта

### 3.1 Дерево директорий

```
demo-agent-skill/
├── src/
│   ├── main/
│   │   ├── kotlin/
│   │   │   └── submarine/com/demoagentskill/
│   │   │       ├── DemoAgentSkillApplication.kt    # Точка входа, @SpringBootApplication
│   │   │       ├── agent/
│   │   │       │   └── ImprovementAgent.kt         # Ядро: оркестрация анализа документа
│   │   │       ├── config/
│   │   │       │   └── OllamaConfig.kt             # Конфигурация OpenAI-клиента для Ollama
│   │   │       ├── controller/
│   │   │       │   └── ImprovementController.kt    # REST: POST /api/improvements
│   │   │       ├── model/
│   │   │       │   ├── ImprovementRequest.kt       # DTO входящего запроса {fileName}
│   │   │       │   ├── ImprovementResponse.kt      # DTO ответа {type, explanation, chunks, skills}
│   │   │       │   └── ImprovementType.kt          # Enum: TECHNICAL | BUSINESS
│   │   │       ├── service/
│   │   │       │   └── ChunkingService.kt          # Разбивка текста на чанки (без LLM)
│   │   │       ├── skill/
│   │   │       │   ├── AgentSkill.kt               # Интерфейс скила агента
│   │   │       │   ├── SkillResult.kt              # DTO результата скила {skillName, output}
│   │   │       │   └── SummarySkill.kt             # @Order(2) Резюмирование через LLM
│   │   │       └── tool/
│   │   │           ├── DocumentAnalysisTool.kt     # @Order(1) Классификация чанков через LLM
│   │   │           └── LoadDocumentTool.kt         # Загрузка MD-файла из classpath
│   │   └── resources/
│   │       ├── application.yml                     # Конфигурация: Ollama URL, модель, chunk-size
│   │       └── docs/
│   │           └── example-technical.md            # Пример документа для тестирования
│   └── test/
│       └── kotlin/
│           └── submarine/com/demoagentskill/
│               └── DemoAgentSkillApplicationTests.kt  # Базовый контекст-тест
├── gradle/
│   └── wrapper/                                    # Gradle Wrapper (gradlew)
├── build.gradle                                    # Зависимости и плагины проекта
├── settings.gradle                                 # Имя проекта: demo-agent-skill
├── gradlew                                         # Скрипт сборки (Unix)
├── gradlew.bat                                     # Скрипт сборки (Windows)
├── .gitignore                                      # Исключения Git
└── HELP.md                                         # Ссылки на документацию Spring
```

### 3.2 Описание ключевых модулей

**`agent/ImprovementAgent.kt`**
Центральный компонент системы. Реализует двухфазный процесс:
1. Фаза загрузки (agentic loop): LLM получает определение инструмента `LoadDocumentRequest` и вызывает его через tool_call. Агент перехватывает вызов, загружает файл и немедленно прерывает цикл — содержимое документа в LLM не передаётся.
2. Фаза анализа: агент последовательно вызывает все реализации `AgentSkill` (отсортированные по `@Order`), затем применяет majority vote для определения итогового типа.

**`skill/` и `tool/` (DocumentAnalysisTool)`**
Оба пакета содержат реализации `AgentSkill`. Разделение на `skill/` и `tool/` — смысловое: `tool/` содержит инструменты низкоуровневого взаимодействия (файлы, классификация чанков), `skill/` — высокоуровневые способности (резюмирование). Обе группы реализуют один интерфейс и регистрируются одинаково.

**`service/ChunkingService.kt`**
Сервис без зависимостей от LLM. Разбивает текст на фрагменты заданного размера (`agent.chunk-size = 500`), стараясь не разрывать слова посередине — ищет последний пробел в пределах окна чанка.

**`config/OllamaConfig.kt`**
Создаёт бин `OpenAIClient` (из openai-java SDK), направленный на локальный Ollama-сервер (`http://localhost:11434/v1`). Ollama предоставляет OpenAI-совместимый API, поэтому SDK работает без модификаций.

---

## 4. Логика работы

### 4.1 Основной поток

```mermaid
flowchart TD
    Start([Клиент отправляет\nPOST /api/improvements]) --> A

    A["ImprovementController\nпринимает запрос {fileName}"] --> B

    subgraph "Agentic Loop (макс. 5 итераций)"
        B["Отправляем в LLM:\nсистемный промпт +\nопределение LoadDocumentRequest"] --> C
        C{LLM вернула\ntool_call?}
        C -- Да --> D["Извлекаем fileName\nиз аргументов tool_call"]
        C -- Нет\nили исчерпаны итерации --> E["Fallback:\nLoadDocumentTool.execute(fileName напрямую)"]
    end

    D --> F["LoadDocumentTool.execute(fileName)\nЗащита от path traversal\nЧтение classpath:docs/{fileName}"]
    E --> F

    F --> G["ChunkingService.execute(text)\nРазбивка на чанки по 500 символов\n(без LLM, без токенов)"]

    G --> H

    subgraph "Выполнение скилов (по @Order)"
        H["DocumentAnalysisTool @Order(1)\nДля каждого чанка: отдельный LLM-вызов\nОтвет: TECHNICAL или BUSINESS"] --> I
        I["SummarySkill @Order(2)\nОдин LLM-вызов для всего текста\nОтвет: резюме на русском"]
    end

    I --> J["Majority Vote:\nсчитаем TECHNICAL vs BUSINESS\nпо результатам classification"]

    J --> K{TECHNICAL\n>= BUSINESS?}
    K -- Да --> L["Тип: TECHNICAL"]
    K -- Нет --> M["Тип: BUSINESS"]

    L --> N["Составляем ImprovementResponse:\ntype + explanation + chunks + skillResults"]
    M --> N

    N --> End([Возврат HTTP 200\nJSON-ответ клиенту])
```

### 4.2 Ключевые сценарии

**Сценарий 1: Технический документ (пример `example-technical.md`)**

Документ содержит требования по добавлению Redis-кэширования. Ключевые слова: "Redis", "Docker", "TTL", "аннотации @Cacheable", "spring-boot-starter-data-redis". DocumentAnalysisTool классифицирует чанки как TECHNICAL, majority vote возвращает `TECHNICAL`.

**Сценарий 2: Бизнесовый документ**

Документ описывает новый отчёт для бизнеса или изменение UX. Большинство чанков классифицируется как BUSINESS, majority vote возвращает `BUSINESS`.

**Сценарий 3: Смешанный документ**

Документ содержит и бизнес-описание, и технические детали. DocumentAnalysisTool классифицирует каждый чанк по отдельности. При равенстве голосов (TECHNICAL == BUSINESS) победу одерживает TECHNICAL (консервативный выбор).

**Сценарий 4: LLM не вызвала tool_call**

Если в течение 5 итераций agentic loop LLM не вернула tool_call с `LoadDocumentRequest`, агент загружает файл самостоятельно через `LoadDocumentTool.execute(fileName)` (fallback-путь).

**Сценарий 5: Файл не найден**

`LoadDocumentTool` проверяет существование файла в `classpath:docs/`. Если файл не найден, выбрасывается `IllegalArgumentException` с понятным сообщением.

### 4.3 Диаграмма взаимодействия компонентов (Sequence)

```mermaid
sequenceDiagram
    participant Client as HTTP-клиент
    participant Ctrl as ImprovementController
    participant Agent as ImprovementAgent
    participant LLM as Ollama LLM
    participant LoadTool as LoadDocumentTool
    participant Chunker as ChunkingService
    participant DocTool as DocumentAnalysisTool
    participant Summary as SummarySkill

    Client->>Ctrl: POST /api/improvements {fileName}
    Ctrl->>Agent: analyze(fileName)

    Note over Agent,LLM: Фаза 1 — Agentic Loop загрузки
    Agent->>LLM: chat completion + tool definition LoadDocumentRequest
    LLM-->>Agent: tool_call: LoadDocumentRequest(fileName)
    Agent->>LoadTool: execute(fileName)
    LoadTool-->>Agent: содержимое MD-файла

    Note over Agent,Chunker: Фаза 2 — Разбивка без LLM
    Agent->>Chunker: execute(documentContent)
    Chunker-->>Agent: List<String> (чанки)

    Note over Agent,DocTool: Фаза 3 — Скил классификации (@Order 1)
    loop Для каждого чанка
        Agent->>DocTool: execute(chunks)
        DocTool->>LLM: classifyChunk (один вызов на чанк)
        LLM-->>DocTool: "TECHNICAL" или "BUSINESS"
    end
    DocTool-->>Agent: SkillResult("classification", "Фрагмент 1: TECHNICAL\n...")

    Note over Agent,Summary: Фаза 4 — Скил резюмирования (@Order 2)
    Agent->>Summary: execute(chunks)
    Summary->>LLM: chat completion (объединённый текст)
    LLM-->>Summary: текстовое резюме на русском
    Summary-->>Agent: SkillResult("summary", "резюме...")

    Note over Agent: Фаза 5 — Majority Vote
    Agent->>Agent: extractTypeByMajority(skillResults)

    Agent-->>Ctrl: ImprovementResponse
    Ctrl-->>Client: HTTP 200 JSON
```

### 4.4 Диаграмма системы скилов

```mermaid
classDiagram
    class AgentSkill {
        <<interface>>
        +name: String
        +description: String
        +execute(chunks: List~String~): SkillResult
    }

    class DocumentAnalysisTool {
        +name = "classification"
        +description = "Классифицирует каждый чанк..."
        -model: String
        -systemPrompt: String
        +execute(chunks): SkillResult
        -classifyChunk(number, chunk): String
    }

    class SummarySkill {
        +name = "summary"
        +description = "Создаёт краткое текстовое резюме..."
        -model: String
        -maxInputChars = 3000
        -systemPrompt: String
        +execute(chunks): SkillResult
    }

    class SkillResult {
        +skillName: String
        +output: String
    }

    class ImprovementAgent {
        -openAiClient: OpenAIClient
        -loadDocumentTool: LoadDocumentTool
        -chunkingService: ChunkingService
        -skills: List~AgentSkill~
        -maxIterations = 5
        +analyze(fileName): ImprovementResponse
        -runLoadingLoop(fileName): String
        -extractTypeByMajority(results): ImprovementType
    }

    AgentSkill <|.. DocumentAnalysisTool : implements
    AgentSkill <|.. SummarySkill : implements
    AgentSkill --> SkillResult : returns
    ImprovementAgent --> AgentSkill : orchestrates
    ImprovementAgent --> SkillResult : collects
```

---

## 5. Дополнительная информация

### 5.1 Как запустить проект

**Предварительные требования:**
- JDK 17 или новее
- Ollama установлен и запущен локально
- Нужная модель загружена в Ollama

**Шаг 1: Установить и запустить Ollama**
```bash
# Установить Ollama (https://ollama.ai)
# Загрузить модель
ollama pull gpt-oss:20b

# Убедиться, что сервер запущен
curl http://localhost:11434/v1/models
```

**Шаг 2: Собрать и запустить приложение**
```bash
# Unix / macOS / Git Bash на Windows
./gradlew bootRun

# Windows CMD
gradlew.bat bootRun
```

Приложение запустится на `http://localhost:8080`.

**Шаг 3: Отправить запрос**
```bash
curl -X POST http://localhost:8080/api/improvements \
  -H "Content-Type: application/json" \
  -d '{"fileName": "example-technical.md"}'
```

**Пример ответа:**
```json
{
  "type": "TECHNICAL",
  "explanation": "Документ описывает техническую доработку — добавление Redis-кэширования...",
  "chunks": [
    "# Доработка: Добавление кэширования через Redis\n\n## Описание...",
    "## Технические требования\n- Поднять Redis как отдельный..."
  ],
  "skillResults": [
    {
      "skillName": "classification",
      "output": "Фрагмент 1: TECHNICAL\nФрагмент 2: TECHNICAL\nФрагмент 3: TECHNICAL"
    },
    {
      "skillName": "summary",
      "output": "Документ описывает задачу по добавлению Redis-кэширования..."
    }
  ]
}
```

### 5.2 Переменные конфигурации (`application.yml`)

| Параметр | Описание | Значение по умолчанию |
|---|---|---|
| `ollama.api-key` | API-ключ для Ollama (любая непустая строка) | `ollama` |
| `ollama.base-url` | URL Ollama-сервера с OpenAI-совместимым API | `http://localhost:11434/v1` |
| `ollama.model` | Имя модели в Ollama | `gpt-oss:20b` |
| `agent.chunk-size` | Максимальный размер одного чанка в символах | `500` |

Для смены модели достаточно изменить `ollama.model`:
```yaml
ollama:
  model: llama3.2  # или любая другая модель из: ollama list
```

### 5.3 Добавление собственных документов

Документы для анализа должны находиться в папке:
```
src/main/resources/docs/
```

Формат: Markdown (`.md`). Пример запроса для анализа своего документа:
```bash
curl -X POST http://localhost:8080/api/improvements \
  -H "Content-Type: application/json" \
  -d '{"fileName": "my-feature-request.md"}'
```

**Безопасность:** `LoadDocumentTool` защищает от атак обхода директорий (path traversal) — символы `..`, `/` и `\` из имени файла удаляются автоматически.

### 5.4 Добавление нового скила

Система скилов расширяема без изменения кода агента. Чтобы добавить новый скил:

1. Создать класс в `skill/` или `tool/`, реализующий `AgentSkill`
2. Пометить его `@Component` и задать приоритет `@Order(N)`
3. Реализовать `name`, `description` и `execute(chunks)`

Spring автоматически добавит новый скил в список `List<AgentSkill>`, инжектируемый в `ImprovementAgent`.

```kotlin
@Order(3)
@Component
class MyNewSkill(private val openAiClient: OpenAIClient) : AgentSkill {
    override val name = "my-skill"
    override val description = "Описание нового скила"

    override fun execute(chunks: List<String>): SkillResult {
        // реализация
        return SkillResult(skillName = name, output = "результат")
    }
}
```

### 5.5 Зависимости проекта

```
org.jetbrains.kotlin:kotlin-reflect
tools.jackson.module:jackson-module-kotlin
com.openai:openai-java:4.23.0
  └── com.squareup.okhttp3:okhttp (транзитивно)
  └── com.fasterxml.jackson.* (транзитивно)
org.springframework.boot:spring-boot-starter-webmvc
```

Тестовые зависимости:
```
org.springframework.boot:spring-boot-starter-webmvc-test
org.jetbrains.kotlin:kotlin-test-junit5
org.junit.platform:junit-platform-launcher
```
