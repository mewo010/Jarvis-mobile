package com.example.export

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.ai.GeneratedFileSpec
import com.example.ai.GeneratedProjectSpec
import com.example.data.local.MemoryEntity
import com.example.data.local.ProjectWithFiles
import com.example.data.local.TaskWithSteps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ExportResult(
    val fileName: String,
    val savedToDownloads: Boolean,
    val shareUri: Uri,
    val message: String
)

object ZipExporter {

    suspend fun exportProjectZip(context: Context, projectWithFiles: ProjectWithFiles): ExportResult =
        withContext(Dispatchers.IO) {
            val slug = projectWithFiles.project.name
                .lowercase()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .ifBlank { "jarvis_project" }
            val fileName = "${slug}.zip"

            val zipBytes = ByteArrayOutputStream().use { baos ->
                ZipOutputStream(baos).use { zos ->
                    val addedPaths = mutableSetOf<String>()
                    projectWithFiles.files.forEach { file ->
                        val cleanPath = file.path.trimStart('/')
                        if (cleanPath.isNotBlank() && addedPaths.add(cleanPath)) {
                            zos.putNextEntry(ZipEntry(cleanPath))
                            zos.write(file.content.toByteArray(Charsets.UTF_8))
                            zos.closeEntry()
                        }
                    }
                    if ("README.md" !in addedPaths && projectWithFiles.project.readmeMarkdown.isNotBlank()) {
                        zos.putNextEntry(ZipEntry("README.md"))
                        zos.write(projectWithFiles.project.readmeMarkdown.toByteArray(Charsets.UTF_8))
                        zos.closeEntry()
                    }
                    if ("DEPENDENCIES.txt" !in addedPaths && projectWithFiles.project.dependenciesText.isNotBlank()) {
                        zos.putNextEntry(ZipEntry("DEPENDENCIES.txt"))
                        zos.write(projectWithFiles.project.dependenciesText.toByteArray(Charsets.UTF_8))
                        zos.closeEntry()
                    }
                }
                baos.toByteArray()
            }

            writeToCacheAndDownloads(context, fileName, "application/zip", zipBytes)
        }

    suspend fun exportWorkspaceBackup(
        context: Context,
        projects: List<ProjectWithFiles>,
        memories: List<MemoryEntity>,
        tasks: List<TaskWithSteps>
    ): ExportResult = withContext(Dispatchers.IO) {
        val root = JSONObject().apply {
            put("app", "Jarvis Mobile")
            put("exportedAt", System.currentTimeMillis())
            put("projects", JSONArray().apply {
                projects.forEach { pwf ->
                    put(JSONObject().apply {
                        put("name", pwf.project.name)
                        put("language", pwf.project.language)
                        put("summary", pwf.project.summary)
                        put("readmeMarkdown", pwf.project.readmeMarkdown)
                        put("files", JSONArray().apply {
                            pwf.files.forEach { f ->
                                put(JSONObject().apply {
                                    put("path", f.path)
                                    put("content", f.content)
                                    put("description", f.description)
                                })
                            }
                        })
                    })
                }
            })
            put("memories", JSONArray().apply {
                memories.forEach { m ->
                    put(JSONObject().apply {
                        put("category", m.category)
                        put("title", m.title)
                        put("content", m.content)
                        put("isEnabled", m.isEnabled)
                    })
                }
            })
            put("tasks", JSONArray().apply {
                tasks.forEach { tws ->
                    put(JSONObject().apply {
                        put("title", tws.task.title)
                        put("status", tws.task.status)
                        put("summary", tws.task.resultSummary)
                        put("steps", JSONArray().apply {
                            tws.steps.forEach { s ->
                                put(JSONObject().apply {
                                    put("description", s.description)
                                    put("isCompleted", s.isCompleted)
                                })
                            }
                        })
                    })
                }
            })
        }
        val fileName = "jarvis_backup_${System.currentTimeMillis() / 1000}.json"
        writeToCacheAndDownloads(
            context,
            fileName,
            "application/json",
            root.toString(2).toByteArray(Charsets.UTF_8)
        )
    }

