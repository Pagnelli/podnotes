package org.agnelli.podnotes

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import org.agnelli.podnotes.ui.BarreHaut
import org.agnelli.podnotes.ui.Couleurs
import org.agnelli.podnotes.ui.ecran
import java.io.File

/**
 * Article généré, affiché tel qu'il sera publié. On peut l'ouvrir dans le navigateur,
 * le partager, ou garder le fichier source HTML dans Téléchargements/PodNotes.
 */
class ArticleActivity : ComponentActivity() {
    companion object {
        const val GUID = "guid"
        const val TYPE = "type"
    }

    private lateinit var fichier: File
    private lateinit var nomExport: String

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val e = Catalogue.trouver(this, intent.getStringExtra(GUID))
        val type = TypeArticle.parId(intent.getStringExtra(TYPE))
        val f = e?.let { Productions.article(this, it.guid, type) }
        if (e == null || f == null) {
            finish()
            return
        }
        fichier = f
        nomExport = "${Store.nomDeBase(Sources.parId(e.source), e)} - ${type.nom}.html"
        ecran {
            Column(Modifier.fillMaxSize()) {
                BarreHaut(titre = type.nom, sousTitre = e.titre, retour = { finish() }) {
                    IconButton(onClick = { ouvrirNavigateur() }) { Icon(Icons.Rounded.OpenInBrowser, "Ouvrir dans le navigateur", tint = Couleurs.Attenue) }
                    IconButton(onClick = { telecharger() }) { Icon(Icons.Rounded.Download, "Enregistrer le fichier HTML", tint = Couleurs.Attenue) }
                    IconButton(onClick = { partager() }) { Icon(Icons.Rounded.Share, "Partager", tint = Couleurs.Accent) }
                }
                AndroidView(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            // les liens (Wikipédia) s'ouvrent dans le navigateur, pas dans l'aperçu
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(v: WebView, r: android.webkit.WebResourceRequest): Boolean {
                                    if (r.url.scheme != "http" && r.url.scheme != "https") return false
                                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, r.url)) }
                                    return true
                                }
                            }
                            // le lecteur de l'épisode et ses horodatages cliquables ont besoin d'un peu de JavaScript
                            settings.javaScriptEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            loadDataWithBaseURL(null, fichier.readText(), "text/html", "utf-8", null)
                        }
                    },
                )
            }
        }
    }

    private fun copie(): File = fichier.copyTo(File(File(cacheDir, "export").apply { mkdirs() }, nomExport), overwrite = true)

    private fun uri(f: File): Uri = FileProvider.getUriForFile(this, BuildConfig.APPLICATION_ID + ".files", f)

    private fun ouvrirNavigateur() {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri(copie()), "text/html").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(i)
        } catch (ex: ActivityNotFoundException) {
            Toast.makeText(this, "Aucun navigateur ne sait ouvrir ce fichier ; il est enregistré dans Téléchargements/PodNotes.", Toast.LENGTH_LONG).show()
            telecharger()
        }
    }

    private fun telecharger() {
        val ok = Store.copierDansTelechargements(this, copie())
        Toast.makeText(this, if (ok) "Fichier HTML enregistré dans Téléchargements/PodNotes" else "Enregistrement impossible", Toast.LENGTH_SHORT).show()
    }

    private fun partager() {
        val f = copie()
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/html").putExtra(Intent.EXTRA_STREAM, uri(f))
                    .putExtra(Intent.EXTRA_SUBJECT, f.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                "Partager l'article",
            )
        )
    }
}
