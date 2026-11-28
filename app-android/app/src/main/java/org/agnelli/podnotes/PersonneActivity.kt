package org.agnelli.podnotes

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.agnelli.podnotes.ui.BarreHaut
import org.agnelli.podnotes.ui.Couleurs
import org.agnelli.podnotes.ui.Separateur
import org.agnelli.podnotes.ui.TexteDiscret
import org.agnelli.podnotes.ui.ecran
import org.agnelli.podnotes.ui.rememberRafraichisseur
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Les apparitions d'une personne suivie, toutes émissions confondues ; un toucher ouvre l'épisode. */
class PersonneActivity : ComponentActivity() {
    companion object {
        const val NOM = "nom"
    }

    private lateinit var nom: String
    @Volatile private var recherche = false
    private var signal: (() -> Unit)? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        nom = intent.getStringExtra(NOM) ?: run { finish(); return }
        Personnes.marquerVues(this)
        ecran { Ecran() }
    }

    private fun chercher() {
        if (recherche) return
        recherche = true
        signal?.invoke()
        Thread {
            runCatching { Personnes.rafraichir(this, local = true) }
            recherche = false
            runOnUiThread {
                Personnes.marquerVues(this)
                signal?.invoke()
            }
        }.start()
    }

    private fun ouvrir(t: Personnes.Trouvaille, lire: Boolean) {
        Thread {
            val e = Personnes.episode(this, t)
            runOnUiThread {
                startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.GUID, e.guid).putExtra(PlayerActivity.LIRE, lire))
            }
        }.start()
    }

    @Composable
    @NonSkippableComposable
    private fun Ecran() {
        val r = rememberRafraichisseur()
        signal = { r.signaler() }
        @Suppress("UNUSED_VARIABLE") val v = r.version
        val liste = Personnes.de(this, nom)
        Column(Modifier.fillMaxSize()) {
            BarreHaut(titre = nom, sousTitre = "Personne suivie", retour = { finish() }) {
                if (recherche) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Couleurs.Accent)
                    Spacer(Modifier.width(10.dp))
                } else {
                    OutlinedIconButton(onClick = { chercher() }, border = BorderStroke(1.dp, Couleurs.Bord)) {
                        Icon(Icons.Rounded.Refresh, "Chercher maintenant", tint = Couleurs.Attenue)
                    }
                }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp)) {
                if (liste.isEmpty()) {
                    item {
                        TexteDiscret(
                            if (recherche) "Recherche en cours " + (if (RadioFrance.disponible()) "sur Radio France, " else "") + "dans tes émissions et dans les autres podcasts…"
                            else "Aucune apparition ces derniers jours. " + (if (Edition.publique) "PodNotes cherche toutes les 6 heures au plus" else "Le serveur cherche chaque matin") + " ; touche ↻ pour chercher maintenant.",
                            taille = 14.sp, couleur = Couleurs.Attenue, modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
                items(liste, key = { it.guid }) { t ->
                    Ligne(t)
                    Separateur()
                }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun Ligne(t: Personnes.Trouvaille) {
        Surface(onClick = { ouvrir(t, false) }, color = Color.Transparent) {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val chez = t.emission + if (t.diffuseur.isNotBlank() && t.diffuseur != t.emission) " · ${t.diffuseur}" else ""
                    Text(chez, fontSize = 12.sp, color = Couleurs.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        t.titre, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                        maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
                    )
                    val duree = if (t.dureeS > 0) " · ${Store.court(t.dureeS * 1000)}" else ""
                    Text(
                        "${t.role} · " + SimpleDateFormat("EEE d MMM", Locale.FRANCE).format(Date(t.date)) + duree,
                        fontSize = 12.sp, color = Couleurs.Discret, modifier = Modifier.padding(top = 3.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlinedIconButton(onClick = { ouvrir(t, true) }, border = BorderStroke(1.dp, Couleurs.Bord2)) {
                    Icon(Icons.Rounded.PlayArrow, "Écouter", tint = Couleurs.Accent)
                }
            }
        }
        Spacer(Modifier.height(0.dp))
    }
}