    private fun writeToCacheAndDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): ExportResult {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val cacheFile = File(exportDir, fileName)
        cacheFile.writeBytes(bytes)
        val shareUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            cacheFile
        )

        var savedDownloads = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/JarvisMobile")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    savedDownloads = true
                }
            } catch (_: Exception) {
                savedDownloads = false
            }
        }

        val message = if (savedDownloads) {
            "Saved to Downloads/JarvisMobile/$fileName"
        } else {
            "Archive ready: $fileName (tap Share/Save to store anywhere)"
        }
        return ExportResult(fileName, savedDownloads, shareUri, message)
    }

    fun launchShareIntent(context: Context, uri: Uri, mimeType: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun buildPwaCloudflareDeploymentKit(): GeneratedProjectSpec {
        return GeneratedProjectSpec(
            projectName = "Jarvis PWA Cloudflare Kit",
            language = "HTML/JS + Cloudflare Worker",
            summary = "Zero-cost phone-deployable PWA companion + Cloudflare Pages Function proxy for Gemini free tier.",
            architecturePlan = "index.html (PWA Shell) + manifest.webmanifest + sw.js (Offline Cache) + functions/api/gemini.js (Cloudflare Worker secret proxy) + wrangler.toml",
            dependencies = listOf("Cloudflare Pages (Free Plan)", "GitHub Free Repository", "Google Gemini API Free Tier Key in Cloudflare Secret"),
            runInstructions = "1. Export this ZIP to Downloads.\n2. Upload files to a GitHub Free repo from Android Chrome.\n3. Connect GitHub repo to Cloudflare Pages ($0 Free).\n4. Add GEMINI_API_KEY in Cloudflare Pages Settings -> Environment Variables (Encrypted Secret).\n5. Open URL in Android Chrome -> Add to Home Screen.",
            requiresDesktopToRun = false,
            readmeMarkdown = """
                # JARVIS Mobile PWA — $0 Phone-Only Cloudflare Deployment Kit
                
                Deployable completely from an Android phone using GitHub Free + Cloudflare Pages Free:
                1. Create a private or public GitHub repository on github.com in mobile Chrome.
                2. Upload these files from your Downloads folder.
                3. Log in to dash.cloudflare.com -> Workers & Pages -> Create -> Pages -> Connect to Git.
                4. Set Build command to empty and Build output directory to `/`.
                5. Under Settings -> Environment variables, add secret `GEMINI_API_KEY`.
                6. Visit your `.pages.dev` URL in Android Chrome and tap **Install app**.
            """.trimIndent(),
            files = listOf(
                GeneratedFileSpec(
                    path = "index.html",
                    description = "Mobile-first JARVIS PWA frontend",
                    content = """<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <meta name="theme-color" content="#030812" />
  <link rel="manifest" href="/manifest.webmanifest" />
  <title>JARVIS Mobile PWA</title>
  <style>
    body { margin:0; background:#030812; color:#eaf6ff; font-family:system-ui,sans-serif; display:flex; flex-direction:column; min-height:100vh; padding:20px; box-sizing:border-box; }
    .orb { width:110px; height:110px; margin:20px auto; border-radius:50%; border:2px solid #00e5ff; box-shadow:0 0 32px rgba(0,229,255,0.45); display:flex; align-items:center; justify-content:center; color:#00e5ff; font-weight:700; letter-spacing:2px; }
    .card { background:#081224; border:1px solid #1e4c6e; border-radius:16px; padding:16px; flex:1; overflow:auto; margin-bottom:12px; }
    .row { display:flex; gap:8px; }
    input { flex:1; padding:12px; border-radius:12px; border:1px solid #1e4c6e; background:#0f1d36; color:#fff; }
    button { padding:12px 18px; border-radius:12px; border:none; background:#00e5ff; color:#030812; font-weight:700; }
  </style>
</head>
<body>
  <div class="orb">JARVIS</div>
  <div id="log" class="card">Ready. Connected via Cloudflare Pages Function (/api/gemini).</div>
  <div class="row">
    <input id="prompt" placeholder="Ask JARVIS..." />
    <button onclick="send()">Send</button>
  </div>
  <script>
    if ('serviceWorker' in navigator) navigator.serviceWorker.register('/sw.js');
    async function send() {
      const el = document.getElementById('prompt');
      const log = document.getElementById('log');
      const q = el.value.trim();
      if (!q) return;
      el.value = '';
      log.innerHTML += '<p><b>You:</b> ' + q + '</p>';
      try {
        const res = await fetch('/api/gemini', { method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify({ prompt: q }) });
        const data = await res.json();
        log.innerHTML += '<p><b>JARVIS:</b> ' + (data.text || data.error) + '</p>';
      } catch (e) {
        log.innerHTML += '<p style="color:#ff3d57">Network error: ' + e.message + '</p>';
      }
    }
  </script>
</body>
</html>"""
                ),
                GeneratedFileSpec(
                    path = "manifest.webmanifest",
                    description = "PWA install manifest for Android Chrome",
                    content = """{
  "name": "JARVIS Mobile PWA",
  "short_name": "JARVIS",
  "start_url": "/",
  "display": "standalone",
  "background_color": "#030812",
  "theme_color": "#00e5ff"
}"""
                ),
                GeneratedFileSpec(
                    path = "sw.js",
                    description = "Service Worker for offline shell caching",
                    content = """const CACHE = 'jarvis-pwa-v1';
self.addEventListener('install', e => e.waitUntil(caches.open(CACHE).then(c => c.addAll(['/','/index.html','/manifest.webmanifest']))));
self.addEventListener('fetch', e => {
  if (e.request.url.includes('/api/')) return;
  e.respondWith(caches.match(e.request).then(r => r || fetch(e.request)));
});"""
                ),
                GeneratedFileSpec(
                    path = "functions/api/gemini.js",
                    description = "Cloudflare Pages Function keeping GEMINI_API_KEY server-side",
                    content = """export async function onRequestPost({ request, env }) {
  try {
    const { prompt } = await request.json();
    if (!prompt || typeof prompt !== 'string') {
      return Response.json({ error: 'Invalid prompt' }, { status: 400 });
    }
    if (!env.GEMINI_API_KEY) {
      return Response.json({ error: 'GEMINI_API_KEY secret not configured in Cloudflare.' }, { status: 500 });
    }
    const apiUrl = 'https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent';
    const upstream = await fetch(apiUrl, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'x-goog-api-key': env.GEMINI_API_KEY
      },
      body: JSON.stringify({
        contents: [{ role: 'user', parts: [{ text: prompt }] }]
      })
    });
    if (upstream.status === 429) {
      return Response.json({ error: 'Free quota reached. Please retry later.' }, { status: 429 });
    }
    const json = await upstream.json();
    const text = json?.candidates?.[0]?.content?.parts?.[0]?.text || 'No response';
    return Response.json({ text });
  } catch (err) {
    return Response.json({ error: err.message }, { status: 500 });
  }
}"""
                ),
                GeneratedFileSpec(
                    path = "wrangler.toml",
                    description = "Cloudflare Pages configuration",
                    content = """name = "jarvis-mobile-pwa"
pages_build_output_dir = "."
compatibility_date = "2026-01-01"
"""
                )
            )
        )
    }
}
