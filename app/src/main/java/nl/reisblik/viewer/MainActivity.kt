package nl.reisblik.viewer

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.*
import android.widget.*
import androidx.documentfile.provider.DocumentFile
import java.io.ByteArrayOutputStream

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private lateinit var web: WebView
    private var treeUri: Uri? = null
    private var currentFolder: DocumentFile? = null
    private val mime = mapOf("html" to "text/html", "htm" to "text/html", "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg", "png" to "image/png", "gif" to "image/gif", "webp" to "image/webp",
        "svg" to "image/svg+xml", "css" to "text/css", "js" to "text/javascript")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18,18,18,12) }
        val title = TextView(this).apply { text = "Reisblik Viewer – proef 0.1"; textSize = 21f }
        val info = TextView(this).apply {
            text = "Kies één keer een Reisblik-map in OneDrive. Daarna kun je HTML-pagina's en foto's vanuit die map openen."
            textSize = 14f
        }
        val choose = Button(this).apply { text = "Kies Reisblik-map"; setOnClickListener { chooseFolder() } }
        val back = Button(this).apply { text = "← Terug naar map"; setOnClickListener { showFolder(currentFolder?.parentFile) } }
        root.addView(title); root.addView(info); root.addView(choose); root.addView(back)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = true
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val uri = request?.url ?: return null
                    if (uri.scheme != "reisblik") return super.shouldInterceptRequest(view, request)
                    val rel = Uri.decode(uri.path ?: "").trimStart('/')
                    val file = findByRelativePath(rel) ?: return WebResourceResponse("text/plain", "UTF-8", 404, "Not found", emptyMap(), "Niet gevonden".byteInputStream())
                    return try {
                        val ext = file.name?.substringAfterLast('.', "")?.lowercase() ?: ""
                        val stream = contentResolver.openInputStream(file.uri)!!
                        WebResourceResponse(mime[ext] ?: contentResolver.getType(file.uri) ?: "application/octet-stream", null, stream)
                    } catch (e: Exception) { null }
                }
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val u = request?.url ?: return false
                    if (u.scheme == "http" || u.scheme == "https") return false
                    if (u.scheme == "file" || u.scheme == "content") return true
                    if (u.scheme == "reisblik") {
                        val rel = Uri.decode(u.path ?: "").trimStart('/')
                        val f = findByRelativePath(rel)
                        if (f?.isFile == true && (f.name?.endsWith(".html", true) == true || f.name?.endsWith(".htm", true) == true)) {
                            openHtml(f)
                            return true
                        }
                    }
                    return false
                }
            }
        }
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        if (savedInstanceState != null) {
            val s = savedInstanceState.getString("tree")
            if (s != null) restoreTree(Uri.parse(s))
        }
    }

    private fun chooseFolder() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(i, 41)
    }

    @Deprecated("Deprecated in Android API but widely compatible")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 41 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            try { contentResolver.takePersistableUriPermission(uri, flags) } catch (_: Exception) {}
            restoreTree(uri)
        }
    }

    private fun restoreTree(uri: Uri) {
        treeUri = uri
        currentFolder = DocumentFile.fromTreeUri(this, uri)
        showFolder(currentFolder)
    }

    private fun showFolder(folder: DocumentFile?) {
        if (folder == null) return
        currentFolder = folder
        val html = StringBuilder()
        html.append("<html><meta name='viewport' content='width=device-width,initial-scale=1'><body style='font:16px sans-serif;padding:12px'>")
        html.append("<h2>").append(esc(folder.name ?: "Reisblik-map")).append("</h2>")
        val items = folder.listFiles().sortedWith(compareBy<DocumentFile>({ !it.isDirectory }, { it.name?.lowercase() ?: "" }))
        for (f in items) {
            val name = esc(f.name ?: "zonder naam")
            if (f.isDirectory) html.append("<p>📁 <a href='folder:").append(Uri.encode(f.uri.toString())).append("'>").append(name).append("</a></p>")
            else if (f.name?.endsWith(".html", true) == true || f.name?.endsWith(".htm", true) == true)
                html.append("<p>📄 <a href='open:").append(Uri.encode(f.uri.toString())).append("'>").append(name).append("</a></p>")
        }
        html.append("<p style='color:#666'>Foto's worden automatisch geladen wanneer een HTML-pagina ernaar verwijst.</p></body></html>")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val u = request?.url?.toString() ?: return false
                if (u.startsWith("folder:")) { val f = findByUri(Uri.decode(u.removePrefix("folder:"))); showFolder(f); return true }
                if (u.startsWith("open:")) { val f = findByUri(Uri.decode(u.removePrefix("open:"))); if (f != null) openHtml(f); return true }
                return false
            }
        }
        web.loadDataWithBaseURL("https://reisblik.local/", html.toString(), "text/html", "UTF-8", null)
    }

    private fun openHtml(file: DocumentFile) {
        try {
            val input = contentResolver.openInputStream(file.uri) ?: return
            val bytes = input.readBytes()
            val parent = file.parentFile ?: currentFolder
            currentFolder = parent
            val basePath = parent?.uri?.toString() ?: ""
            val html = String(bytes, Charsets.UTF_8)
            web.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val u = request?.url ?: return null
                    if (u.scheme != "https" || u.host != "reisblik.local") return super.shouldInterceptRequest(view, request)
                    val path = Uri.decode(u.path ?: "").trimStart('/')
                    val target = resolveRelative(parent, path) ?: return WebResourceResponse("text/plain", "UTF-8", 404, "Not found", emptyMap(), ByteArray(0).inputStream())
                    return try {
                        val ext = target.name?.substringAfterLast('.', "")?.lowercase() ?: ""
                        WebResourceResponse(mime[ext] ?: contentResolver.getType(target.uri) ?: "application/octet-stream", null, contentResolver.openInputStream(target.uri))
                    } catch (_: Exception) { null }
                }
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val u = request?.url ?: return false
                    if (u.scheme == "https" && u.host == "reisblik.local") {
                        val target = resolveRelative(parent, Uri.decode(u.path ?: "").trimStart('/'))
                        if (target != null && target.isFile && target.name?.endsWith(".html", true) == true) { openHtml(target); return true }
                    }
                    return false
                }
            }
            val base = "https://reisblik.local/"
            web.loadDataWithBaseURL(base, html, "text/html", "UTF-8", null)
        } catch (e: Exception) {
            Toast.makeText(this, "Pagina kon niet worden geopend: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun resolveRelative(folder: DocumentFile?, path: String): DocumentFile? {
        var f = folder ?: return null
        val clean = path.substringBefore('#').substringBefore('?')
        for (part in clean.split('/').filter { it.isNotBlank() && it != "." }) {
            if (part == "..") { f = f.parentFile ?: return null }
            else f = f.findFile(part) ?: return null
        }
        return f
    }
    private fun findByRelativePath(path: String): DocumentFile? = resolveRelative(currentFolder, path)
    private fun findByUri(s: String): DocumentFile? {
        val uri = Uri.parse(s)
        fun walk(f: DocumentFile): DocumentFile? {
            if (f.uri == uri) return f
            if (f.isDirectory) for (c in f.listFiles()) { val found = walk(c); if (found != null) return found }
            return null
        }
        return treeUri?.let { DocumentFile.fromTreeUri(this, it)?.let { root -> walk(root) } }
    }
    private fun esc(s: String) = s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("'","&#39;")
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); treeUri?.let { outState.putString("tree", it.toString()) } }
}
