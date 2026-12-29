package nl.reisblik.viewer

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var result: TextView
    private var treeUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }
        layout.addView(TextView(this).apply {
            text = "Reisblik – OneDrive maptoegangstest"
            textSize = 21f
        })
        layout.addView(TextView(this).apply {
            text = "Deze proef controleert of Android toegang kan geven tot de volledige reismap en de onderliggende dagmappen. Er worden geen bestanden gewijzigd."
            textSize = 15f
            setPadding(0, 16, 0, 16)
        })
        layout.addView(Button(this).apply {
            text = "Kies de hoofdmap van de reis"
            setOnClickListener { chooseFolder() }
        })
        result = TextView(this).apply {
            text = "Nog geen map gekozen."
            textSize = 14f
            setPadding(0, 20, 0, 8)
        }
        val scroll = ScrollView(this).apply {
            addView(result)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        layout.addView(scroll)
        setContentView(layout)
    }

    private fun chooseFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        startActivityForResult(intent, REQUEST_TREE)
    }

    @Deprecated("Deprecated API retained for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_TREE || resultCode != RESULT_OK) return
        val uri = data?.data
        if (uri == null) {
            result.text = "Android heeft geen map teruggegeven."
            return
        }
        treeUri = uri
        val flags = (data.flags and
            (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
        try {
            contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: Exception) {
            // Some document providers return a usable temporary grant only.
        }
        inspectTree(uri)
    }

    private fun inspectTree(uri: Uri) {
        val lines = mutableListOf<String>()
        lines += "Map geselecteerd:"
        lines += uri.toString()
        lines += ""
        try {
            val treeId = DocumentsContract.getTreeDocumentId(uri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(uri, treeId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                var count = 0
                while (cursor.moveToNext()) {
                    count++
                    val name = if (nameIndex >= 0) cursor.getString(nameIndex) else "(naam onbekend)"
                    val mime = if (mimeIndex >= 0) cursor.getString(mimeIndex) else ""
                    val kind = if (mime == DocumentsContract.Document.MIME_TYPE_DIR) "[MAP]" else "[BESTAND]"
                    lines += "$kind $name"
                    if (count >= 100) {
                        lines += "...weergave beperkt tot de eerste 100 items."
                        break
                    }
                }
                lines += ""
                lines += "Aantal zichtbare items (maximaal 100 getoond): $count"
                lines += if (count > 0) {
                    "RESULTAAT: Android kan de inhoud van deze map uitlezen."
                } else {
                    "RESULTAAT: map geopend, maar Android/OneDrive gaf geen zichtbare inhoud terug."
                }
            } ?: run {
                lines += "RESULTAAT: Android kon de inhoud van deze map niet opvragen (query gaf geen resultaat)."
            }
        } catch (e: Exception) {
            lines += "RESULTAAT: uitlezen mislukt."
            lines += "${e.javaClass.simpleName}: ${e.message ?: "geen foutdetails"}"
        }
        result.text = lines.joinToString("\n")
        Toast.makeText(this, "Maptoegangstest uitgevoerd", Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val REQUEST_TREE = 72
    }
}
