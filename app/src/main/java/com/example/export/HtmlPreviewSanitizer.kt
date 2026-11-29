package com.example.export

import com.example.data.local.ProjectFileEntity

object HtmlPreviewSanitizer {
    fun buildSandboxedHtml(files: List<ProjectFileEntity>): String? {
        val htmlFile = files.firstOrNull { it.path.endsWith(".html", ignoreCase = true) }
            ?: return null

        var html = htmlFile.content

        val cssFiles = files.filter { it.path.endsWith(".css", ignoreCase = true) }
        val jsFiles = files.filter { it.path.endsWith(".js", ignoreCase = true) }

        if (cssFiles.isNotEmpty()) {
            val inlineCss = cssFiles.joinToString("\n") { it.content }
            val styleTag = "<style>\n$inlineCss\n</style>"
            html = if (html.contains("</head>", ignoreCase = true)) {
                html.replace(Regex("</head>", RegexOption.IGNORE_CASE), "$styleTag\n</head>")
            } else {
                "$styleTag\n$html"
            }
        }

        if (jsFiles.isNotEmpty()) {
            val inlineJs = jsFiles.joinToString("\n") { it.content }
            val scriptTag = "<script>\n$inlineJs\n</script>"
            html = if (html.contains("</body>", ignoreCase = true)) {
                html.replace(Regex("</body>", RegexOption.IGNORE_CASE), "$scriptTag\n</body>")
            } else {
                "$html\n$scriptTag"
            }
        }

        return html
    }
}
