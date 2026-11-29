package com.example.ai

enum class OrbState(val label: String) {
    IDLE("STANDBY"),
    LISTENING("LISTENING"),
    THINKING("ANALYZING"),
    SPEAKING("SPEAKING"),
    WORKING("BUILDING"),
    ERROR("ALERT")
}

data class FreeGeminiModelOption(
    val id: String,
    val displayName: String,
    val description: String,
    val costLabel: String = "$0 Free Tier"
)

val FREE_GEMINI_MODELS = listOf(
    FreeGeminiModelOption(
        id = "gemini-3.8-flash",
        displayName = "Gemini 3.8 Flash",
        description = "Balanced intelligence for coding, planning, and reasoning. No billing required."
    ),
    FreeGeminiModelOption(
        id = "gemini-3.5-flash-lite",
        displayName = "Gemini 3.5 Flash-Lite",
        description = "Ultra-fast responses for quick voice replies and light tasks. No billing required."
    )
)

data class GeneratedFileSpec(
    val path: String,
    val content: String,
    val description: String
)

data class GeneratedProjectSpec(
    val projectName: String,
    val language: String,
    val summary: String,
    val architecturePlan: String,
    val dependencies: List<String>,
    val runInstructions: String,
    val requiresDesktopToRun: Boolean,
    val readmeMarkdown: String,
    val files: List<GeneratedFileSpec>
)

data class GeneratedTaskPlan(
    val title: String,
    val steps: List<String>,
    val summary: String
)
