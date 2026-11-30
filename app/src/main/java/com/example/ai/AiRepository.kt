package com.example.ai

import android.content.Context
import android.util.Log
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MemoryEntity
import com.example.research.ResearchSource
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiRepository"

sealed interface AiGenerationResult<out T> {
    data class Success<T>(val data: T) : AiGenerationResult<T>
    data class Error(
        val message: String,
        val isQuotaExceeded: Boolean = false
    ) : AiGenerationResult<Nothing>
}

class AiRepository(context: Context) {
    private val appContext: Context = context.applicationContext ?: context
    private val chatModels = mutableMapOf<String, GenerativeModel>()

    private fun ensureFirebaseReady(): FirebaseInitState.Ready {
        when (val state = FirebaseBootstrap.ensureInitialized(appContext)) {
            is FirebaseInitState.Ready -> return state
            is FirebaseInitState.ConfigurationError -> throw IllegalStateException(state.message)
            FirebaseInitState.Uninitialized -> throw IllegalStateException("Firebase initialization did not complete.")
        }
    }

    private suspend fun ensureAppCheckReady(forceRefresh: Boolean = false) {
        ensureFirebaseReady()
        val tokenResult = fetchAppCheckToken(forceRefresh = forceRefresh)
        tokenResult.getOrElse { err ->
            throw IllegalStateException(
                "App Check verification failed: ${err.localizedMessage ?: err.javaClass.simpleName}",
                err
            )
        }
    }

    private fun buildNormalizedChatHistory(history: List<ChatMessageEntity>): List<com.google.firebase.ai.type.Content> {
        val valid = history.filter {
            !it.isError && (it.role == "user" || it.role == "model") && it.content.isNotBlank()
        }
        val pairs = mutableListOf<com.google.firebase.ai.type.Content>()
        var pendingUser: ChatMessageEntity? = null
        for (msg in valid) {
            if (msg.role == "user") {
                pendingUser = msg
            } else if (msg.role == "model") {
                val userMsg = pendingUser
                if (userMsg != null) {
                    pairs.add(content("user") { text(userMsg.content) })
                    pairs.add(content("model") { text(msg.content) })
                    pendingUser = null
                }
            }
        }
        return pairs.takeLast(10)
    }

    private fun getSafeFreeModelId(requestedId: String): String {
        return when (requestedId) {
            "gemini-3.5-flash-lite" -> "gemini-3.5-flash-lite"
            else -> "gemini-3.8-flash"
        }
    }

    private fun createGenerativeModel(
        modelId: String,
        generationConfig: com.google.firebase.ai.type.GenerationConfig? = null,
        systemInstruction: com.google.firebase.ai.type.Content? = null
    ): GenerativeModel {
        ensureFirebaseReady()
        val safeId = getSafeFreeModelId(modelId)
        val aiClient = Firebase.ai(backend = GenerativeBackend.googleAI())
        return aiClient.generativeModel(
            modelName = safeId,
            generationConfig = generationConfig,
            systemInstruction = systemInstruction
        )
    }

    private fun getChatModel(modelId: String): GenerativeModel {
        ensureFirebaseReady()
        val safeId = getSafeFreeModelId(modelId)
        return chatModels.getOrPut(safeId) {
            createGenerativeModel(
                modelId = safeId,
                generationConfig = generationConfig {
                    temperature = 0.7f
                }
            )
        }
    }

