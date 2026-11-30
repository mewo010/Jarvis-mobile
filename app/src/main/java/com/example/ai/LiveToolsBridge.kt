package com.example.ai

import com.example.data.local.JarvisRepository
import com.example.data.local.MemoryEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectFileEntity
import com.example.data.local.TaskEntity
import com.example.research.WebResearchRepository
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

object LiveToolPolicy {
    val READ_ONLY_TOOLS = setOf(
        "get_projects_summary",
        "get_project_files",
        "get_tasks_summary",
        "get_memories",
        "get_system_status",
        "run_web_research"
    )

    val MUTATING_TOOLS = setOf(
        "create_task",
        "save_memory",
        "create_project",
        "delete_task",
        "delete_memory",
        "delete_project"
    )

    fun isMutatingTool(name: String): Boolean = name in MUTATING_TOOLS

    fun buildConfirmationSummary(toolName: String, args: Map<String, String>): String {
        return when (toolName) {
            "create_task" -> "Create task: \"${args["title"].orEmpty().ifBlank { "New Task" }}\""
            "save_memory" -> "Save memory \"${args["title"].orEmpty()}\" (${args["category"].orEmpty().ifBlank { "USER_PREF" }})"
            "create_project" -> "Create project \"${args["name"].orEmpty()}\" (${args["language"].orEmpty().ifBlank { "Text" }})"
            "delete_task" -> "Delete task ID #${args["taskId"].orEmpty()}"
            "delete_memory" -> "Delete memory ID #${args["memoryId"].orEmpty()}"
            "delete_project" -> "Delete project ID #${args["projectId"].orEmpty()} and all its files"
            else -> "Execute action: $toolName"
        }
    }
}

