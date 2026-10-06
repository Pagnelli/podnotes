package org.agnelli.podnotes

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.agnelli.podnotes.ui.Abonnement
import org.agnelli.podnotes.ui.BarreHaut
import org.agnelli.podnotes.ui.Couleurs
import org.agnelli.podnotes.ui.DialogueExport
import org.agnelli.podnotes.ui.LecteurResume
import org.agnelli.podnotes.ui.Mono
import org.agnelli.podnotes.ui.Pastille
import org.agnelli.podnotes.ui.Rafraichisseur
import org.agnelli.podnotes.ui.TexteDiscret
import org.agnelli.podnotes.ui.TexteMarkdown
import org.agnelli.podnotes.ui.couleur
import org.agnelli.podnotes.ui.ecran
import org.agnelli.podnotes.ui.rememberRafraichisseur
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Le texte de l'émission : chaque intervention dans la couleur de son locuteur,
 * les remarques en bulles à leur place, la phrase en cours suivie pendant la lecture.
 * Appui long sur une phrase : lire à partir d'ici, ou remarquer ce passage.
 * Le résumé de l'IA ouvre le fil ; ses réponses suivent chaque remarque.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
class TexteActivity : ComponentActivity() {
    companion object {
        const val GUID = "guid"

        /** Bulles de remarque : l'ambre de l'accent, très assombri, pour les distinguer du texte. */
        private val FOND_BULLE = Color(0xFF2A2318)
        private val BORD_BULLE = Color(0xFF4A3A20)
        private val ENCRE_BULLE = Color(0xFFE8D9BE)
        private val FOND_LECTEUR = Color(0xFF121517)
        private val SURLIGNE = Color(0x55E0A458)
        private val SURLIGNE_ACTUEL = Color(0xCCE0A458)
        /** Réponse de l'IA : fond neutre liseré d'ambre, pour ne pas la confondre avec la remarque de l'auditeur. */
        private val BORD_REPONSE = Color(0x73E0A458)
    }

    /** `cle` : identité stable dans la liste, pour que l'ajout d'une remarque ne fasse pas sauter le défilement. */
    private sealed class Element(val t: Int) {
        var cle = ""
    }

    private class ElPhrase(val p: Phrase, val entete: Boolean, val horo: Boolean) : Element(p.debutMs)
    private class ElNote(val n: Note) : Element(n.tMs)
    private class ElPub(val pub: Pub) : Element(pub.debutMs)

    private lateinit var ep: Episode
    private lateinit var src: Source
    private var r: Resultat? = null
    private var tr: Transcription? = null
    private var notes = mutableListOf<Note>()
    private var noms: Map<Int, NomLoc> = emptyMap()
    private var couleurs: Map<Int, Int> = emptyMap()
    private var etiquette = ""

    /** Le fil affiché ; remplacé d'un bloc à chaque chargement, ce qui recompose la liste. */
    private var elements by mutableStateOf<List<Element>>(emptyList())
    private var indexPhrases = IntArray(0)   // position dans elements de chaque phrase, par ordre de temps
    private var debutsPhrases = IntArray(0)

    private var courant by mutableIntStateOf(-1)
    private var suivre by mutableStateOf(true)
    private var suiviSuspenduJusqua by mutableLongStateOf(0L)

    private var rechercheOuverte by mutableStateOf(false)
    private var saisie by mutableStateOf("")
    private var recherche by mutableStateOf("")
    private var resultats by mutableStateOf(listOf<Int>())
    private var rangResultat by mutableIntStateOf(-1)

    private var menuPour by mutableStateOf<Element?>(null)
    private var edition by mutableStateOf<Phrase?>(null)
    private var reprendreApresEdition = false
    private var texteRemarque by mutableStateOf(TextFieldValue(""))
    private var aSupprimer by mutableStateOf<Note?>(null)

    private var lecteurNote: MediaPlayer? = null
    private var noteJouee by mutableLongStateOf(-1L)

    private var resume by mutableStateOf<Productions.Resume?>(null)
    private var resumeDeplie by mutableStateOf(false)
    private var lectureVoix by mutableStateOf(false)
    private var exportOuvert by mutableStateOf(false)
    /** Réponses dépliées, par remarque : tenu ici pour survivre au recyclage des lignes de la liste. */
    private val reponsesDepliees = mutableStateMapOf<Long, Boolean>()

    /** Posés par l'écran : le suivi et la recherche font défiler depuis du code ordinaire. */
    private var liste: LazyListState? = null
    private var portee: CoroutineScope? = null

