package nl.reisblik.viewer

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.webkit.*
import android.widget.*
import android.view.ViewGroup
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var status: TextView
    private lateinit var pageButton: Button
    private var selectedHtmlPath: String? = null
    private lateinit var openButton: Button
    private val files = linkedMapOf<String, Uri>() // relative path -> document URI
    private var treeUri: Uri? = null
    private var currentPath: String = ""
    private var htmlPaths: List<String> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 12)
        }
        root.addView(TextView(this).apply {
            text = "Reisblik Viewer 2.2"
            textSize = 22f
        })
        root.addView(TextView(this).apply {
            text = "Kies één keer de hoofdmap van de reis. De app zoekt daarna zelf alle HTML-pagina's en foto's in de onderliggende mappen."
            textSize = 14f
            setPadding(0, 8, 0, 8)
        })
        root.addView(Button(this).apply {
            text = "Kies hoofdmap van de reis"
            setOnClickListener { chooseFolder() }
        })
        status = TextView(this).apply {
            text = "Nog geen reismap gekozen."
            setPadding(0, 8, 0, 4)
        }
        root.addView(status)
        root.addView(TextView(this).apply { text = "Gevonden HTML-pagina's:" })
        pageButton = Button(this).apply {
            text = "Kies een HTML-pagina"
            isEnabled = false
            setOnClickListener { showHtmlChoices() }
        }
        root.addView(pageButton)
        openButton = Button(this).apply {
            text = "Open geselecteerde HTML"
            isEnabled = false
            setOnClickListener {
                val path = selectedHtmlPath
                if (path == null) {
                    status.text = "Kies eerst een HTML-pagina."
                    showHtmlChoices()
                } else {
                    status.text = "Pagina wordt geopend: $path"
                    openPage(path)
                }
            }
        }
        root.addView(openButton)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = ReisblikClient()
        }
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        showWelcome()
    }

    private fun chooseFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_TREE)
    }

    @Deprecated("Deprecated API retained for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_TREE || resultCode != RESULT_OK) return
        val uri = data?.data ?: run { status.text = "Geen map ontvangen."; return }
        val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        try { contentResolver.takePersistableUriPermission(uri, flags) } catch (_: Exception) {}
        treeUri = uri
        scanTree(uri)
    }

    private fun scanTree(tree: Uri) {
        files.clear()
        status.text = "Reismappen worden gelezen…"
        val rootId = try { DocumentsContract.getTreeDocumentId(tree) } catch (e: Exception) {
            status.text = "Kan de gekozen map niet openen: ${e.message}"; return
        }
        var htmlCount = 0
        var imageCount = 0
        var visited = 0
        val errors = mutableListOf<String>()
        fun walk(documentId: String, relativeDir: String, depth: Int) {
            if (depth > 12 || visited > 20000) return
            val children = try { DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId) }
                catch (_: Exception) { return }
            try {
                contentResolver.query(children, arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                ), null, null, null)?.use { c ->
                    val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    while (c.moveToNext()) {
                        visited++
                        if (idCol < 0 || nameCol < 0) continue
                        val id = c.getString(idCol) ?: continue
                        val name = c.getString(nameCol) ?: continue
                        val mime = if (mimeCol >= 0) c.getString(mimeCol) ?: "" else ""
                        val rel = if (relativeDir.isEmpty()) name else "$relativeDir/$name"
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            walk(id, rel, depth + 1)
                        } else {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                            files[rel] = docUri
                            if (name.endsWith(".html", true) || name.endsWith(".htm", true)) htmlCount++
                            if (isImage(name)) imageCount++
                        }
                        if (visited > 20000) break
                    }
                } ?: errors.add("Mapinhoud niet beschikbaar: $relativeDir")
            } catch (e: Exception) {
                errors.add("$relativeDir: ${e.javaClass.simpleName}")
            }
        }
        walk(rootId, "", 0)
        htmlPaths = files.keys.filter { it.endsWith(".html", true) || it.endsWith(".htm", true) }.sorted()
        pageButton.isEnabled = htmlPaths.isNotEmpty()
        openButton.isEnabled = htmlPaths.isNotEmpty()
        status.text = "${files.size} bestanden gevonden • $htmlCount HTML-pagina's • $imageCount foto's" +
            if (errors.isNotEmpty()) "\nLet op: ${errors.size} mappen konden niet volledig worden gelezen." else ""
        if (htmlPaths.isEmpty()) {
            Toast.makeText(this, "Geen HTML-pagina's gevonden. Controleer of de gekozen map de reis-hoofdmap is.", Toast.LENGTH_LONG).show()
        } else {
            // Prefer a file named index.html or hoofdpagina.html; otherwise first page.
            val preferred = htmlPaths.indexOfFirst {
                it.substringAfterLast('/').equals("hoofdpagina.html", true) ||
                it.substringAfterLast('/').equals("index.html", true)
            }
            selectedHtmlPath = htmlPaths[if (preferred >= 0) preferred else 0]
            pageButton.text = selectedHtmlPath!!.substringAfterLast('/')
            Toast.makeText(this, "$htmlCount HTML-pagina's gevonden. Tik op de paginanaam om een andere te kiezen.", Toast.LENGTH_LONG).show()
        }
    }


    private fun showHtmlChoices() {
        if (htmlPaths.isEmpty()) {
            Toast.makeText(this, "Er zijn nog geen HTML-pagina's gevonden.", Toast.LENGTH_LONG).show()
            return
        }
        val labels = htmlPaths.map { it.replace("/", "  ›  ") }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("Tik op de reisdag die je wilt openen")
            .setItems(labels) { dialog, which ->
                if (which in htmlPaths.indices) {
                    selectedHtmlPath = htmlPaths[which]
                    pageButton.text = selectedHtmlPath!!.substringAfterLast('/')
                    status.text = "Geselecteerd: ${selectedHtmlPath}\nPagina wordt geopend…"
                    dialog.dismiss()
                    openPage(selectedHtmlPath!!)
                }
            }
            .setNegativeButton("Annuleren", null)
            .show()
    }

    private fun openPage(path: String) {
        val uri = files[path] ?: run {
            status.text = "Pagina niet gevonden: $path"; return
        }
        try {
            val html = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: throw IllegalStateException("HTML-bestand kon niet worden gelezen")
            currentPath = path
            val pageDir = path.substringBeforeLast('/', "")
            val rendered = rewriteResources(html, pageDir)
            web.loadDataWithBaseURL("https://reisblik.local/${encodePath(pageDir)}/", rendered, "text/html", "UTF-8", null)
            status.text = "Geopend: $path"
        } catch (e: Exception) {
            status.text = "Openen mislukt (${e.javaClass.simpleName}): ${e.message ?: "geen foutdetails"}"
            Toast.makeText(this, "HTML openen mislukt", Toast.LENGTH_LONG).show()
        }
    }

    private fun rewriteResources(html: String, pageDir: String): String {
        val attr = Regex("""(?i)(\b(?:src|poster)\s*=\s*)(["'])([^"']+)(\2)""")
        var out = attr.replace(html) { m ->
            val ref = m.groupValues[3]
            val resolved = resolvePath(pageDir, ref)
            val uri = resolved?.let { files[it] }
            val data = uri?.let { readAsDataUrl(it, resolved) }
            if (data != null) m.groupValues[1] + m.groupValues[2] + data + m.groupValues[4] else m.value
        }
        val css = Regex("""(?i)(url\(\s*)(["']?)([^)"']+)(["']?)(\s*\))""")
        out = css.replace(out) { m ->
            val resolved = resolvePath(pageDir, m.groupValues[3].trim())
            val data = resolved?.let { files[it] }?.let { readAsDataUrl(it, resolved) }
            if (data != null) m.groupValues[1] + m.groupValues[2] + data + m.groupValues[4] + m.groupValues[5] else m.value
        }
        return out
    }

    private fun readAsDataUrl(uri: Uri, path: String): String? = try {
        val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val mime = mimeFor(path) ?: return null
        "data:$mime;base64," + android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
    } catch (_: Exception) { null }

    private fun resolvePath(baseDir: String, reference: String): String? {
        val raw = reference.substringBefore('?').substringBefore('#').trim()
        if (raw.isEmpty() || raw.startsWith("data:", true) || raw.startsWith("http:", true) ||
            raw.startsWith("https:", true) || raw.startsWith("javascript:", true)) return null
        var path = raw
        if (path.startsWith("file:", true)) {
            val parsed = try { Uri.parse(path).path ?: path } catch (_: Exception) { path }
            path = parsed
        }
        path = try { URLDecoder.decode(path, "UTF-8") } catch (_: Exception) { path }
        path = path.replace('\\', '/')
        // Old Windows absolute links: use the suffix beginning at a known relative day folder if possible.
        val normalized = if (path.startsWith("/")) path.trimStart('/') else
            (if (baseDir.isEmpty()) path else "$baseDir/$path")
        val stack = mutableListOf<String>()
        for (part in normalized.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                else -> stack.add(part)
            }
        }
        val candidate = stack.joinToString("/")
        files.keys.firstOrNull { it.equals(candidate, true) }?.let { return it }
        val leaf = candidate.substringAfterLast('/')
        return files.keys.firstOrNull { it.substringAfterLast('/').equals(leaf, true) }
    }

    private inner class ReisblikClient : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val url = request?.url ?: return false
            val scheme = (url.scheme ?: "").lowercase(Locale.ROOT)
            if (scheme == "https" && url.host == "reisblik.local") {
                val requested = try { URLDecoder.decode(url.path ?: "", "UTF-8").trimStart('/') } catch (_: Exception) { url.path?.trimStart('/') ?: "" }
                val path = resolvePath(currentPath.substringBeforeLast('/', ""), requested)
                if (path != null && (path.endsWith(".html", true) || path.endsWith(".htm", true))) {
                    selectedHtmlPath = path
                    pageButton.text = path.substringAfterLast('/')
                    openPage(path)
                } else {
                    Toast.makeText(this@MainActivity, "Vervolgpagina niet gevonden: $requested", Toast.LENGTH_LONG).show()
                }
                return true
            }
            if (scheme == "file") {
                val requested = URLDecoder.decode(url.path ?: "", "UTF-8")
                val leaf = requested.substringAfterLast('/').substringAfterLast('\\')
                val path = files.keys.firstOrNull { it.substringAfterLast('/').equals(leaf, true) }
                if (path != null && (path.endsWith(".html", true) || path.endsWith(".htm", true))) openPage(path)
                else Toast.makeText(this@MainActivity, "Pagina niet gevonden: $leaf", Toast.LENGTH_LONG).show()
                return true
            }
            return false
        }
    }

    private fun showWelcome() {
        web.loadDataWithBaseURL("https://reisblik.local/", """
            <html><meta name="viewport" content="width=device-width, initial-scale=1">
            <body style="font:16px sans-serif;padding:18px;color:#333">
            <h2>Welkom bij Reisblik Viewer 2.2</h2>
            <p>Kies één keer de hoofdmap van je reis. De app zoekt daarna automatisch alle HTML-pagina's en foto's in de submappen.</p>
            </body></html>
        """.trimIndent(), "text/html", "UTF-8", null)
    }

    private fun isImage(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT) in
        listOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "avif")

    private fun mimeFor(path: String): String? = when (path.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "svg" -> "image/svg+xml"
        "avif" -> "image/avif"
        else -> null
    }

    private fun encodePath(path: String): String = path.split('/').joinToString("/") {
        URLEncoder.encode(it, "UTF-8").replace("+", "%20")
    }

    companion object { private const val REQUEST_TREE = 72 }
}
