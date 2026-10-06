package org.agnelli.podnotes

import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.LruCache
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Hiking
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.agnelli.podnotes.ui.BarreHaut
import org.agnelli.podnotes.ui.Carte
import org.agnelli.podnotes.ui.Couleurs
import org.agnelli.podnotes.ui.Rubrique
import org.agnelli.podnotes.ui.Separateur
import org.agnelli.podnotes.ui.TexteDiscret
import org.agnelli.podnotes.ui.ecran
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Trouver une émission sans connaître son adresse RSS : recherche libre, thématiques
 * (classements France d'Apple Podcasts) et diffuseurs. Un toucher ouvre un aperçu ;
 * « Ajouter » l'installe dans les abonnements comme un flux collé à la main.
 */
class RechercheActivity : ComponentActivity() {
    /** Ce qu'affiche la liste : une recherche, une thématique ou un diffuseur. */
    private sealed class Vue(val titre: String) {
        class Recherche(val terme: String) : Vue("Résultats pour « $terme »")
        class Theme(val th: Thematique) : Vue(if (th.genreId == null) "Les plus écoutés en France" else "${th.nom} · classement France")
        class Editeur(val d: Diffuseur) : Vue("Émissions de ${d.nom}")
        class Chaine(val ch: RadioFrance.Chaine) : Vue("${ch.nom} · podcasts de la semaine")
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        ecran { Ecran() }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    @NonSkippableComposable
    private fun Ecran() {
        var saisie by remember { mutableStateOf("") }
        var vue by remember { mutableStateOf<Vue?>(null) }
        val resultats = remember { mutableStateListOf<Trouvee>() }
        var chargement by remember { mutableStateOf(false) }
        var erreur by remember { mutableStateOf<String?>(null) }
        var apercu by remember { mutableStateOf<Trouvee?>(null) }
        var ajouts by remember { mutableIntStateOf(0) }
        val messages = remember { SnackbarHostState() }
        val portee = rememberCoroutineScope()
        val clavier = LocalSoftwareKeyboardController.current

        // chaque nouvelle vue relance la requête ; l'ancienne est abandonnée si on change en route
        LaunchedEffect(vue) {
            val v = vue ?: return@LaunchedEffect
            chargement = true
            erreur = null
            resultats.clear()
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val c = this@RechercheActivity
                    when (v) {
                        is Vue.Recherche -> Annuaire.fusionner(
                            RadioFrance.rechercher(c, v.terme).map { Annuaire.depuisRadioFrance(it) },
                            runCatching { Annuaire.rechercher(v.terme) }.getOrElse { emptyList() },
                        )
                        is Vue.Theme -> Annuaire.fusionner(
                            RadioFrance.parTheme(c, v.th.genreId).map { Annuaire.depuisRadioFrance(it) },
                            Annuaire.classement(v.th),
                        )
                        is Vue.Editeur -> Annuaire.diffuseur(v.d)
                        is Vue.Chaine -> RadioFrance.parChaine(c, v.ch).map { Annuaire.depuisRadioFrance(it) }
                    }
                }
            }
            r.onSuccess { resultats.addAll(it) }
            r.onFailure { erreur = "Recherche impossible : ${it.message ?: "pas de réseau ?"}" }
            chargement = false
        }
        // recherche au fil de la frappe, après une courte pause
        LaunchedEffect(saisie) {
            val t = saisie.trim()
            if (t.length < 3) return@LaunchedEffect
            delay(600)
            vue = Vue.Recherche(t)
        }
        BackHandler(enabled = vue != null) {
            vue = null
            saisie = ""
        }

        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                BarreHaut(titre = "Rechercher des podcasts", sousTitre = "Thématiques, diffuseurs, recherche libre", retour = {
                    if (vue != null) {
                        vue = null
                        saisie = ""
                    } else {
                        finish()
                    }
                })
                OutlinedTextField(
                    value = saisie,
                    onValueChange = { saisie = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    placeholder = { Text("Émission, animateur, diffuseur…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Couleurs.Attenue) },
                    trailingIcon = {
                        if (saisie.isNotEmpty()) {
                            IconButton(onClick = {
                                saisie = ""
                                vue = null
                            }) { Icon(Icons.Rounded.Clear, "Effacer", tint = Couleurs.Attenue) }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        if (saisie.isNotBlank()) vue = Vue.Recherche(saisie.trim())
                        clavier?.hide()
                    }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Couleurs.Accent, unfocusedBorderColor = Couleurs.Bord2,
                        cursorColor = Couleurs.Accent, focusedContainerColor = Couleurs.Surface, unfocusedContainerColor = Couleurs.Surface,
                    ),
                )
                Spacer(Modifier.height(10.dp))
                AnimatedContent(targetState = vue, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "vue") { v ->
                    if (v == null) {
                        Accueil(
                            surTheme = { th -> clavier?.hide(); vue = Vue.Theme(th) },
                            surDiffuseur = { d -> clavier?.hide(); vue = Vue.Editeur(d) },
                            surChaine = { ch -> clavier?.hide(); vue = Vue.Chaine(ch) },
                        )
                    } else {
                        Resultats(v, resultats, chargement, erreur, ajouts) { apercu = it }
                    }
                }
            }
            SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) {
                Snackbar(it, containerColor = Couleurs.Surface2, contentColor = Couleurs.Texte, actionColor = Couleurs.Accent)
            }
        }

        apercu?.let { t ->
            Apercu(t, ajouts, surFermer = { apercu = null }) { fin ->
                portee.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { Annuaire.ajouter(this@RechercheActivity, t) } }
                    fin()
                    r.onSuccess {
                        ajouts++
                        messages.showSnackbar("${it.nom} ajoutée à tes abonnements")
                    }
                    r.onFailure { messages.showSnackbar("Ajout impossible : ${it.message}") }
                }
            }
        }
    }

    // ---------------------------------------------------------------- page d'accueil de la recherche

    @Composable
    @NonSkippableComposable
    private fun Accueil(surTheme: (Thematique) -> Unit, surDiffuseur: (Diffuseur) -> Unit, surChaine: (RadioFrance.Chaine) -> Unit) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Rubrique("Thématiques", Modifier.padding(start = 4.dp, top = 6.dp, bottom = 8.dp))
            Annuaire.THEMATIQUES.chunked(2).forEach { paire ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    paire.forEach { th ->
                        Tuile(th.nom, iconeTheme(th), Modifier.weight(1f), vedette = th.genreId == null) { surTheme(th) }
                    }
                    if (paire.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (RadioFrance.disponible()) {
                Rubrique("Radio France", Modifier.padding(start = 4.dp, top = 14.dp, bottom = 8.dp))
                RadioFrance.CHAINES.chunked(2).forEach { paire ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        paire.forEach { ch -> Tuile(ch.nom, Icons.Rounded.Radio, Modifier.weight(1f)) { surChaine(ch) } }
                        if (paire.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            Rubrique("Diffuseurs", Modifier.padding(start = 4.dp, top = 14.dp, bottom = 8.dp))
            Annuaire.DIFFUSEURS.chunked(2).forEach { paire ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    paire.forEach { d ->
                        Tuile(d.nom, if (d.tele) Icons.Rounded.Tv else Icons.Rounded.Radio, Modifier.weight(1f)) { surDiffuseur(d) }
                    }
                    if (paire.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun Tuile(nom: String, icone: ImageVector, modifier: Modifier, vedette: Boolean = false, surClic: () -> Unit) {
        Surface(
            onClick = surClic, modifier = modifier.height(56.dp), shape = MaterialTheme.shapes.medium,
            color = if (vedette) Couleurs.Surface2 else Couleurs.Surface,
            border = BorderStroke(1.dp, if (vedette) Couleurs.Accent else Couleurs.Bord),
        ) {
            Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icone, null, tint = Couleurs.Accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(nom, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }

    private fun iconeTheme(th: Thematique): ImageVector = when (th.genreId) {
        null -> Icons.Rounded.EmojiEvents
        1489 -> Icons.Rounded.Newspaper
        1321 -> Icons.Rounded.ShowChart
        1324 -> Icons.Rounded.Groups
        1487 -> Icons.Rounded.HistoryEdu
        1533 -> Icons.Rounded.Science
        1318 -> Icons.Rounded.Memory
        1511 -> Icons.Rounded.AccountBalance
        1301 -> Icons.Rounded.Palette
        1309 -> Icons.Rounded.Movie
        1310 -> Icons.Rounded.MusicNote
        1545 -> Icons.Rounded.SportsSoccer
        1307 -> Icons.Rounded.HealthAndSafety
        1304 -> Icons.Rounded.School
        1483 -> Icons.Rounded.AutoStories
        1488 -> Icons.Rounded.Gavel
        1303 -> Icons.Rounded.TheaterComedy
        1314 -> Icons.Rounded.SelfImprovement
        1305 -> Icons.Rounded.ChildCare
        1500 -> Icons.Rounded.Hiking
        else -> Icons.Rounded.Podcasts
    }

    // ---------------------------------------------------------------- résultats

    @Composable
    @NonSkippableComposable
    private fun Resultats(v: Vue, liste: List<Trouvee>, chargement: Boolean, erreur: String?, ajouts: Int, surOuvrir: (Trouvee) -> Unit) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 80.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(v.titre, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    if (!chargement && erreur == null) TexteDiscret("${liste.size}", taille = 12.sp)
                }
            }
            if (v is Vue.Recherche && v.terme.trim().contains(' ')) item { SuivrePersonne(v.terme.trim()) }
            when {
                chargement -> item {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Couleurs.Accent)
                    }
                }
                erreur != null -> item { TexteDiscret(erreur, taille = 13.5.sp, couleur = Couleurs.Rouge, modifier = Modifier.padding(8.dp)) }
                liste.isEmpty() -> item { TexteDiscret("Aucune émission trouvée.", taille = 13.5.sp, couleur = Couleurs.Attenue, modifier = Modifier.padding(8.dp)) }
                else -> items(liste, key = { "${it.type}:${it.id}:${it.flux}" }) { t ->
                    LigneTrouvee(t, ajouts, surOuvrir)
                    Separateur()
                }
            }
        }
    }

    /** Un nom tapé dans la recherche peut aussi devenir une personne suivie. */
    @Composable
    @NonSkippableComposable
    private fun SuivrePersonne(nom: String) {
        var suivie by remember(nom) { mutableStateOf(Personnes.suivies(this).any { Personnes.cle(it.nom) == Personnes.cle(nom) }) }
        Surface(
            onClick = {
                if (!suivie) {
                    Personnes.suivre(this, nom)
                    suivie = true
                    Thread { runCatching { Personnes.rafraichir(this, local = true) } }.start()
                }
            },
            shape = MaterialTheme.shapes.medium, color = Couleurs.Surface,
            border = BorderStroke(1.dp, if (suivie) Couleurs.Vert else Couleurs.Bord),
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (suivie) Icons.Rounded.Check else Icons.Rounded.Add, null, tint = if (suivie) Couleurs.Vert else Couleurs.Accent)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(if (suivie) "Tu suis « $nom »" else "Suivre la personne « $nom »", style = MaterialTheme.typography.bodyMedium)
                    TexteDiscret("Ses apparitions dans toutes les émissions, onglet Personnes suivies de l'accueil.", taille = 11.5.sp)
                }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun LigneTrouvee(t: Trouvee, @Suppress("UNUSED_PARAMETER") ajouts: Int, surOuvrir: (Trouvee) -> Unit) {
        val deja = Annuaire.dejaAjoutee(t)
        Surface(onClick = { surOuvrir(t) }, color = Couleurs.Fond) {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                ImageDistante(t.image, 56.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.nom, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(t.auteur, style = MaterialTheme.typography.bodySmall, color = Couleurs.Attenue, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // la provenance (annuaire interrogé) ne regarde pas l'auditeur : genre et nombre d'épisodes suffisent
                    val details = listOfNotNull(t.genre, if (t.episodes > 0) "${t.episodes} épisodes" else null)
                    if (details.isNotEmpty()) Text(details.joinToString(" · "), fontSize = 11.sp, color = Couleurs.Discret, maxLines = 1)
                }
                Spacer(Modifier.width(8.dp))
                if (deja) {
                    Icon(Icons.Rounded.Check, "Déjà dans tes abonnements", tint = Couleurs.Vert, modifier = Modifier.padding(10.dp))
                } else {
                    FilledTonalIconButton(
                        onClick = { surOuvrir(t) },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Couleurs.Surface2, contentColor = Couleurs.Accent),
                    ) { Icon(Icons.Rounded.Add, "Voir et ajouter") }
                }
            }
        }
    }

    // ---------------------------------------------------------------- aperçu

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    @NonSkippableComposable
    private fun Apercu(t: Trouvee, ajouts: Int, surFermer: () -> Unit, surAjouter: (() -> Unit) -> Unit) {
        val etat = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var enAjout by remember { mutableStateOf(false) }
        val deja = remember(ajouts) { Annuaire.dejaAjoutee(t) }
        val episodes by produceState<List<Episode>?>(null, t.flux) {
            value = withContext(Dispatchers.IO) { runCatching { Annuaire.apercu(t) }.getOrElse { emptyList() } }
        }
        ModalBottomSheet(onDismissRequest = surFermer, sheetState = etat, containerColor = Couleurs.Surface) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp).navigationBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ImageDistante(t.image, 88.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.nom, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(t.auteur, style = MaterialTheme.typography.bodySmall, color = Couleurs.Attenue, modifier = Modifier.padding(top = 2.dp))
                        val details = listOfNotNull(t.genre, if (t.episodes > 0) "${t.episodes} épisodes" else null)
                        if (details.isNotEmpty()) TexteDiscret(details.joinToString(" · "), modifier = Modifier.padding(top = 2.dp))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        enAjout = true
                        surAjouter { enAjout = false }
                    },
                    enabled = !deja && !enAjout,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
                ) {
                    when {
                        enAjout -> {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Couleurs.Fond)
                            Spacer(Modifier.width(10.dp))
                            Text("Ajout en cours…")
                        }
                        deja -> {
                            Icon(Icons.Rounded.Check, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Dans tes abonnements")
                        }
                        else -> {
                            Icon(Icons.Rounded.Add, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Ajouter à mes abonnements")
                        }
                    }
                }
                Rubrique("Derniers épisodes", Modifier.padding(top = 20.dp, bottom = 6.dp))
                val l = episodes
                when {
                    l == null -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(28.dp), color = Couleurs.Accent)
                    }
                    l.isEmpty() -> TexteDiscret("Pas d'épisode récent lisible dans ce flux.", taille = 13.sp)
                    else -> l.forEach { e ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Text(e.titre, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val date = SimpleDateFormat("d MMMM yyyy", Locale.FRANCE).format(Date(e.date))
                            val duree = if (e.dureeSec > 0) " · ${Store.court(e.dureeSec * 1000)}" else ""
                            TexteDiscret(date + duree, modifier = Modifier.padding(top = 2.dp))
                        }
                        Separateur()
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- images

    companion object {
        /** Logos déjà chargés : la liste défile sans retélécharger. */
        private val images = LruCache<String, ImageBitmap>(80)
    }

    /** Logo chargé depuis l'annuaire, réduit à la taille d'affichage ; initiale grise en attendant. */
    @Composable
    @NonSkippableComposable
    private fun ImageDistante(url: String?, taille: Dp) {
        val forme = RoundedCornerShape(taille * 0.2f)
        val image by produceState(url?.let { images.get(it) }, url) {
            if (url == null || value != null) return@produceState
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val cx = URL(url).openConnection() as HttpURLConnection
                    cx.connectTimeout = 10_000
                    cx.readTimeout = 15_000
                    val octets = try { cx.inputStream.use { it.readBytes() } } finally { cx.disconnect() }
                    val bornes = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(octets, 0, octets.size, bornes)
                    var echelle = 1
                    while (bornes.outWidth / (echelle * 2) >= 200) echelle *= 2
                    BitmapFactory.decodeByteArray(octets, 0, octets.size, BitmapFactory.Options().apply { inSampleSize = echelle })
                        ?.asImageBitmap()?.also { images.put(url, it) }
                }.getOrNull()
            }
        }
        val bm = image
        if (bm != null) {
            Image(bm, null, contentScale = ContentScale.Crop, modifier = Modifier.size(taille).clip(forme))
        } else {
            Box(Modifier.size(taille).clip(forme).background(Couleurs.Surface2), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Podcasts, null, tint = Couleurs.Discret, modifier = Modifier.size(taille * 0.4f))
            }
        }
    }
}
