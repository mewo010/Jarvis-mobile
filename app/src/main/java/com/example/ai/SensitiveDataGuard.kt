package com.example.ai

object SensitiveDataGuard {
    data class ScanResult(
        val hasSensitiveData: Boolean,
        val matchedReasons: List<String>
    )

    private val patterns = listOf(
        "API Key (AIza...)" to Regex("""AIza[0-9A-Za-z\-_]{20,}"""),
        "Secret Key (sk-...)" to Regex("""sk-[0-9A-Za-z]{16,}"""),
        "GitHub Token (ghp_/github_pat_)" to Regex("""(ghp_|github_pat_)[0-9A-Za-z_]{16,}"""),
        "Private Key Block" to Regex("""-----BEGIN [A-Z ]*PRIVATE KEY-----"""),
        "Password/Credential Assignment" to Regex("""(?i)(password|passwd|secret_key|api_secret|private_key)\s*[:=]\s*\S+""")
    )

    fun scan(input: String): ScanResult {
        val reasons = patterns.mapNotNull { (label, regex) ->
            if (regex.containsMatchIn(input)) label else null
        }
        return ScanResult(hasSensitiveData = reasons.isNotEmpty(), matchedReasons = reasons)
    }

    fun redact(input: String): String {
        var result = input
        patterns.forEach { (_, regex) ->
            result = regex.replace(result, "[REDACTED_CREDENTIAL]")
        }
        return result
    }
}
