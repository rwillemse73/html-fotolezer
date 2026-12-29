package nl.reisblik.viewer

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.*
import android.widget.*
import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private lateinit var web: WebView
    private lateinit var status: TextView
    private val selectedFiles = linkedMapOf<String, Uri>()
    private var pendingHtmlName: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 12)
        }
        val heading = TextView(this).apply {
            text = "Reisblik Viewer 0.7"
            textSize = 22f
        }
        val explanation = TextView(this).apply {
            text = "Kies via de gewone Android-bestandskiezer je HTML-pagina en de bijbehorende foto's uit OneDrive."
            textSize = 14f
        }
        val choose = Button(this).apply {
            text = "Kies reisbestanden"
            setOnClickListener { chooseFiles() }
        }
        status = TextView(this).apply {
            text = "Nog geen bestanden gekozen."
            textSize = 13f
        }
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = true
            webViewClient = ViewerClient()
        }
        root.addView(heading)
        root.addView(explanation)
        root.addView(choose)
        root.addView(status)
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        showWelcome()
    }

    private fun chooseFiles() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_FILES)
    }

    @Deprecated("Deprecated API retained for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_FILES || resultCode != RESULT_OK || data == null) return

        val incoming = mutableListOf<Uri>()
        data.data?.let { incoming.add(it) }
        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { incoming.add(it) }
        }
        if (incoming.isEmpty()) return

        val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        incoming.forEach { uri ->
            try { contentResolver.takePersistableUriPermission(uri, flags) } catch (_: Exception) {}
            val name = displayName(uri) ?: return@forEach
            selectedFiles[name] = uri
        }

        val htmlFiles = selectedFiles.keys.filter { it.endsWith(".html", true) || it.endsWith(".htm", true) }
        status.text = "${selectedFiles.size} bestanden geselecteerd • ${htmlFiles.size} HTML-pagina('s)"
        val target = pendingHtmlName
        val chosen = if (target != null) htmlFiles.firstOrNull { it.equals(target, true) } else null
        val firstHtml = chosen ?: htmlFiles.firstOrNull()
        if (firstHtml != null) {
            pendingHtmlName = null
            openHtml(firstHtml)
        } else {
            Toast.makeText(this, "Selecteer ook een HTML-bestand.", Toast.LENGTH_LONG).show()
        }
    }

    private fun openHtml(name: String) {
        val uri = selectedFiles[name] ?: return
        try {
            val html = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: throw IllegalStateException("HTML-bestand kon niet worden gelezen")

            // Embed selected images and other local resources as data URLs. This mirrors
            // the working HTML Viewer 1.3 approach, avoiding dependence on sibling-file access.
            var rendered = html
            val replacements = linkedMapOf<String, String>()
            for ((fileName, fileUri) in selectedFiles) {
                val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                val mime = mimeType(ext) ?: continue
                if (ext in listOf("html", "htm")) continue
                val bytes = contentResolver.openInputStream(fileUri)?.use { it.readBytes() } ?: continue
                val encoded = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                val dataUrl = "data:$mime;base64,$encoded"
                replacements[fileName] = dataUrl
                replacements[fileName.replace(" ", "%20")] = dataUrl
                replacements[fileName.replace(" ", "%20").replace("'", "%27")] = dataUrl
            }

            // Replace relative filename references, including common URL-encoded spaces.
            for ((fileName, dataUrl) in replacements) {
                rendered = rendered.replace("=\"$fileName\"", "=\"$dataUrl\"", ignoreCase = true)
                rendered = rendered.replace("='$fileName'", "='$dataUrl'", ignoreCase = true)
                val encoded = fileName.replace(" ", "%20")
                rendered = rendered.replace("=\"$encoded\"", "=\"$dataUrl\"", ignoreCase = true)
                rendered = rendered.replace("='$encoded'", "='$dataUrl'", ignoreCase = true)
                rendered = rendered.replace("url($fileName)", "url($dataUrl)", ignoreCase = true)
                rendered = rendered.replace("url('$fileName')", "url('$dataUrl')", ignoreCase = true)
                rendered = rendered.replace("url(\"$fileName\")", "url(\"$dataUrl\")", ignoreCase = true)
            }

            // Keep the original relative path as a base for links and any resources not embedded.
            web.webViewClient = ViewerClient()
            web.loadDataWithBaseURL("https://reisblik.local/", rendered, "text/html", "UTF-8", null)
            status.text = "Geopend: $name • ${selectedFiles.size} bestanden beschikbaar"
        } catch (e: Exception) {
            Toast.makeText(this, "Pagina kon niet worden geopend: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private inner class ViewerClient : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val url = request?.url ?: return false
            val scheme = url.scheme ?: return false
            if (scheme == "https" && url.host == "reisblik.local") {
                val path = URLDecoder.decode(url.path ?: "", "UTF-8").trimStart('/')
                val fileName = path.substringAfterLast('/')
                val match = selectedFiles.keys.firstOrNull { it.equals(fileName, true) }
                if (match != null && (match.endsWith(".html", true) || match.endsWith(".htm", true))) {
                    openHtml(match)
                } else {
                    pendingHtmlName = fileName
                    Toast.makeText(this@MainActivity, "Kies de bestanden uit de map van $fileName", Toast.LENGTH_LONG).show()
                    chooseFiles()
                }
                return true
            }
            return false
        }
    }

    private fun displayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) { null }
    }

    private fun mimeType(ext: String): String? = when (ext) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "svg" -> "image/svg+xml"
        "avif" -> "image/avif"
        "bmp" -> "image/bmp"
        "css" -> "text/css"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        else -> null
    }

    private fun showWelcome() {
        val html = """
            <html><meta name="viewport" content="width=device-width, initial-scale=1">
            <body style="font:16px sans-serif;padding:18px;color:#333">
            <h2>Welkom bij Reisblik Viewer</h2>
            <p>Tik op <b>Kies reisbestanden</b> en selecteer via de gewone Android-bestandskiezer
            de HTML-pagina en de foto's die daarbij horen.</p>
            <p>Tip: gebruik in OneDrive de optie om meerdere bestanden te selecteren.</p>
            </body></html>
        """.trimIndent()
        web.loadDataWithBaseURL("https://reisblik.local/", html, "text/html", "UTF-8", null)
    }

    companion object { private const val REQUEST_FILES = 41 }
}
