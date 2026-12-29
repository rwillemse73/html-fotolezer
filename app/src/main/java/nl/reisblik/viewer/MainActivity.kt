package nl.reisblik.viewer

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.*
import android.widget.*
import java.net.URLDecoder
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private lateinit var web: WebView
    private lateinit var status: TextView
    private lateinit var fileList: TextView
    private lateinit var htmlPicker: Spinner
    private lateinit var openButton: Button
    private val selectedFiles = linkedMapOf<String, Uri>()
    private var pendingHtmlName: String? = null
    private var htmlNames = listOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 12)
        }
        val heading = TextView(this).apply {
            text = "Reisblik Viewer 1.0"
            textSize = 22f
            setPadding(0, 0, 0, 8)
        }
        val explanation = TextView(this).apply {
            text = "Selecteer in OneDrive de HTML-pagina en de bijbehorende foto's. Controleer hieronder eerst wat Android werkelijk heeft geselecteerd."
            textSize = 14f
            setPadding(0, 0, 0, 8)
        }
        val choose = Button(this).apply {
            text = "Kies reisbestanden"
            setOnClickListener { chooseFiles() }
        }
        status = TextView(this).apply {
            text = "Nog geen bestanden gekozen."
            textSize = 14f
            setPadding(0, 8, 0, 4)
        }
        htmlPicker = Spinner(this)
        openButton = Button(this).apply {
            text = "Open HTML"
            isEnabled = false
            setOnClickListener {
                val selected = htmlPicker.selectedItem as? String
                if (selected != null) openHtml(selected)
            }
        }
        fileList = TextView(this).apply {
            textSize = 13f
            setTextIsSelectable(true)
            setPadding(8, 8, 8, 8)
        }
        val listScroll = ScrollView(this).apply {
            addView(fileList)
            layoutParams = LinearLayout.LayoutParams(-1, 150)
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
        root.addView(TextView(this).apply { text = "HTML-pagina om te openen:"; textSize = 13f })
        root.addView(htmlPicker)
        root.addView(openButton)
        root.addView(TextView(this).apply { text = "Geselecteerde bestanden:"; textSize = 13f })
        root.addView(listScroll)
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        showWelcome()
    }

    private fun chooseFiles(targetHtmlName: String? = null) {
        // Keep earlier selections: a linked page may need files selected on
        // the previous page as well. New files are added to the current set.
        pendingHtmlName = targetHtmlName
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
        if (incoming.isEmpty()) {
            status.text = "Er zijn geen bestanden teruggegeven door de bestandskiezer."
            updateSelectionUi()
            return
        }

        val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        incoming.forEach { uri ->
            try { contentResolver.takePersistableUriPermission(uri, flags) } catch (_: Exception) {}
            val name = displayName(uri) ?: return@forEach
            if (selectedFiles.values.any { it == uri }) return@forEach
            // Keep duplicate display names visible and avoid silently overwriting one.
            var uniqueName = name
            var suffix = 2
            while (selectedFiles.containsKey(uniqueName)) {
                val dot = name.lastIndexOf('.')
                uniqueName = if (dot > 0) "${name.substring(0, dot)} ($suffix)${name.substring(dot)}" else "$name ($suffix)"
                suffix++
            }
            selectedFiles[uniqueName] = uri
        }
        updateSelectionUi()
        val target = pendingHtmlName
        if (target != null) {
            val match = findHtmlName(target)
            if (match != null) {
                pendingHtmlName = null
                openHtml(match)
            } else {
                status.text = "${selectedFiles.size} bestanden bewaard. Selecteer ook de vervolgpagina '$target' en de bijbehorende foto's."
                Toast.makeText(this, "De vervolgpagina '$target' zit nog niet in de selectie. Kies de HTML-pagina en foto's.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun updateSelectionUi() {
        htmlNames = selectedFiles.keys.filter {
            it.endsWith(".html", true) || it.endsWith(".htm", true)
        }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, htmlNames).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        htmlPicker.adapter = adapter
        openButton.isEnabled = htmlNames.isNotEmpty()

        val lines = selectedFiles.keys.mapIndexed { index, name ->
            val kind = if (name.endsWith(".html", true) || name.endsWith(".htm", true)) "HTML" else "bestand"
            "${index + 1}. [$kind] $name"
        }
        fileList.text = if (lines.isEmpty()) "Geen bestanden geselecteerd." else lines.joinToString("\n")
        status.text = "${selectedFiles.size} bestanden geselecteerd • ${htmlNames.size} HTML-pagina('s)"
        if (htmlNames.isEmpty()) {
            Toast.makeText(this, "Ik zie geen HTML-bestand in de selectie. Selecteer de HTML-pagina ook.", Toast.LENGTH_LONG).show()
        } else {
            val target = pendingHtmlName
            if (target != null) {
                val index = htmlNames.indexOfFirst { it.equals(target, true) }
                if (index >= 0) htmlPicker.setSelection(index)
            }
        }
    }

    private fun findHtmlName(requested: String): String? {
        val decoded = try { URLDecoder.decode(requested, "UTF-8") } catch (_: Exception) { requested }
        val wanted = decoded.substringAfterLast('/').substringAfterLast('\\').trim()
        return selectedFiles.keys.firstOrNull {
            (it.endsWith(".html", true) || it.endsWith(".htm", true)) && it.equals(wanted, true)
        }
    }

    private fun openHtml(name: String) {
        val uri = selectedFiles[name] ?: return
        try {
            val html = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: throw IllegalStateException("HTML-bestand kon niet worden gelezen")

            var rendered = html
            val imageData = linkedMapOf<String, String>()
            for ((fileName, fileUri) in selectedFiles) {
                val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                val mime = mimeType(ext) ?: continue
                if (ext in listOf("html", "htm")) continue
                val bytes = contentResolver.openInputStream(fileUri)?.use { it.readBytes() } ?: continue
                val encoded = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                imageData[fileName.lowercase(Locale.ROOT)] = "data:$mime;base64,$encoded"
            }

            // Resolve image references by their final filename. This supports
            // ./photo.jpg, images/photo.jpg, URL-encoded spaces and plain photo.jpg.
            fun replacementFor(reference: String): String? {
                val clean = reference.substringBefore('?').substringBefore('#')
                val finalPart = clean.substringAfterLast('/')
                val decoded = try { URLDecoder.decode(finalPart, "UTF-8") } catch (_: Exception) { finalPart }
                return imageData[decoded.lowercase(Locale.ROOT)]
            }

            val attributePattern = Regex(
                """(?i)(\b(?:src|poster)\s*=\s*)(["'])([^"']+)(\2)"""
            )
            rendered = attributePattern.replace(rendered) { match ->
                val dataUrl = replacementFor(match.groupValues[3])
                if (dataUrl != null) match.groupValues[1] + match.groupValues[2] + dataUrl + match.groupValues[4]
                else match.value
            }

            val cssUrlPattern = Regex("""(?i)(url\(\s*)(["']?)([^)"']+)(["']?)(\s*\))""")
            rendered = cssUrlPattern.replace(rendered) { match ->
                val dataUrl = replacementFor(match.groupValues[3].trim())
                if (dataUrl != null) match.groupValues[1] + match.groupValues[2] + dataUrl + match.groupValues[4] + match.groupValues[5]
                else match.value
            }

            web.webViewClient = ViewerClient()
            web.loadDataWithBaseURL("https://reisblik.local/", rendered, "text/html", "UTF-8", null)
            status.text = "Geopend: $name • ${selectedFiles.size} bestanden geselecteerd"
        } catch (e: Exception) {
            Toast.makeText(this, "Pagina kon niet worden geopend: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private inner class ViewerClient : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val url = request?.url ?: return false
            val scheme = (url.scheme ?: "").lowercase(Locale.ROOT)

            // Links in older Reisblik pages may still contain an absolute
            // Windows file:///C:/... path. Android cannot open that path;
            // use its final HTML filename to find or request the document.
            val isInternalPageLink =
                (scheme == "https" && url.host == "reisblik.local") || scheme == "file"

            if (isInternalPageLink) {
                val rawPath = url.path ?: ""
                val decodedPath = try { URLDecoder.decode(rawPath, "UTF-8") } catch (_: Exception) { rawPath }
                val fileName = decodedPath.substringAfterLast('/').substringAfterLast('\\')
                if (fileName.isBlank()) return true

                val match = findHtmlName(fileName)
                if (match != null) {
                    val index = htmlNames.indexOf(match)
                    if (index >= 0) htmlPicker.setSelection(index)
                    openHtml(match)
                } else {
                    Toast.makeText(
                        this@MainActivity,
                        "Selecteer de vervolgpagina '$fileName' én de foto's die daarbij horen.",
                        Toast.LENGTH_LONG
                    ).show()
                    chooseFiles(fileName)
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
            <p>Tik op <b>Kies reisbestanden</b>. Daarna zie je eerst een lijst met alle bestanden
            die Android heeft teruggegeven. Kies de gewenste HTML-pagina in de lijst en tik op
            <b>Open HTML</b>.</p>
            </body></html>
        """.trimIndent()
        web.loadDataWithBaseURL("https://reisblik.local/", html, "text/html", "UTF-8", null)
    }

    companion object { private const val REQUEST_FILES = 41 }
}