    /** Presse-papiers : un passage (menu de l'appui long) ou toute la transcription (barre du haut). */
    private fun copier(texte: String) {
        val cp = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cp.setPrimaryClip(android.content.ClipData.newPlainText("PodNotes", texte))
        android.widget.Toast.makeText(this, "Copié", android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun copierTout() {
        val t = Consignes.transcription(this, ep) ?: return
        copier(t)
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val e = Catalogue.trouver(this, intent.getStringExtra(GUID))
        if (e == null) {
            finish()
            return
        }
        ep = e
        src = Sources.parId(e.source)
        charger()
        ecran { Ecran() }
    }

    override fun onStop() {
        super.onStop()
        arreterNote()
    }

    private fun charger() {
        r = Diarisation.charger(this, ep.guid)
        tr = Transcriptions.charger(this, ep.guid)
        notes = Store.notes(this, ep.guid)
        noms = Noms.details(this, ep.guid)
        couleurs = r?.couleurs() ?: emptyMap()
        etiquette = Transcriptions.etiquetteRemarque(this)
        resume = Productions.resume(this, ep.guid)
        construireElements()
    }

    /**
     * Signal de l'IA (étape, fin de calcul) : on relit seulement le résumé et les remarques,
     * et on ne reconstruit le fil que s'ils ont changé — les étapes se succèdent vite.
     */
    private fun rafraichirIA() {
        val res = Productions.resume(this, ep.guid)
        if (res?.texte != resume?.texte || res?.date != resume?.date) resume = res
        val l = Store.notes(this, ep.guid)
        if (l != notes) {
            notes = l
            construireElements()
        }
    }

    // ---------------------------------------------------------------- écran

    @Composable
    @NonSkippableComposable
    private fun Ecran() {
        val etat = rememberLazyListState()
        liste = etat
        portee = rememberCoroutineScope()
        // l'horloge ne passe que par les petits composants qui la lisent : le fil n'est pas recomposé à chaque tic
        val r = rememberRafraichisseur(400)
        val ecouteurLecteur: () -> Unit = remember { { r.signaler() } }
        Abonnement(Player::ecouter, Player::oublier, ecouteurLecteur)
        // une note vocale transcrite en arrière-plan apparaît sans rouvrir l'écran
        val ecouteurRemarques: (String) -> Unit = remember { { g -> if (g == ep.guid) charger() } }
        Abonnement(Remarques::ecouter, Remarques::oublier, ecouteurRemarques)
        // résumé terminé, réponse rédigée : visibles sans rouvrir l'écran
        val ecouteurIA: () -> Unit = remember { { rafraichirIA() } }
        Abonnement(IA::ecouter, IA::oublier, ecouteurIA)
        // la voix peut lire le résumé d'un autre épisode : seul celui-ci allume le bouton
        val ecouteurVoix: () -> Unit = remember { { lectureVoix = LectureVocale.enLecture && LectureVocale.guid == ep.guid } }
        Abonnement(LectureVocale::ecouter, LectureVocale::oublier, ecouteurVoix)
        LaunchedEffect(Unit) { ecouteurVoix() }

        LaunchedEffect(etat) {
            etat.interactionSource.interactions.collect { i ->
                // l'auditeur fait défiler lui-même : le suivi s'efface quelques secondes
                if (i is DragInteraction.Start || i is DragInteraction.Stop) {
                    suiviSuspenduJusqua = SystemClock.elapsedRealtime() + 8_000
                }
            }
        }

        val dictee = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val txt = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (res.resultCode == RESULT_OK && txt != null && edition != null) {
                val avant = texteRemarque.text.trim()
                val nouveau = if (avant.isEmpty()) txt else "$avant $txt"
                texteRemarque = TextFieldValue(nouveau, TextRange(nouveau.length))
            }
        }

        BackHandler(enabled = rechercheOuverte) { basculerRecherche() }
        Horloge(r)
        Column(Modifier.fillMaxSize()) {
            BarreTexte()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Fil(etat)
                BoutonSuivre(r, Modifier.align(Alignment.BottomEnd).padding(16.dp))
            }
            MiniLecteur(r)
        }
        menuPour?.let { Menu(it) }
        edition?.let { Editeur(it, dictee) }
        aSupprimer?.let { ConfirmerSuppression(it) }
        if (exportOuvert) DialogueExport(ep) { exportOuvert = false }
    }

    /** Relit la position de lecture à chaque tic ; Compose suspend les tics quand l'écran est caché. */
    @Composable
    @NonSkippableComposable
    private fun Horloge(r: Rafraichisseur) {
        val v = r.version
        LaunchedEffect(v) { suivreLecture() }
    }