class LiveToolsBridge(
    private val repository: JarvisRepository,
    private val researchRepository: WebResearchRepository,
    private val systemStatusProvider: suspend () -> Map<String, String>,
    private val onRequestConfirmation: (LiveToolConfirmationRequest) -> Unit
) {
    fun buildToolDeclarations(): List<Tool> {
        val declarations = listOf(
            FunctionDeclaration(
                name = "get_projects_summary",
                description = "List saved coding projects in Jarvis Mobile with ID, name, language, and file count.",
                parameters = emptyMap()
            ),
            FunctionDeclaration(
                name = "get_project_files",
                description = "Inspect file paths and short summaries for a specific saved project by name or ID.",
                parameters = mapOf(
                    "projectQuery" to Schema.string("Project name or numeric ID to inspect")
                )
            ),
            FunctionDeclaration(
                name = "get_tasks_summary",
                description = "Read the user's current tasks, completion status, and next step.",
                parameters = emptyMap()
            ),
            FunctionDeclaration(
                name = "get_memories",
                description = "Read the user's active saved local memories.",
                parameters = emptyMap()
            ),
            FunctionDeclaration(
                name = "get_system_status",
                description = "Check current Jarvis system health, selected models, online state, and Free-Tier $0 status.",
                parameters = emptyMap()
            ),
            FunctionDeclaration(
                name = "run_web_research",
                description = "Search verified free public APIs (Wikipedia, Hacker News, GitHub) for real-time factual information.",
                parameters = mapOf(
                    "query" to Schema.string("Concise search query")
                )
            ),
            FunctionDeclaration(
                name = "create_task",
                description = "Propose creating a new checklist task. Always requires user tap confirmation before saving.",
                parameters = mapOf(
                    "title" to Schema.string("Short task title"),
                    "step1" to Schema.string("First concrete step"),
                    "step2" to Schema.string("Second concrete step (optional)")
                ),
                optionalParameters = listOf("step2")
            ),
            FunctionDeclaration(
                name = "save_memory",
                description = "Propose saving a local preference or fact into Jarvis Memory. Requires user confirmation before saving.",
                parameters = mapOf(
                    "category" to Schema.string("USER_PREF, GOAL, or PROJECT_DETAIL"),
                    "title" to Schema.string("Short memory title"),
                    "content" to Schema.string("Memory details")
                )
            ),
            FunctionDeclaration(
                name = "create_project",
                description = "Propose creating a new local starter project. Requires user confirmation.",
                parameters = mapOf(
                    "name" to Schema.string("Project name"),
                    "language" to Schema.string("Primary language e.g. HTML, Python, Kotlin")
                )
            ),
            FunctionDeclaration(
                name = "delete_task",
                description = "Propose deleting a saved task by ID. Requires explicit user confirmation.",
                parameters = mapOf(
                    "taskId" to Schema.string("Numeric task ID")
                )
            ),
            FunctionDeclaration(
                name = "delete_memory",
                description = "Propose deleting a saved memory by ID. Requires explicit user confirmation.",
                parameters = mapOf(
                    "memoryId" to Schema.string("Numeric memory ID")
                )
            ),
            FunctionDeclaration(
                name = "delete_project",
                description = "Propose deleting a saved project by ID. Requires explicit user confirmation.",
                parameters = mapOf(
                    "projectId" to Schema.string("Numeric project ID")
                )
            )
        )
        return listOf(Tool.functionDeclarations(declarations))
    }

    suspend fun handleToolCall(call: FunctionCallPart): FunctionResponsePart {
        val name = call.name
        val stringArgs = call.args.mapValues { (_, elem) ->
            elem.jsonPrimitive.contentOrNull ?: elem.toString()
        }

        if (LiveToolPolicy.isMutatingTool(name)) {
            val request = LiveToolConfirmationRequest(
                id = call.id ?: UUID.randomUUID().toString(),
                toolName = name,
                summary = LiveToolPolicy.buildConfirmationSummary(name, stringArgs),
                args = stringArgs
            )
            onRequestConfirmation(request)
            return FunctionResponsePart(
                name = name,
                response = JsonObject(
                    mapOf(
                        "status" to JsonPrimitive("confirmation_required"),
                        "message" to JsonPrimitive(
                            "Displayed confirmation card to user for '${request.summary}'. Briefly tell the user to tap Approve on screen to execute it."
                        )
                    )
                ),
                id = call.id ?: ""
            )
        }

        return try {
            val payload = when (name) {
                "get_projects_summary" -> buildProjectsSummaryJson()
                "get_project_files" -> buildProjectFilesJson(stringArgs["projectQuery"].orEmpty())
                "get_tasks_summary" -> buildTasksSummaryJson()
                "get_memories" -> buildMemoriesJson()
                "get_system_status" -> {
                    val status = systemStatusProvider()
                    JsonObject(status.mapValues { JsonPrimitive(it.value) })
                }
                "run_web_research" -> buildWebResearchJson(stringArgs["query"].orEmpty())
                else -> JsonObject(
                    mapOf("error" to JsonPrimitive("Unsupported tool: $name"))
                )
            }
            FunctionResponsePart(name = name, response = payload, id = call.id ?: "")
        } catch (e: Exception) {
            FunctionResponsePart(
                name = name,
                response = JsonObject(
                    mapOf("error" to JsonPrimitive(e.localizedMessage ?: "Tool execution failed"))
                ),
                id = call.id ?: ""
            )
        }
    }

    suspend fun executeConfirmedAction(request: LiveToolConfirmationRequest): String {
        val args = request.args
        return when (request.toolName) {
            "create_task" -> {
                val title = args["title"].orEmpty().trim().ifBlank { "Voice Task" }
                val steps = listOfNotNull(
                    args["step1"]?.trim()?.takeIf { it.isNotBlank() },
                    args["step2"]?.trim()?.takeIf { it.isNotBlank() }
                ).ifEmpty { listOf("Review and complete '$title'") }
                repository.createTaskWithSteps(
                    task = TaskEntity(
                        title = title.take(60),
                        prompt = title,
                        status = "COMPLETED",
                        resultSummary = "Created from Jarvis Live Voice after confirmation."
                    ),
                    stepDescriptions = steps
                )
                "Task '$title' created."
            }

            "save_memory" -> {
                val title = args["title"].orEmpty().trim().ifBlank { "Voice Note" }
                val content = args["content"].orEmpty().trim().ifBlank { title }
                val category = args["category"].orEmpty().trim().ifBlank { "USER_PREF" }
                repository.saveMemory(
                    MemoryEntity(
                        category = category,
                        title = title,
                        content = content,
                        isEnabled = true
                    )
                )
                "Saved memory '$title'."
            }

            "create_project" -> {
                val name = args["name"].orEmpty().trim().ifBlank { "New Project" }
                val language = args["language"].orEmpty().trim().ifBlank { "HTML" }
                repository.createProjectWithFiles(
                    project = ProjectEntity(
                        name = name,
                        language = language,
                        summary = "Starter project created via Jarvis Live Voice.",
                        architecturePlan = "README.md",
                        dependenciesText = "None",
                        runInstructions = "Open in Projects → Files or generate full source from Dev tab.",
                        requiresDesktopToRun = language !in listOf("HTML", "CSS", "JavaScript"),
                        readmeMarkdown = "# $name\n\nLanguage: $language\n"
                    ),
                    files = listOf(
                        ProjectFileEntity(
                            projectId = 0,
                            path = "README.md",
                            content = "# $name\n\nLanguage: $language\n",
                            description = "Starter documentation"
                        )
                    )
                )
                "Created project '$name'."
            }

            "delete_task" -> {
                val id = args["taskId"]?.trim()?.toLongOrNull()
                    ?: return "Invalid task ID."
                repository.deleteTask(id)
                "Deleted task #$id."
            }

            "delete_memory" -> {
                val id = args["memoryId"]?.trim()?.toLongOrNull()
                    ?: return "Invalid memory ID."
                repository.deleteMemory(id)
                "Deleted memory #$id."
            }

            "delete_project" -> {
                val id = args["projectId"]?.trim()?.toLongOrNull()
                    ?: return "Invalid project ID."
                repository.deleteProject(id)
                "Deleted project #$id."
            }

            else -> "Action ${request.toolName} is not supported."
        }
    }

    private suspend fun buildProjectsSummaryJson(): JsonObject {
        val projects = repository.getAllProjectsSnapshot()
        val arr = JsonArray(
            projects.take(10).map { item ->
                JsonObject(
                    mapOf(
                        "id" to JsonPrimitive(item.project.id),
                        "name" to JsonPrimitive(item.project.name),
                        "language" to JsonPrimitive(item.project.language),
                        "fileCount" to JsonPrimitive(item.files.size),
                        "summary" to JsonPrimitive(item.project.summary.take(120))
                    )
                )
            }
        )
        return JsonObject(
            mapOf(
                "totalProjects" to JsonPrimitive(projects.size),
                "projects" to arr
            )
        )
    }

    private suspend fun buildProjectFilesJson(query: String): JsonObject {
        val projects = repository.getAllProjectsSnapshot()
        val targetId = query.trim().toLongOrNull()
        val match = projects.firstOrNull {
            (targetId != null && it.project.id == targetId) ||
                it.project.name.contains(query.trim(), ignoreCase = true)
        } ?: return JsonObject(
            mapOf("found" to JsonPrimitive(false), "message" to JsonPrimitive("No project matched '$query'."))
        )
        val files = JsonArray(
            match.files.take(15).map { f ->
                JsonObject(
                    mapOf(
                        "path" to JsonPrimitive(f.path),
                        "description" to JsonPrimitive(f.description.take(80)),
                        "lines" to JsonPrimitive(f.content.lines().size)
                    )
                )
            }
        )
        return JsonObject(
            mapOf(
                "found" to JsonPrimitive(true),
                "projectId" to JsonPrimitive(match.project.id),
                "projectName" to JsonPrimitive(match.project.name),
                "language" to JsonPrimitive(match.project.language),
                "files" to files
            )
        )
    }

    private suspend fun buildTasksSummaryJson(): JsonObject {
        val tasks = repository.allTasksWithSteps.first()
        val arr = JsonArray(
            tasks.take(10).map { t ->
                val done = t.steps.count { it.isCompleted }
                val nextStep = t.steps.firstOrNull { !it.isCompleted }?.description.orEmpty()
                JsonObject(
                    mapOf(
                        "id" to JsonPrimitive(t.task.id),
                        "title" to JsonPrimitive(t.task.title),
                        "status" to JsonPrimitive(t.task.status),
                        "progress" to JsonPrimitive("$done/${t.steps.size}"),
                        "nextStep" to JsonPrimitive(nextStep)
                    )
                )
            }
        )
        return JsonObject(
            mapOf(
                "totalTasks" to JsonPrimitive(tasks.size),
                "tasks" to arr
            )
        )
    }

    private suspend fun buildMemoriesJson(): JsonObject {
        val memories = repository.getEnabledMemories()
        val arr = JsonArray(
            memories.take(12).map { m ->
                JsonObject(
                    mapOf(
                        "id" to JsonPrimitive(m.id),
                        "category" to JsonPrimitive(m.category),
                        "title" to JsonPrimitive(m.title),
                        "content" to JsonPrimitive(m.content.take(140))
                    )
                )
            }
        )
        return JsonObject(
            mapOf(
                "activeMemories" to JsonPrimitive(memories.size),
                "memories" to arr
            )
        )
    }

    private suspend fun buildWebResearchJson(query: String): JsonObject {
        val clean = query.trim()
        if (clean.isBlank()) {
            return JsonObject(mapOf("error" to JsonPrimitive("Query cannot be blank.")))
        }
        val outcome = researchRepository.searchFreeSources(clean)
        val arr = JsonArray(
            outcome.sources.take(5).map { s ->
                JsonObject(
                    mapOf(
                        "provider" to JsonPrimitive(s.provider),
                        "title" to JsonPrimitive(s.title),
                        "snippet" to JsonPrimitive(s.snippet.take(220))
                    )
                )
            }
        )
        return JsonObject(
            mapOf(
                "query" to JsonPrimitive(clean),
                "sourceCount" to JsonPrimitive(outcome.sources.size),
                "sources" to arr
            )
        )
    }
}
