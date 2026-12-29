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
            text = "Reisblik Viewer 2.3"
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
            setOnClickListener { selectedHtmlPath?.let { openPage(it) } }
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
        if (htmlPaths.isEmpty()) return
        val labels = htmlPaths.map { it.replace("/", "  ›  ") }.toTypedArray()
        val current = htmlPaths.indexOf(selectedHtmlPath).coerceAtLeast(0)
        android.app.AlertDialog.Builder(this)
            .setTitle("Kies een reisdag (${htmlPaths.size} pagina's)")
            .setSingleChoiceItems(labels, current) { dialog, which ->
                selectedHtmlPath = htmlPaths[which]
                pageButton.text = selectedHtmlPath!!.substringAfterLast('/')
                dialog.dismiss()
                openPage(selectedHtmlPath!!)
            }
            .setNegativeButton("Annuleren", null)
            .show()
    }

    private fun openPage(path: String) {
        val uri = files[path] ?: run {
            status.text = "Pagina niet gevonden: $path"
            return
        }
        try {
            status.text = "Pagina openen: $path"
            val html = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: throw IllegalStateException("HTML-bestand kon niet worden gelezen")
            currentPath = path
            val pageDir = path.substringBeforeLast('/', "")
            val base = "https://reisblik.local/" + encodePath(pageDir) + if (pageDir.isEmpty()) "" else "/"
            web.loadDataWithBaseURL(base, html, "text/html", "UTF-8", null)
            status.text = "Geopend: $path"
        } catch (e: Exception) {
            status.text = "Openen mislukt (${e.javaClass.simpleName}): ${e.message ?: "geen foutdetails"}"
            Toast.makeText(this, "HTML openen mislukt", Toast.LENGTH_LONG).show()
        }
    }

    private inner class ReisblikClient : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            val url = request?.url ?: return null
            if (url.scheme != "https" || url.host != "reisblik.local") return null
            val relative = try { URLDecoder.decode(url.path ?: "", "UTF-8").trimStart('/') }
                catch (_: Exception) { url.path?.trimStart('/') ?: "" }
            val path = files.keys.firstOrNull { it.equals(relative, true) }
                ?: files.keys.firstOrNull { it.substringAfterLast('/').equals(relative.substringAfterLast('/'), true) }
                ?: return WebResourceResponse("text/plain", "UTF-8", 404, "Not found", emptyMap(), null)
            return try {
                val mime = mimeFor(path) ?: when {
                    path.endsWith(".html", true) || path.endsWith(".htm", true) -> "text/html"
                    path.endsWith(".css", true) -> "text/css"
                    path.endsWith(".js", true) -> "application/javascript"
                    else -> "application/octet-stream"
                }
                WebResourceResponse(mime, null, contentResolver.openInputStream(files[path]!!))
            } catch (_: Exception) {
                WebResourceResponse("text/plain", "UTF-8", 403, "Cannot read file", emptyMap(), null)
            }
        }

        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val url = request?.url ?: return false
            val scheme = (url.scheme ?: "").lowercase(Locale.ROOT)
            if (scheme == "https" && url.host == "reisblik.local") {
                val requested = try { URLDecoder.decode(url.path ?: "", "UTF-8").trimStart('/') }
                    catch (_: Exception) { url.path?.trimStart('/') ?: "" }
                val path = files.keys.firstOrNull { it.equals(requested, true) }
                    ?: files.keys.firstOrNull { it.substringAfterLast('/').equals(requested.substringAfterLast('/'), true) }
                if (path != null && (path.endsWith(".html", true) || path.endsWith(".htm", true))) {
                    selectedHtmlPath = path
                    pageButton.text = path.substringAfterLast('/')
                    openPage(path)
                } else {
                    Toast.makeText(this@MainActivity, "Bestand niet gevonden: $requested", Toast.LENGTH_LONG).show()
                }
                return true
            }
            if (scheme == "file") {
                val requested = try { URLDecoder.decode(url.path ?: "", "UTF-8") } catch (_: Exception) { url.path ?: "" }
                val leaf = requested.substringAfterLast('/').substringAfterLast('\\')
                val path = files.keys.firstOrNull { it.substringAfterLast('/').equals(leaf, true) }
                if (path != null && (path.endsWith(".html", true) || path.endsWith(".htm", true))) {
                    selectedHtmlPath = path
                    pageButton.text = path.substringAfterLast('/')
                    openPage(path)
                } else {
                    Toast.makeText(this@MainActivity, "Pagina niet gevonden: $leaf", Toast.LENGTH_LONG).show()
                }
                return true
            }
            return false
        }
    }

    private fun showWelcome() {
        web.loadDataWithBaseURL("https://reisblik.local/", """
            <html><meta name="viewport" content="width=device-width, initial-scale=1">
            <body style="font:16px sans-serif;padding:18px;color:#333">
            <h2>Welkom bij Reisblik Viewer 2.3</h2>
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