    @Composable
    @NonSkippableComposable
    private fun BarreTexte() {
        AnimatedContent(
            targetState = rechercheOuverte,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "barre",
        ) { ouverte ->
            if (!ouverte) {
                BarreHaut(titre = "Texte · ${src.nom}", sousTitre = ep.titre, retour = { finish() }) {
                    IconButton(onClick = { basculerRecherche() }) {
                        Icon(Icons.Rounded.Search, "Chercher dans le texte", tint = Couleurs.Clair)
                    }
                    // sans IA réglée, la conversation ne mènerait nulle part : le bouton n'apparaît pas
                    if (ReglagesIA.prete(this@TexteActivity)) {
                        IconButton(onClick = {
                            startActivity(
                                Intent(this@TexteActivity, ConversationActivity::class.java).putExtra(ConversationActivity.GUID, ep.guid),
                            )
                        }) {
                            Icon(Icons.Rounded.Forum, "Poser une question à l'IA", tint = Couleurs.Clair)
                        }
                    }
                    IconButton(onClick = { copierTout() }) {
                        Icon(Icons.Rounded.ContentCopy, "Copier toute la transcription", tint = Couleurs.Clair)
                    }
                    IconButton(onClick = { exportOuvert = true }) {
                        Icon(Icons.Rounded.Share, "Exporter", tint = Couleurs.Accent)
                    }
                }
            } else {
                ChampRecherche()
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun ChampRecherche() {
        val focus = remember { FocusRequester() }
        val clavier = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) {
            focus.requestFocus()
            clavier?.show()
        }
        val boutons = IconButtonDefaults.iconButtonColors(contentColor = Couleurs.Clair, disabledContentColor = Couleurs.Bord2)
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { basculerRecherche() }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Fermer la recherche", tint = Couleurs.Attenue)
            }
            val compte = compteur()
            TextField(
                value = saisie,
                onValueChange = {
                    saisie = it
                    chercher(it)
                },
                modifier = Modifier.weight(1f).focusRequester(focus),
                placeholder = { Text("Chercher dans le texte") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = if (compte.isEmpty()) null else {
                    {
                        Text(
                            compte, fontFamily = Mono, fontSize = 12.sp,
                            color = if (resultats.isEmpty()) Couleurs.Rouge else Couleurs.Attenue,
                            modifier = Modifier.padding(end = 14.dp),
                        )
                    }
                },
                singleLine = true,
                shape = CircleShape,
                textStyle = MaterialTheme.typography.bodyLarge,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { clavier?.hide() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Couleurs.Surface2, unfocusedContainerColor = Couleurs.Surface2,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = Couleurs.Texte, unfocusedTextColor = Couleurs.Texte,
                    focusedPlaceholderColor = Couleurs.Discret, unfocusedPlaceholderColor = Couleurs.Discret,
                    focusedLeadingIconColor = Couleurs.Attenue, unfocusedLeadingIconColor = Couleurs.Attenue,
                    cursorColor = Couleurs.Accent,
                ),
            )
            IconButton(onClick = { resultatSuivant(-1) }, enabled = resultats.isNotEmpty(), colors = boutons) {
                Icon(Icons.Rounded.KeyboardArrowUp, "Résultat précédent")
            }
            IconButton(onClick = { resultatSuivant(1) }, enabled = resultats.isNotEmpty(), colors = boutons) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Résultat suivant")
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun Fil(etat: LazyListState) {
        val els = elements
        if (els.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                TexteDiscret("Pas encore de texte pour cet épisode.", taille = 14.sp, couleur = Couleurs.Attenue)
            }
            return
        }
        LazyColumn(
            state = etat,
            modifier = Modifier.fillMaxSize(),
            // marge basse : le bouton « Suivre la lecture » ne masque jamais la dernière phrase
            contentPadding = PaddingValues(start = 12.dp, end = 16.dp, bottom = 88.dp),
        ) {
            // en tête de liste : décale d'un rang les positions du fil (voir `amener`)
            resume?.let { res -> item(key = "resume", contentType = 3) { CarteResume(res) } }
            itemsIndexed(
                els,
                key = { _, el -> el.cle },
                contentType = { _, el ->
                    when (el) {
                        is ElPhrase -> 0
                        is ElNote -> 1
                        is ElPub -> 2
                    }
                },
            ) { i, el ->
                when (el) {
                    is ElPhrase -> LignePhrase(el, i)
                    is ElNote -> BulleNote(el, i)
                    is ElPub -> LignePub(el)
                }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun BoutonSuivre(r: Rafraichisseur, modifier: Modifier) {
        val v = r.version
        val visible = v >= 0 && suivre && courant >= 0 && actif() && Player.enLecture &&
            SystemClock.elapsedRealtime() < suiviSuspenduJusqua
        AnimatedVisibility(
            visible = visible,
            modifier = modifier,
            enter = fadeIn() + scaleIn(initialScale = 0.8f) + slideInVertically { it / 2 },
            exit = fadeOut() + scaleOut(targetScale = 0.8f),
        ) {
            ExtendedFloatingActionButton(
                onClick = {
                    suiviSuspenduJusqua = 0L
                    if (courant >= 0) amener(courant, 140)
                },
                icon = { Icon(Icons.Rounded.MyLocation, null) },
                text = { Text("Suivre la lecture") },
                containerColor = Couleurs.Accent,
                contentColor = Couleurs.Fond,
            )
        }
    }

    @Composable
    @NonSkippableComposable
    private fun MiniLecteur(r: Rafraichisseur) {
        val v = r.version
        val pret = v >= 0 && actif() && Player.estPret
        val joue = actif() && Player.enLecture
        val pos = if (pret) Player.position() else Store.position(this, ep.guid)
        val duree = if (pret) Player.duree() else ep.dureeSec * 1000
        Surface(color = FOND_LECTEUR, modifier = Modifier.fillMaxWidth()) {
            Column {
                if (duree > 0) {
                    LinearProgressIndicator(
                        progress = { (pos.toFloat() / duree).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = Couleurs.Accent, trackColor = Couleurs.Bord,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledIconButton(
                        onClick = { basculerLecture() },
                        modifier = Modifier.size(44.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
                    ) { Icon(if (joue) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (joue) "Pause" else "Lire") }
                    Text(
                        if (duree > 0) "${Store.court(pos)} / ${Store.court(duree)}" else Store.court(pos),
                        fontFamily = Mono, fontSize = 13.sp, color = Couleurs.Clair,
                        modifier = Modifier.weight(1f).padding(start = 12.dp),
                    )
                    FilterChip(
                        selected = suivre,
                        onClick = { basculerSuivi() },
                        label = { Text(if (suivre) "Suivi de la lecture" else "Suivi arrêté") },
                        leadingIcon = if (suivre) {
                            { Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp)) }
                        } else {
                            null
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.Transparent, labelColor = Couleurs.Discret,
                            selectedContainerColor = Couleurs.AccentSombre, selectedLabelColor = Couleurs.Accent,
                            selectedLeadingIconColor = Couleurs.Accent,
                        ),
                        border = BorderStroke(1.dp, if (suivre) Couleurs.Accent else Couleurs.Bord2),
                    )
                }
            }
        }
    }

    private fun basculerSuivi() {
        suivre = !suivre
        suiviSuspenduJusqua = 0L
        if (suivre && courant >= 0) amener(courant, 140)
    }

    // ---------------------------------------------------------------- contenu

    private fun nom(loc: Int): String {
        noms[loc]?.let { return it.nom }
        val i = r?.recurrentes?.indexOfFirst { it.loc == loc } ?: -1
        return if (i >= 0) "Locuteur ${i + 1}" else "Autre voix"
    }

    /** Fil unique : phrases, remarques et publicités, dans l'ordre du temps. */
    private fun construireElements() {
        val t = tr
        if (t == null) {
            elements = emptyList()
            indexPhrases = IntArray(0)
            debutsPhrases = IntArray(0)
            return
        }
        data class Brut(val t: Int, val ordre: Int, val el: Any)
        val bruts = mutableListOf<Brut>()
        t.phrases.forEach { bruts.add(Brut(it.debutMs, 1, it)) }
        r?.pubs?.forEach { bruts.add(Brut(it.debutMs, 0, it)) }
        notes.forEach { bruts.add(Brut(it.tMs, 2, it)) }
        // une clé en double ferait planter la liste : on suffixe au besoin
        val vues = HashSet<String>()
        fun unique(base: String): String {
            var k = base
            var n = 1
            while (!vues.add(k)) k = "$base#${n++}"
            return k
        }
        val fil = ArrayList<Element>(bruts.size)
        var dernierLoc = Int.MIN_VALUE
        var dernierHoro = -1_000_000
        val idx = mutableListOf<Int>()
        for (b in bruts.sortedWith(compareBy({ it.t }, { it.ordre }))) {
            when (val o = b.el) {
                is Phrase -> {
                    val entete = o.loc != dernierLoc
                    val horo = !entete && o.debutMs - dernierHoro >= 30_000
                    if (entete || horo) dernierHoro = o.debutMs
                    dernierLoc = o.loc
                    idx.add(fil.size)
                    fil.add(ElPhrase(o, entete, horo).apply { cle = unique("p${o.debutMs}") })
                }
                is Note -> {
                    fil.add(ElNote(o).apply { cle = unique("n${o.id}") })
                    dernierLoc = Int.MIN_VALUE
                }
                is Pub -> {
                    fil.add(ElPub(o).apply { cle = unique("a${o.debutMs}") })
                    dernierLoc = Int.MIN_VALUE
                }
            }
        }
        elements = fil
        indexPhrases = idx.toIntArray()
        debutsPhrases = IntArray(idx.size) { (fil[idx[it]] as ElPhrase).p.debutMs }
        if (recherche.isNotEmpty()) chercher(recherche, garderRang = true)
    }

    @Composable
    @NonSkippableComposable
    private fun LignePhrase(el: ElPhrase, pos: Int) {
        val actif = pos == courant
        val fond by animateColorAsState(if (actif) Couleurs.Surface2 else Couleurs.Surface2.copy(alpha = 0f), tween(400), label = "fond")
        val encre by animateColorAsState(if (actif) Couleurs.Texte else Couleurs.Clair, tween(400), label = "encre")
        val teinte = couleurs[el.p.loc]?.let { couleur(it) } ?: Couleurs.Pub
        val haptique = LocalHapticFeedback.current
        val q = recherche
        val actuel = rangResultat >= 0 && resultats.getOrNull(rangResultat) == pos
        val texte = remember(el.p.texte, q, actuel) { surligner(el.p.texte, q, actuel) }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(fond)
                .combinedClickable(
                    onClick = {},
                    onLongClick = {
                        haptique.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuPour = el
                    },
                )
                // barre de couleur du locuteur, dessinée plutôt que mesurée : moins coûteux dans une longue liste
                .drawBehind { drawRect(teinte, size = Size(4.dp.toPx(), size.height)) }
                .padding(start = 16.dp, top = 6.dp, end = 8.dp, bottom = 6.dp),
        ) {
            if (el.entete || el.horo) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (el.entete) {
                        val n = nom(el.p.loc)
                        Etiquette(remember(n, q, actuel) { surligner(n, q, actuel) }, teinte)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(Store.court(el.p.debutMs), fontFamily = Mono, fontSize = 11.5.sp, color = Couleurs.Discret)
                }
            }
            Text(texte, fontSize = 15.sp, lineHeight = 19.sp, color = encre)
        }
    }

    /** Nom du locuteur en étiquette teintée : repérable d'un coup d'œil en faisant défiler. */
    @Composable
    @NonSkippableComposable
    private fun Etiquette(nom: AnnotatedString, teinte: Color) {
        Row(
            Modifier.clip(CircleShape).background(teinte.copy(alpha = 0.14f)).padding(start = 8.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Pastille(teinte, largeur = 10.dp, hauteur = 8.dp)
            Spacer(Modifier.width(6.dp))
            Text(nom, color = teinte, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    @Composable
    @NonSkippableComposable
    private fun BulleNote(el: ElNote, pos: Int) {
        val n = el.n
        val haptique = LocalHapticFeedback.current
        val q = recherche
        val actuel = rangResultat >= 0 && resultats.getOrNull(rangResultat) == pos
        val attente = n.texte.isBlank()
        val corps = remember(n.texte, q, actuel) {
            if (attente) AnnotatedString("Transcription en attente…") else surligner(n.texte, q, actuel)
        }
        Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp)) {
            // coin bas droit resserré : la bulle « parle » depuis la marge, comme une messagerie
            Surface(
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 4.dp, bottomStart = 18.dp),
                color = FOND_BULLE,
                border = BorderStroke(1.dp, BORD_BULLE),
                modifier = Modifier.fillMaxWidth().padding(start = 28.dp),
            ) {
                Column(
                    Modifier
                        .combinedClickable(
                            onClick = { if (n.type == "vocal") jouerNote(n) },
                            onLongClick = {
                                haptique.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuPour = el
                            },
                        )
                        .padding(start = 14.dp, top = 10.dp, end = 14.dp, bottom = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (n.type == "vocal" && n.audio != null) {
                            val joue = noteJouee == n.id
                            Box(
                                Modifier.size(26.dp).clip(CircleShape).background(Couleurs.Accent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    if (joue) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    if (joue) "Arrêter la note" else "Écouter la note",
                                    tint = Couleurs.Fond, modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            Icon(Icons.Rounded.EditNote, null, tint = Couleurs.Accent, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(etiquette, fontSize = 12.5.sp, color = Couleurs.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(Store.court(n.tMs), fontFamily = Mono, fontSize = 11.5.sp, color = Couleurs.Accent)
                    }
                    Text(
                        corps, fontSize = 14.sp, lineHeight = 17.sp,
                        color = if (attente) Couleurs.Attenue else ENCRE_BULLE,
                        fontStyle = if (attente) FontStyle.Italic else FontStyle.Normal,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            val etatRep = n.reponseEtat
            when {
                etatRep == "attente" || etatRep == "calcul" -> AttenteReponse()
                else -> {
                    n.reponse?.let { BulleReponse(n.id, it, q, actuel) }
                    if (etatRep != null && etatRep.startsWith("erreur:")) {
                        TexteDiscret(
                            "Réponse de l'IA impossible : ${etatRep.removePrefix("erreur:")}",
                            modifier = Modifier.padding(start = 12.dp, end = 28.dp, top = 6.dp), taille = 12.5.sp, couleur = Couleurs.Rouge,
                        )
                    }
                }
            }
        }
    }

    /** Forme en miroir de la remarque : la réponse « parle » depuis l'autre marge. */
    private val formeReponse = RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 18.dp)

    @Composable
    @NonSkippableComposable
    private fun EnteteReponse() {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = Couleurs.Accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Réponse de l'IA", fontSize = 12.5.sp, color = Couleurs.Accent, fontWeight = FontWeight.Bold)
        }
    }

    /** Repliée à six lignes : une longue réponse ne doit pas noyer le texte de l'émission. */
    @Composable
    @NonSkippableComposable
    private fun BulleReponse(id: Long, reponse: String, q: String, actuel: Boolean) {
        // un résultat de recherche dans la réponse la déplie, sinon il resterait caché
        val trouve = q.length >= 2 && reponse.contains(q, ignoreCase = true)
        val deplie = reponsesDepliees[id] == true || trouve
        var deborde by remember(reponse) { mutableStateOf(false) }
        val corps = remember(reponse, q, actuel) { surligner(markdown(reponse), q, actuel) }
        Surface(
            shape = formeReponse,
            color = Couleurs.Surface2,
            border = BorderStroke(1.dp, BORD_REPONSE),
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 6.dp),
        ) {
            Column(
                Modifier
                    .clickable(enabled = deborde || deplie) { reponsesDepliees[id] = !deplie }
                    .animateContentSize()
                    .padding(start = 14.dp, top = 10.dp, end = 14.dp, bottom = 12.dp),
            ) {
                EnteteReponse()
                Text(
                    corps, fontSize = 14.sp, lineHeight = 18.sp, color = Couleurs.Clair,
                    maxLines = if (deplie) Int.MAX_VALUE else 6, overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!deplie) deborde = it.hasVisualOverflow },
                    modifier = Modifier.padding(top = 6.dp),
                )
                if (deborde || (deplie && !trouve)) {
                    Text(
                        if (deplie) "Replier" else "Lire la suite", fontSize = 12.5.sp, color = Couleurs.Accent,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun AttenteReponse() {
        Surface(
            shape = formeReponse,
            color = Couleurs.Surface2,
            border = BorderStroke(1.dp, BORD_REPONSE),
            modifier = Modifier.padding(start = 12.dp, end = 20.dp, top = 6.dp),
        ) {
            Row(Modifier.padding(start = 14.dp, top = 10.dp, end = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Couleurs.Accent)
                Spacer(Modifier.width(10.dp))
                Text("L'IA prépare une réponse…", fontSize = 13.sp, color = Couleurs.Attenue, fontStyle = FontStyle.Italic)
            }
        }
    }

    /**
     * Résumé de l'IA, replié d'office sur « En bref » : le texte de l'émission reste l'essentiel de l'écran.
     * Ses horodatages [mm:ss] lancent la lecture à ce moment et amènent la phrase correspondante.
     */
    @Composable
    @NonSkippableComposable
    private fun CarteResume(res: Productions.Resume) {
        val bref = remember(res.texte) { enBref(res.texte) }
        val deplie = resumeDeplie
        // le texte cliquable ne rend pas compte de son débordement : on l'estime, large, sur le texte brut
        val deborde = remember(res.texte) { res.texte.trim().lines().size > 4 || res.texte.length > 280 }
        val details = listOfNotNull(
            res.moteur.ifBlank { null },
            if (res.date > 0) SimpleDateFormat("d MMMM yyyy à HH:mm", Locale.FRANCE).format(Date(res.date)) else null,
        ).joinToString(" · ")
        Surface(
            shape = MaterialTheme.shapes.large,
            color = Couleurs.Surface,
            border = BorderStroke(1.dp, Couleurs.Bord2),
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 10.dp, bottom = 8.dp),
        ) {
            Column(
                Modifier
                    .clickable { resumeDeplie = !resumeDeplie }
                    .animateContentSize()
                    .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = Couleurs.Accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Résumé", style = MaterialTheme.typography.titleSmall)
                        if (details.isNotEmpty()) TexteDiscret(details, taille = 11.sp)
                    }
                    // replié, un simple bouton suffit ; déplié, le lecteur complet prend le relais sous le texte
                    if (!deplie) {
                        IconButton(onClick = {
                            if (lectureVoix) LectureVocale.pause() else LectureVocale.lire(this@TexteActivity, ep.guid, res.texte)
                        }) {
                            Icon(
                                if (lectureVoix) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                if (lectureVoix) "Mettre en pause le résumé" else "Écouter le résumé", tint = Couleurs.Accent,
                            )
                        }
                    } else {
                        Spacer(Modifier.height(48.dp))
                    }
                }
                TexteMarkdown(
                    texte = if (deplie || bref == null) res.texte else bref,
                    surHorodatage = { ms -> lireAuMoment(ms) },
                    modifier = Modifier.padding(top = 4.dp, end = 12.dp),
                    lignesMax = if (deplie) Int.MAX_VALUE else if (bref != null) 8 else 4,
                    taille = 14f,
                )
                if (deplie) LecteurResume(ep.guid, res.texte, Modifier.padding(top = 10.dp, end = 12.dp))
                if (deplie || deborde || bref != null) {
                    Text(
                        if (deplie) "Replier" else "Lire tout le résumé", fontSize = 12.5.sp, color = Couleurs.Accent,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }

    /** Contenu de la rubrique « En bref » du résumé, sans son titre ; null si le modèle ne l'a pas écrite. */
    private fun enBref(md: String): String? {
        val lignes = md.lines()
        val i = lignes.indexOfFirst { Regex("^#{1,6}\\s*en bref", RegexOption.IGNORE_CASE).containsMatchIn(it.trim()) }
        if (i < 0) return null
        val fin = (i + 1 until lignes.size).firstOrNull { lignes[it].trimStart().startsWith("#") } ?: lignes.size
        return lignes.subList(i + 1, fin).joinToString("\n").trim().ifEmpty { null }
    }

    /**
     * Markdown simple, celui que les consignes demandent au modèle : titres `##` en gras,
     * puces `-`, `**gras**`. Le reste passe tel quel ; un petit modèle n'écrit guère plus.
     */
    private fun markdown(md: String): AnnotatedString = buildAnnotatedString {
        val lignes = md.trim().lines()
        lignes.forEachIndexed { i, brute ->
            val l = brute.trimEnd()
            val titre = Regex("^#{1,6}\\s+").find(l)
            val puce = Regex("^\\s*[-*]\\s+").find(l)
            when {
                titre != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Couleurs.Texte)) {
                    gras(l.substring(titre.range.last + 1))
                }
                puce != null -> {
                    append("  •  ")
                    gras(l.substring(puce.range.last + 1))
                }
                else -> gras(l)
            }
            if (i < lignes.size - 1) append('\n')
        }
    }

    /** Segments impairs entre `**` : en gras. Un `**` orphelin laisse simplement la fin en gras. */
    private fun AnnotatedString.Builder.gras(s: String) {
        s.split("**").forEachIndexed { k, morceau ->
            if (k % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(morceau) } else append(morceau)
        }
    }

    @Composable
    @NonSkippableComposable
    private fun LignePub(el: ElPub) {
        val haptique = LocalHapticFeedback.current
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .combinedClickable(
                    onClick = {},
                    onLongClick = {
                        haptique.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuPour = el
                    },
                )
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Campaign, null, tint = Couleurs.Discret, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("Publicité · ${Store.court(el.pub.debutMs)} → ${Store.court(el.pub.finMs)}", fontSize = 12.sp, color = Couleurs.Discret)
        }
    }

    // ---------------------------------------------------------------- recherche

    private fun basculerRecherche() {
        rechercheOuverte = !rechercheOuverte
        if (!rechercheOuverte) {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(window.decorView.windowToken, 0)
            saisie = ""
            chercher("")
        }
    }

    private fun chercher(q: String, garderRang: Boolean = false) {
        recherche = q.trim()
        val els = elements
        resultats = if (recherche.length < 2) emptyList() else els.indices.filter { i ->
            val txt = when (val el = els[i]) {
                is ElPhrase -> el.p.texte + " " + (if (el.entete) nom(el.p.loc) else "")
                is ElNote -> el.n.texte + " " + (el.n.reponse ?: "")
                is ElPub -> ""
            }
            txt.contains(recherche, ignoreCase = true)
        }
        if (!garderRang) rangResultat = if (resultats.isEmpty()) -1 else 0
        rangResultat = rangResultat.coerceIn(-1, resultats.size - 1)
        if (!garderRang && rangResultat >= 0) aller(resultats[rangResultat])
    }

    private fun resultatSuivant(sens: Int) {
        if (resultats.isEmpty()) return
        rangResultat = (rangResultat + sens + resultats.size) % resultats.size
        aller(resultats[rangResultat])
    }

    private fun compteur() = when {
        recherche.length < 2 -> ""
        resultats.isEmpty() -> "0"
        else -> "${rangResultat + 1}/${resultats.size}"
    }

    private fun aller(pos: Int) {
        suiviSuspenduJusqua = SystemClock.elapsedRealtime() + 15_000
        amener(pos, 120)
    }

    /**
     * Amène un élément à `hautDp` du haut de la liste. Visible, on glisse d'exactement la bonne
     * distance ; hors écran, on le rejoint en animation puis on ajuste.
     */
    private fun amener(pos: Int, hautDp: Int) {
        val l = liste ?: return
        val p = portee ?: return
        // positions du fil → rangs de la liste, où la carte du résumé occupe le premier
        val index = pos + if (resume != null) 1 else 0
        val decalage = hautDp * resources.displayMetrics.density
        p.launch {
            val vu = l.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
            if (vu != null) {
                l.animateScrollBy(vu.offset - decalage, tween(450))
            } else {
                l.animateScrollToItem(index)
                l.animateScrollBy(-decalage, tween(250))
            }
        }
    }

    private fun surligner(s: String, q: String, actuel: Boolean): AnnotatedString = surligner(AnnotatedString(s), q, actuel)

    /** Variante pour un texte déjà mis en forme (réponse de l'IA en Markdown). */
    private fun surligner(a: AnnotatedString, q: String, actuel: Boolean): AnnotatedString {
        if (q.length < 2) return a
        val s = a.text
        // résultat en cours : fond plein et encre sombre, lisible sur l'ambre
        val style = if (actuel) SpanStyle(background = SURLIGNE_ACTUEL, color = Couleurs.Fond) else SpanStyle(background = SURLIGNE)
        return buildAnnotatedString {
            append(a)
            var i = s.indexOf(q, ignoreCase = true)
            while (i >= 0) {
                addStyle(style, i, i + q.length)
                i = s.indexOf(q, i + q.length, ignoreCase = true)
            }
        }
    }

    // ---------------------------------------------------------------- lecture

    private fun actif() = Player.episode?.guid == ep.guid

    private fun suivreLecture() {
        if (debutsPhrases.isEmpty()) return
        val pret = actif() && Player.estPret
        val pos = if (pret) Player.position() else Store.position(this, ep.guid)
        // dernière phrase commencée avant la position de lecture
        var bas = 0
        var haut = debutsPhrases.size - 1
        var trouve = -1
        while (bas <= haut) {
            val m = (bas + haut) / 2
            if (debutsPhrases[m] <= pos) {
                trouve = m
                bas = m + 1
            } else {
                haut = m - 1
            }
        }
        val nouveau = if (trouve >= 0) indexPhrases[trouve] else -1
        if (nouveau != courant) {
            courant = nouveau
            if (suivre && actif() && Player.enLecture && SystemClock.elapsedRealtime() > suiviSuspenduJusqua && courant >= 0) {
                amener(courant, 140)
            }
        }
    }

    private fun basculerLecture() {
        if (actif()) {
            Player.basculer()
        } else {
            val f = Store.fichierAudio(this, src, ep)
            if (f.length() > 0) Player.charger(this, ep, f, lecture = true)
        }
    }

    private fun lireDepuis(t: Int) {
        suiviSuspenduJusqua = 0L
        if (actif() && Player.estPret) {
            Player.aller(t)
            if (!Player.enLecture) Player.jouer()
        } else {
            val f = Store.fichierAudio(this, src, ep)
            if (f.length() == 0L) {
                Toast.makeText(this, "Épisode non téléchargé", Toast.LENGTH_SHORT).show()
                return
            }
            Store.sauverPosition(this, ep.guid, maxOf(1, t))
            Player.charger(this, ep, f, lecture = true)
        }
    }

    /** Horodatage du résumé : même geste que « Lire à partir d'ici », et le fil rejoint la phrase alors dite. */
    private fun lireAuMoment(ms: Int) {
        lireDepuis(ms)
        val k = debutsPhrases.indexOfLast { it <= ms }
        if (k >= 0) {
            courant = indexPhrases[k]
            amener(courant, 140)
        }
    }

    // ---------------------------------------------------------------- remarques

    /** Menu de l'appui long ; la feuille se range avant d'agir, pour ne pas empiler deux feuilles. */
    @Composable
    @NonSkippableComposable
    private fun Menu(el: Element) {
        val etat = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val local = rememberCoroutineScope()
        fun choisir(action: () -> Unit) {
            local.launch { etat.hide() }.invokeOnCompletion {
                menuPour = null
                action()
            }
        }
        ModalBottomSheet(
            onDismissRequest = { menuPour = null },
            sheetState = etat,
            containerColor = Couleurs.Surface2,
            contentColor = Couleurs.Texte,
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Text(
                    Store.court(el.t), fontFamily = Mono, style = MaterialTheme.typography.titleMedium, color = Couleurs.Accent,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                val apercu = when (el) {
                    is ElPhrase -> el.p.texte
                    is ElNote -> el.n.texte
                    is ElPub -> ""
                }
                if (apercu.isNotBlank()) {
                    Text(
                        apercu, style = MaterialTheme.typography.bodyMedium, color = Couleurs.Attenue, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 8.dp),
                    )
                }
                ActionMenu(Icons.Rounded.PlayArrow, "Lire à partir d'ici") { choisir { lireDepuis(el.t) } }
                if (apercu.isNotBlank()) ActionMenu(Icons.Rounded.ContentCopy, "Copier ce passage") { choisir { copier(apercu) } }
                if (el is ElPhrase) ActionMenu(Icons.Rounded.EditNote, "Remarquer ce passage") { choisir { remarquer(el.p) } }
                // pas pendant un calcul déjà demandé ; un état « attente » resté d'une ancienne session n'empêche pas de relancer
                if (el is ElNote && el.n.texte.isNotBlank() && ReglagesIA.prete(this@TexteActivity) &&
                    !IA.enAttente(TacheIA.ReponseNote(ep.guid, el.n.id))
                ) {
                    val libelle = if (el.n.reponse == null) "Demander une réponse à l'IA" else "Refaire la réponse"
                    ActionMenu(Icons.Rounded.AutoAwesome, libelle) { choisir { demanderReponse(el.n) } }
                }
                if (el is ElNote) ActionMenu(Icons.Rounded.Delete, "Supprimer la remarque", Couleurs.Rouge) { choisir { aSupprimer = el.n } }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun ActionMenu(icone: ImageVector, libelle: String, teinte: Color = Couleurs.Texte, surClic: () -> Unit) {
        ListItem(
            headlineContent = { Text(libelle, style = MaterialTheme.typography.bodyLarge) },
            leadingContent = { Icon(icone, null) },
            colors = ListItemDefaults.colors(
                containerColor = Color.Transparent, headlineColor = teinte,
                leadingIconColor = if (teinte == Couleurs.Texte) Couleurs.Accent else teinte,
            ),
            modifier = Modifier.clickable(onClick = surClic).padding(horizontal = 8.dp),
        )
    }

    private fun remarquer(p: Phrase) {
        reprendreApresEdition = actif() && Player.enLecture
        if (reprendreApresEdition) Player.pause()
        texteRemarque = TextFieldValue("")
        edition = p
    }

    /** Toute sortie de l'éditeur (enregistrer, annuler, glisser la feuille) relance la lecture interrompue. */
    private fun fermerEdition() {
        if (edition == null) return
        edition = null
        if (reprendreApresEdition) Player.jouer()
        reprendreApresEdition = false
    }

    @Composable
    @NonSkippableComposable
    private fun Editeur(p: Phrase, dictee: ActivityResultLauncher<Intent>) {
        val etat = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val local = rememberCoroutineScope()
        fun fermer(enregistrer: Boolean) {
            if (enregistrer) enregistrerRemarque(p)
            local.launch { etat.hide() }.invokeOnCompletion { fermerEdition() }
        }
        ModalBottomSheet(
            onDismissRequest = { fermerEdition() },
            sheetState = etat,
            containerColor = Couleurs.Surface2,
            contentColor = Couleurs.Texte,
        ) {
            Column(Modifier.fillMaxWidth().imePadding().padding(start = 22.dp, end = 22.dp, bottom = 20.dp)) {
                Text("$etiquette · ${Store.court(p.debutMs)}", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.padding(top = 12.dp).height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().clip(CircleShape).background(couleurs[p.loc]?.let { couleur(it) } ?: Couleurs.Accent))
                    Text(
                        "« ${p.texte.take(160)}${if (p.texte.length > 160) "…" else ""} »",
                        fontSize = 12.5.sp, lineHeight = 16.sp, color = Couleurs.Attenue,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
                OutlinedTextField(
                    value = texteRemarque,
                    onValueChange = { texteRemarque = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                    minLines = 3,
                    placeholder = { Text("Ta remarque…") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = MaterialTheme.shapes.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Couleurs.Accent, unfocusedBorderColor = Couleurs.Bord2,
                        focusedTextColor = Couleurs.Texte, unfocusedTextColor = Couleurs.Texte,
                        focusedPlaceholderColor = Couleurs.Discret, unfocusedPlaceholderColor = Couleurs.Discret,
                        cursorColor = Couleurs.Accent,
                        focusedContainerColor = Couleurs.Surface, unfocusedContainerColor = Couleurs.Surface,
                    ),
                )
                TextButton(onClick = { dicter(dictee) }, modifier = Modifier.padding(top = 6.dp)) {
                    Icon(Icons.Rounded.Mic, null, tint = Couleurs.Accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Dicter la remarque", color = Couleurs.Accent)
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { fermer(false) }) { Text("Annuler", color = Couleurs.Attenue) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { fermer(true) },
                        colors = ButtonDefaults.buttonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
                    ) { Text("Enregistrer") }
                }
            }
        }
    }

    private fun enregistrerRemarque(p: Phrase) {
        val t = texteRemarque.text.trim()
        if (t.isEmpty()) return
        val maintenant = System.currentTimeMillis()
        // par Remarques : c'est là que part la réponse automatique de l'IA
        Remarques.ajouter(this, ep.guid, Note(maintenant, p.debutMs, "texte", t, maintenant))
        charger()
    }

    private fun demanderReponse(n: Note) {
        IA.demander(this, TacheIA.ReponseNote(ep.guid, n.id))
        charger()
    }

    private fun dicter(lanceur: ActivityResultLauncher<Intent>) {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
        try {
            lanceur.launch(i)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Reconnaissance vocale indisponible", Toast.LENGTH_SHORT).show()
        }
    }

    @Composable
    @NonSkippableComposable
    private fun ConfirmerSuppression(n: Note) {
        AlertDialog(
            onDismissRequest = { aSupprimer = null },
            text = { Text("Supprimer cette remarque ?") },
            confirmButton = {
                TextButton(onClick = {
                    aSupprimer = null
                    supprimer(n)
                }) { Text("Supprimer", color = Couleurs.Rouge) }
            },
            dismissButton = { TextButton(onClick = { aSupprimer = null }) { Text("Annuler") } },
            containerColor = Couleurs.Surface2,
        )
    }

    private fun supprimer(n: Note) {
        if (noteJouee == n.id) arreterNote()
        n.audio?.let { NotesVocales.fichier(this, it).delete() }
        Store.sauverNotes(this, ep.guid, Store.notes(this, ep.guid).filter { it.id != n.id })
        charger()
    }

    private fun jouerNote(n: Note) {
        val deja = noteJouee == n.id
        arreterNote()
        if (deja) return
        val f = NotesVocales.fichier(this, n.audio ?: return)
        if (!f.exists()) return
        if (Player.enLecture) Player.pause()
        try {
            lecteurNote = MediaPlayer().apply {
                setDataSource(f.absolutePath)
                setOnCompletionListener { arreterNote() }
                prepare()
                start()
            }
            noteJouee = n.id
        } catch (e: Exception) {
            arreterNote()
        }
    }

    private fun arreterNote() {
        lecteurNote?.release()
        lecteurNote = null
        noteJouee = -1L
    }
}