    private fun buildJarvisSystemContext(memories: List<MemoryEntity>): String {
        val memoryBlock = if (memories.isEmpty()) {
            "No saved personal memories yet."
        } else {
            memories.joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content}" }
        }
        return """
            You are JARVIS, a calm, intelligent, professional, British-inspired personal AI assistant running on the user's Android phone on a strict $0 budget.
            Core rules:
            1. Keep answers crisp, clear, practical, and tailored for mobile reading and optional voice playback.
            2. Respect the user's phone-only setup: never assume they have a desktop computer unless explaining that languages like Python, Java, Kotlin, or React/TS require an external runtime/compiler and can be exported as ZIP archives from Projects.
            3. Never claim generated code has been executed or tested unless it actually ran.
            4. Never invent web sources, URLs, or credentials.
            5. Active local user memories:
            $memoryBlock
        """.trimIndent()
    }

    fun streamChatReply(
        history: List<ChatMessageEntity>,
        userPrompt: String,
        memories: List<MemoryEntity>,
        modelId: String,
        forceRefreshAppCheck: Boolean = false
    ): Flow<String> = flow {
        ensureAppCheckReady(forceRefresh = forceRefreshAppCheck)
        val systemText = buildJarvisSystemContext(memories)
        val model = createGenerativeModel(
            modelId = modelId,
            systemInstruction = content { text(systemText) }
        )

        val recentHistory = buildNormalizedChatHistory(history)
        val chat = model.startChat(history = recentHistory)
        var emittedAny = false
        withTimeout(30_000L) {
            chat.sendMessageStream(userPrompt).collect { chunk ->
                val text = chunk.text.orEmpty()
                if (text.isNotEmpty()) {
                    emittedAny = true
                    emit(text)
                }
            }
            if (!emittedAny) {
                val fallback = chat.sendMessage(userPrompt).text.orEmpty()
                if (fallback.isNotEmpty()) {
                    emit(fallback)
                }
            }
        }
    }

    suspend fun generateProject(
        userRequest: String,
        targetLanguage: String,
        memories: List<MemoryEntity>,
        modelId: String
    ): AiGenerationResult<GeneratedProjectSpec> {
        return try {
            ensureAppCheckReady()
            val fileSchema = Schema.obj(
                properties = mapOf(
                    "path" to Schema.string(description = "Relative file path e.g. src/main.py or index.html"),
                    "content" to Schema.string(description = "Complete working source code for this file"),
                    "description" to Schema.string(description = "Short purpose of this file")
                )
            )
            val projectSchema = Schema.obj(
                properties = mapOf(
                    "projectName" to Schema.string(description = "Clean short project name"),
                    "language" to Schema.string(description = "Primary language or stack"),
                    "summary" to Schema.string(description = "Concise overview of what was built"),
                    "architecturePlan" to Schema.string(description = "Folder structure and design plan"),
                    "dependencies" to Schema.array(
                        items = Schema.string(),
                        description = "List of required packages or zero-dependency note"
                    ),
                    "runInstructions" to Schema.string(description = "Exact steps to run or preview"),
                    "requiresDesktopToRun" to Schema.boolean(description = "True for Python, Java, Kotlin, TypeScript, React; false for standalone HTML/CSS/JS"),
                    "readmeMarkdown" to Schema.string(description = "Complete README.md documentation"),
                    "files" to Schema.array(
                        items = fileSchema,
                        description = "All complete source files in the project"
                    )
                )
            )

            val config = generationConfig {
                responseMimeType = "application/json"
                responseSchema = projectSchema
            }

            val model = createGenerativeModel(
                modelId = modelId,
                generationConfig = config,
                systemInstruction = content {
                    text(
                        """
                        ${buildJarvisSystemContext(memories)}
                        You are JARVIS AI Software Developer.
                        Generate a complete, clean, well-organized, self-contained programming project in $targetLanguage.
                        Include full source files (never leave TODO stubs), README.md content, dependency list, and clear run instructions.
                        If the target is HTML/CSS/JS, make sure index.html works seamlessly when bundled in a mobile WebView sandbox and set requiresDesktopToRun=false.
                        If the target is Python, TypeScript, React, Kotlin, or Java, set requiresDesktopToRun=true and clearly explain how to run it after downloading the ZIP.
                        """.trimIndent()
                    )
                }
            )

            val response = withTimeout(60_000L) {
                model.generateContent("Target language/stack: $targetLanguage\nProject request: $userRequest")
            }

            val rawJson = response.text ?: return AiGenerationResult.Error("Model returned an empty project specification.")
            val json = JSONObject(rawJson)

            val depsArray = json.optJSONArray("dependencies")
            val dependencies = if (depsArray != null) {
                (0 until depsArray.length()).map { depsArray.getString(it) }
            } else {
                emptyList()
            }

            val filesArray = json.getJSONArray("files")
            val files = (0 until filesArray.length()).map { idx ->
                val item = filesArray.getJSONObject(idx)
                GeneratedFileSpec(
                    path = item.getString("path").trimStart('/'),
                    content = item.getString("content"),
                    description = item.optString("description", "")
                )
            }

            AiGenerationResult.Success(
                GeneratedProjectSpec(
                    projectName = json.getString("projectName"),
                    language = json.optString("language", targetLanguage),
                    summary = json.getString("summary"),
                    architecturePlan = json.getString("architecturePlan"),
                    dependencies = dependencies,
                    runInstructions = json.getString("runInstructions"),
                    requiresDesktopToRun = json.optBoolean("requiresDesktopToRun", targetLanguage !in listOf("HTML", "CSS", "JavaScript")),
                    readmeMarkdown = json.getString("readmeMarkdown"),
                    files = files
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Project generation timed out", e)
            AiGenerationResult.Error("Project generation timed out after 60s. You can retry without losing your prompt.")
        } catch (e: Exception) {
            Log.e(TAG, "Project generation failed", e)
            classifyException(e)
        }
    }

    suspend fun generateTaskPlan(
        goal: String,
        memories: List<MemoryEntity>,
        modelId: String
    ): AiGenerationResult<GeneratedTaskPlan> {
        return try {
            ensureAppCheckReady()
            val taskSchema = Schema.obj(
                properties = mapOf(
                    "title" to Schema.string(description = "Short actionable task title"),
                    "steps" to Schema.array(
                        items = Schema.string(),
                        description = "Ordered list of 3 to 7 concrete execution steps"
                    ),
                    "summary" to Schema.string(description = "Actionable summary and phone-friendly guidance")
                )
            )
            val model = createGenerativeModel(
                modelId = modelId,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = taskSchema
                },
                systemInstruction = content { text(buildJarvisSystemContext(memories)) }
            )
            val response = withTimeout(60_000L) {
                model.generateContent("Break down this goal into clear sequential steps and an actionable result summary: $goal")
            }
            val raw = response.text ?: return AiGenerationResult.Error("Empty response from AI.")
            val json = JSONObject(raw)
            val stepsArr = json.getJSONArray("steps")
            val steps = (0 until stepsArr.length()).map { stepsArr.getString(it) }
            AiGenerationResult.Success(
                GeneratedTaskPlan(
                    title = json.getString("title"),
                    steps = steps,
                    summary = json.getString("summary")
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            AiGenerationResult.Error("Task planning timed out after 60s. Tap Retry to try again.")
        } catch (e: Exception) {
            Log.e(TAG, "Task planning failed", e)
            classifyException(e)
        }
    }

    suspend fun synthesizeResearch(
        query: String,
        sources: List<ResearchSource>,
        modelId: String
    ): AiGenerationResult<String> {
        if (sources.isEmpty()) {
            return AiGenerationResult.Error("No verified web sources were fetched. Cannot synthesize without real sources.")
        }
        return try {
            ensureAppCheckReady()
            val model = getChatModel(modelId)
            val formattedSources = sources.mapIndexed { idx, s ->
                "[${idx + 1}] (${s.provider}) ${s.title}\nURL: ${s.url}\nSnippet: ${s.snippet}"
            }.joinToString("\n\n")

            val prompt = """
                You are JARVIS Research Analyst.
                Synthesize a crisp, factual research report answering: "$query"
                STRICT RULE: Use ONLY the verified sources below. Cite sources inline as [1], [2], etc. Never invent URLs, facts, or additional sources. Include a concise Comparison / Key Takeaways section at the end.

                VERIFIED SOURCES:
                $formattedSources
            """.trimIndent()

            val response = withTimeout(60_000L) {
                model.generateContent(prompt)
            }
            val text = response.text
            if (text.isNullOrBlank()) {
                AiGenerationResult.Error("Research synthesis returned empty output.")
            } else {
                AiGenerationResult.Success(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            AiGenerationResult.Error("Research synthesis timed out after 60s.")
        } catch (e: Exception) {
            Log.e(TAG, "Research synthesis failed", e)
            classifyException(e)
        }
    }

    fun classifyException(e: Throwable): AiGenerationResult.Error {
        if (e is TimeoutCancellationException) {
            return AiGenerationResult.Error(
                message = "JARVIS response timed out. Check your internet connection or switch to Gemini 3.5 Flash-Lite in Core → System, then tap Retry."
            )
        }
        val msg = e.localizedMessage ?: e.javaClass.simpleName
        val lower = msg.lowercase()
        val isQuota = lower.contains("quota") ||
            lower.contains("429") ||
            lower.contains("resource_exhausted") ||
            lower.contains("rate limit")
        val isAppCheck = lower.contains("app check") ||
            lower.contains("token is invalid") ||
            lower.contains("attestation") ||
            lower.contains("403")
        val isTimeout = lower.contains("timed out") || lower.contains("timeout")
        val isConfig = lower.contains("not configured") ||
            lower.contains("firebaseapp") ||
            lower.contains("google-services")
        val userFriendly = when {
            isQuota -> "Gemini free-tier quota limit reached. Your conversation and work are preserved—please retry shortly. Paid models remain disabled ($0 budget)."
            isAppCheck -> "Firebase App Check token is invalid ($msg). On a debug APK installed on your phone, tap Copy Token below (or open Core → System) and add it in Firebase Console → App Check → Apps → Manage debug tokens."
            isTimeout -> "JARVIS response timed out ($msg). Check your connection or try Gemini 3.5 Flash-Lite in Core → System."
            isConfig -> msg
            else -> "AI connection error: $msg"
        }
        return AiGenerationResult.Error(message = userFriendly, isQuotaExceeded = isQuota)
    }
}
