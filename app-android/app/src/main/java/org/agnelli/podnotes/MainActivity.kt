package org.agnelli.podnotes

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.agnelli.podnotes.ui.BarreHaut
import org.agnelli.podnotes.ui.Carte
import org.agnelli.podnotes.ui.Couleurs
import org.agnelli.podnotes.ui.LogoEmission
import org.agnelli.podnotes.ui.Mono
import org.agnelli.podnotes.ui.Separateur
import org.agnelli.podnotes.ui.TexteDiscret
import org.agnelli.podnotes.ui.ecran
import org.agnelli.podnotes.ui.rememberRafraichisseur
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Les épisodes d'une émission, groupés par jour. On y arrive depuis l'accueil. */
class MainActivity : ComponentActivity() {
    companion object {
        const val SOURCE = "source"
    }

    private lateinit var src: Source
    private var episodes: List<Episode> = emptyList()
    @Volatile private var chargement = false
    private var etat by mutableStateOf("")
    private var signal: (() -> Unit)? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        src = Sources.parId(intent.getStringExtra(SOURCE))
        episodes = Catalogue.episodes(this, src)
        ecran { Episodes() }
        if (episodes.isEmpty()) rafraichir()
    }

    override fun onResume() {
        super.onResume()
        episodes = Catalogue.episodes(this, src)
        Nouveautes.marquerVu(this, src, episodes)
        signal?.invoke()
    }

    private fun rafraichir(fin: () -> Unit = {}) {
        if (chargement) {
            fin()
            return
        }
        chargement = true
        etat = "Mise à jour…"
        signal?.invoke()
        Thread {
            val r = runCatching { Catalogue.rafraichir(this, src) }
            runOnUiThread {
                chargement = false
                fin()
                if (isDestroyed) return@runOnUiThread
                r.onSuccess { (l, nouveaux) ->
                    episodes = l
                    Nouveautes.marquerVu(this, src, l)
                    etat = "À jour · ${l.size} épisode" + (if (l.size > 1) "s" else "") +
                        (if (nouveaux > 0 && l.size != nouveaux) " · $nouveaux nouveau" + (if (nouveaux > 1) "x" else "") else "")
                }
                r.onFailure { e ->
                    etat = if (episodes.isEmpty()) "Flux inaccessible : ${e.message}" else {
                        "Hors ligne · liste du " + SimpleDateFormat("d MMMM à HH:mm", Locale.FRANCE).format(Date(Store.dateFlux(this, src)))
                    }
                }
                signal?.invoke()
            }
        }.start()
    }

    // ---------------------------------------------------------------- écran

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    @NonSkippableComposable
    private fun Episodes() {
        // téléchargements et calculs avancent en fond : relecture toutes les secondes
        val r = rememberRafraichisseur(1000)
        signal = { r.signaler() }
        val v = r.version
        val tirer = rememberPullToRefreshState()
        if (tirer.isRefreshing) {
            LaunchedEffect(true) { rafraichir { tirer.endRefresh() } }
        }

        Column(Modifier.fillMaxSize()) {
            BarreHaut(
                titre = src.nom, sousTitre = src.diffuseur, retour = { finish() },
                gauche = { LogoEmission(src, 44.dp) },
            ) {
                if (chargement && !tirer.isRefreshing) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Couleurs.Accent)
                    Spacer(Modifier.width(10.dp))
                }
                OutlinedIconButton(onClick = { rafraichir() }, border = BorderStroke(1.dp, Couleurs.Bord)) {
                    Icon(Icons.Rounded.Refresh, "Mettre à jour", tint = Couleurs.Attenue)
                }
            }
            if (etat.isNotEmpty()) {
                TexteDiscret(etat, modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 6.dp))
            }
            // la mémoire est transcrite d'office par le serveur : pas de case à cocher
            if (Partage.actif(this@MainActivity) && src.id != Sources.TROUVAILLES.id && src.type != Memoire.TYPE) CaseServeur(v)
            Box(Modifier.weight(1f).fillMaxWidth().nestedScroll(tirer.nestedScrollConnection)) {
                val jours = Feed.jours(episodes)
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
                ) {
                    if (jours.isEmpty()) {
                        item {
                            TexteDiscret(
                                "Aucun épisode pour l'instant. Les dernières publications arrivent…",
                                taille = 14.sp, couleur = Couleurs.Attenue, modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                    }
                    items(jours, key = { it.cle }) { j ->
                        CarteJour(j, v)
                        Spacer(Modifier.height(12.dp))
                    }
                }
                PullToRefreshContainer(
                    state = tirer, modifier = Modifier.align(Alignment.TopCenter),
                    containerColor = Couleurs.Surface2, contentColor = Couleurs.Accent,
                )
            }
        }
    }

    /**
     * Case « Télécharger et transcrire sur le serveur » : le serveur récupère alors chaque nouvel épisode de
     * cette émission et le transcrit, sans que le téléphone ait à s'en occuper. Rien sans la case.
     */
    @Composable
    @NonSkippableComposable
    private fun CaseServeur(@Suppress("UNUSED_PARAMETER") version: Int) {
        val coche = Sources.serveur(src.id) != null
        Surface(
            onClick = {
                Sources.changerServeur(this, src.id, !coche)
                signal?.invoke()
            },
            color = Color.Transparent,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        ) {
            Row(Modifier.padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Checkbox(
                    checked = coche,
                    onCheckedChange = {
                        Sources.changerServeur(this@MainActivity, src.id, it)
                        signal?.invoke()
                    },
                    colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = Couleurs.Accent, checkmarkColor = Couleurs.Fond),
                )
                Column(Modifier.weight(1f)) {
                    Text("Télécharger et transcrire sur le serveur", fontSize = 13.5.sp, color = Couleurs.Texte)
                    Text(
                        if (coche) "Chaque nouvel épisode est récupéré et transcrit par le serveur depuis le ${Sources.serveur(src.id)?.let { jourCourt(it) }}."
                        else "Le serveur récupère chaque nouvel épisode et le transcrit ; tu n'as plus qu'à l'écouter.",
                        fontSize = 11.5.sp, lineHeight = 14.sp, color = Couleurs.Discret,
                    )
                }
            }
        }
    }

    private fun jourCourt(iso: String): String = runCatching {
        SimpleDateFormat("d MMMM", Locale.FRANCE).format(SimpleDateFormat("yyyy-MM-dd", Locale.FRANCE).parse(iso)!!)
    }.getOrDefault(iso)

    private fun quiParle(e: Episode): String = buildString {
        if (!e.animateur.isNullOrBlank()) {
            append(e.animateur)
            if (e.invites.isNotEmpty()) append(" reçoit ")
        }
        append(e.invites.joinToString(", ") { it.nom })
    }

    @Composable
    @NonSkippableComposable
    private fun CarteJour(j: Jour, @Suppress("UNUSED_PARAMETER") version: Int) {
        Carte(rembourrage = 0.dp) {
            val jour = SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(Date(j.date)).replaceFirstChar { it.uppercase() }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp)) {
                Text(jour, style = MaterialTheme.typography.titleSmall)
                if (src.parties) {
                    val qui = quiParle(j.parties.first())
                    if (qui.isNotBlank()) {
                        Text(qui, style = MaterialTheme.typography.bodySmall, color = Couleurs.Attenue, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            for (e in j.parties) {
                Separateur()
                LigneEpisode(e)
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun LigneEpisode(e: Episode) {
        val c = this
        val telecharge = Store.estTelecharge(c, src, e)
        val nNotes = Store.notes(c, e.guid).size
        val pos = Store.position(c, e.guid)
        val dl = Downloads.etat(e.guid)
        val meta = mutableListOf<String>()
        if (e.dureeSec > 0) meta.add("durée ${Store.court(e.dureeSec * 1000)}")
        meta.add(
            when {
                telecharge -> "téléchargé"
                dl != null && Downloads.enCours(e.guid) -> "téléchargement ${(dl.progression * 100).toInt()} %"
                else -> "à télécharger"
            }
        )
        when {
            Diarisation.enCoursPour(e.guid) -> meta.add("calcul ${((Diarisation.courant?.progres ?: 0f) * 100).toInt()} %")
            Transcriptions.existe(c, e.guid) -> meta.add("texte")
            Diarisation.existe(c, e.guid) -> meta.add("diarisé")
        }
        if (Historique.estFini(c, e.guid)) meta.add("terminé") else if (pos > 5000) meta.add("reprise à ${Store.court(pos)}")
        if (nNotes > 0) meta.add(if (nNotes > 1) "$nNotes notes" else "1 note")

        val ouvrir = { startActivity(Intent(c, PlayerActivity::class.java).putExtra(PlayerActivity.GUID, e.guid)) }
        Surface(onClick = ouvrir, color = Color.Transparent) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (src.parties) {
                    Text(e.partie.toString(), fontFamily = Mono, fontSize = 11.sp, color = Couleurs.Discret, modifier = Modifier.width(20.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(e.titre, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Normal)
                    if (!src.parties) {
                        val qui = quiParle(e)
                        if (qui.isNotBlank()) {
                            Text(
                                qui, style = MaterialTheme.typography.bodySmall, color = Couleurs.Attenue, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                    }
                    Text(
                        meta.joinToString("  ·  "), fontSize = 11.5.sp,
                        color = if (nNotes > 0) Couleurs.Accent else Couleurs.Discret, modifier = Modifier.padding(top = 5.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                if (telecharge) {
                    FilledIconButton(
                        onClick = ouvrir, modifier = Modifier.size(40.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
                    ) { Icon(Icons.Rounded.PlayArrow, "Écouter") }
                } else if (dl != null && Downloads.enCours(e.guid)) {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { dl.progression }, modifier = Modifier.size(34.dp), strokeWidth = 3.dp,
                            color = Couleurs.Accent, trackColor = Couleurs.Bord2,
                        )
                    }
                } else {
                    OutlinedIconButton(onClick = ouvrir, modifier = Modifier.size(40.dp), border = BorderStroke(1.dp, Couleurs.Bord2)) {
                        Icon(Icons.Rounded.CloudDownload, "Télécharger", tint = Couleurs.Attenue, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

