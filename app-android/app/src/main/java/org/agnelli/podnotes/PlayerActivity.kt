package org.agnelli.podnotes

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.agnelli.podnotes.ui.Abonnement
import org.agnelli.podnotes.ui.Carte
import org.agnelli.podnotes.ui.Couleurs
import org.agnelli.podnotes.ui.IconeYoutube
import org.agnelli.podnotes.ui.DialogueExport
import org.agnelli.podnotes.ui.LecteurResume
import org.agnelli.podnotes.ui.Mono
import org.agnelli.podnotes.ui.Pastille
import org.agnelli.podnotes.ui.Rafraichisseur
import org.agnelli.podnotes.ui.Repli
import org.agnelli.podnotes.ui.TexteDiscret
import org.agnelli.podnotes.ui.TexteMarkdown
import org.agnelli.podnotes.ui.Tuile
import org.agnelli.podnotes.ui.ecran
import org.agnelli.podnotes.ui.rememberRafraichisseur
import org.agnelli.podnotes.ui.rememberRepli
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Écran d'écoute : il sert à capter les remarques. Rien ici n'attend une
 * transcription ; la diarisation, quand elle existe, ne fait qu'enrichir l'affichage.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
class PlayerActivity : ComponentActivity() {
    companion object {
        const val GUID = "guid"
        /** Ouvrir l'écran et lancer aussitôt la lecture (bouton « Reprendre » de l'accueil). */
        const val LIRE = "lire"
        private val VITESSES = floatArrayOf(1f, 1.25f, 1.5f, 1.75f, 2f, 0.75f)
        private val RECULS = intArrayOf(0, 15_000, 30_000, 45_000)
    }

    /** Feuille du bas ouverte : saisie d'une note écrite, ou enregistrement d'une note vocale. */
    private sealed class Feuille {
        class Ecrite(val initial: String, val instant: Int) : Feuille()
        class Vocale(val enr: Enregistreur, val fichier: File, val nomFichier: String, val id: Long, val instant: Int) : Feuille() {
            /** Évite de clore deux fois (bouton puis fermeture de l'activité). */
            var close = false
        }
    }

    private sealed class Dialogue {
        class Nommer(val r: Resultat, val loc: Int) : Dialogue()
        class AutreNom(val loc: Int) : Dialogue()
        class Proposee(val r: Resultat, val loc: Int, val p: Proposition) : Dialogue()
        class Menu(val n: Note) : Dialogue()
        class Edition(val n: Note) : Dialogue()
        class Suppression(val n: Note) : Dialogue()
        object ChoixArticle : Dialogue()
        object Export : Dialogue()
        object SupprimerMp3 : Dialogue()
    }

    /**
     * Ce qu'affiche la tuile de calcul, selon l'état de la diarisation. `avant` : une ligne d'état du
     * serveur au-dessus du détail ; `bouton2` : l'autre choix (calculer ici plutôt que sur le serveur, Stop).
     */
    private class Affichage(
        val titre: String, val detail: String, val progres: Float?, val bouton: String? = null, val action: () -> Unit = {},
        val avant: String? = null, val bouton2: String? = null, val action2: () -> Unit = {},
    )

    /** Ce que le serveur sait de cet épisode, relu en fond à l'ouverture puis chaque minute. */
    private var serveur by mutableStateOf<Partage.Entree?>(null)
    private var serveurLu by mutableStateOf(false)
    private var serveurQuand = 0L

    private lateinit var src: Source
    private lateinit var ep: Episode
    private var notes = mutableListOf<Note>()

    // diarisation
    private var resultat: Resultat? = null
    private var noms: Map<Int, String> = emptyMap()
    private var etatVu: Diarisation.Etat? = null
    private var lancerApresInstallation = false
    private var transcrireApresInstallation = false
    private var texteCalculS: Float? = null

    // productions de l'IA, relues au retour sur l'écran et à chaque signal de l'IA (pas à chaque tic)
    private var resumeIA: Productions.Resume? = null
    private var articlesIA: List<Pair<TypeArticle, File>> = emptyList()
    /** Nombre d'échanges gardés : le fichier est relu ici, pas à chaque tic de l'écran. */
    private var echangesIA = 0

    // remarque en cours : l'instant est figé à l'appui du bouton, lecture en pause
    private var noteT = -1
    private var reprendre = false

    // réécoute d'une note vocale
    private var lecteurNote: MediaPlayer? = null
    private var noteJouee = -1L

    // états Compose tenus par l'activité : rappels de téléchargement et lanceurs les modifient
    private var affiche by mutableStateOf(false)
    private var lecteurVisible by mutableStateOf(false)
    private var dlTexte by mutableStateOf("Préparation du téléchargement…")
    private var feuille by mutableStateOf<Feuille?>(null)
    private var dialogue by mutableStateOf<Dialogue?>(null)

    private lateinit var rafr: Rafraichisseur
    private var lanceurDictee: ManagedActivityResultLauncher<Intent, ActivityResult>? = null
    private var lanceurMicro: ManagedActivityResultLauncher<String, Boolean>? = null

    /** Les objets métier ne sont pas des états Compose : on signale, l'écran relit. */
    private fun signaler() {
        if (::rafr.isInitialized) rafr.signaler()
    }

    /** Lire le compteur abonne le composable appelant au rafraîchissement. */
    private fun suivre() {
        if (::rafr.isInitialized) rafr.version
    }

    private val ecouteur: () -> Unit = { signaler() }

    private val surRemarques: (String) -> Unit = { guid ->
        if (!isDestroyed && ::ep.isInitialized && ep.guid == guid) {
            notes = Store.notes(this, guid)
            signaler()
        }
    }

    private val surMainsLibres: () -> Unit = { signaler() }

    /** Une tâche d'IA a avancé ou fini : un résumé ou un article a pu apparaître. */
    private val surIA: () -> Unit = {
        if (!isDestroyed && ::ep.isInitialized) rechargerIA()
        signaler()
    }

    private fun rechargerIA() {
        resumeIA = Productions.resume(this, ep.guid)
        articlesIA = TypeArticle.entries.mapNotNull { t -> Productions.article(this, ep.guid, t)?.let { t to it } }
        echangesIA = Productions.conversation(this, ep.guid).size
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
        noteT = b?.getInt("noteT", -1) ?: -1
        reprendre = b?.getBoolean("reprendre") ?: false
        resultat = Diarisation.charger(this, ep.guid)
        noms = Noms.lire(this, ep.guid)
        notes = Store.notes(this, ep.guid)
        reprendreTranscriptionsInterrompues()
        preparer()
        ecran { Ecoute() }
        verifierServeur()
        retrouverNoms()
    }

    /**
     * À l'ouverture (1.6) : la mémoire des voix nomme ce qu'elle reconnaît, puis les noms trouvés après coup par
     * le serveur sont repris ; pour les voix restées anonymes, l'IA propose des noms d'après l'animateur.
     */
    private fun retrouverNoms() {
        val r = resultat ?: return
        Thread {
            val n = runCatching { Retrouver.completerIci(this, ep, r) }.getOrDefault(0) +
                runCatching { Retrouver.completerDepuisServeur(this, ep, r) }.getOrDefault(0)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (n > 0) {
                    apresNommage()
                    Toast.makeText(this, if (n > 1) "$n voix retrouvées" else "1 voix retrouvée", Toast.LENGTH_SHORT).show()
                }
                proposerParIA(automatique = true)
            }
        }.start()
    }

    /** « Qui parle ? » : d'elle-même une seule fois par ensemble de voix anonymes, ou à la demande. */
    private fun proposerParIA(automatique: Boolean) {
        val r = resultat ?: return
        if (!ReglagesIA.prete(this) || !transcrit()) return
        val anonymes = QuiParle.anonymes(this, ep.guid, r)
        if (anonymes.isEmpty()) return
        if (automatique && Propositions.dejaTente(this, ep.guid, anonymes)) return
        // édition publique : d'elle-même seulement sur le téléphone ; un fournisseur en ligne attend le bouton
        if (automatique && Edition.publique && ReglagesIA.fournisseur(this) != Fournisseur.LOCAL) return
        val t = TacheIA.Locuteurs(ep.guid)
        if (IA.enAttente(t)) return
        IA.demander(this, t)
        signaler()
    }

    /**
     * Le serveur a-t-il déjà cet épisode ? S'il porte une transcription et que le téléphone n'en a pas,
     * elle est récupérée tout de suite (le MP3 du NAS passe alors en priorité) : plus besoin de calculer.
     */
    private fun verifierServeur() {
        if (!Partage.actif(this) || !::ep.isInitialized) return
        serveurQuand = SystemClock.elapsedRealtime()
        Thread {
            val x = runCatching { Partage.entreeFraiche(this, ep.guid) }.getOrNull()
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                serveur = x
                serveurLu = true
                if (x?.resultat == true && resultat == null && !Diarisation.enCours()) {
                    Demandes.oublier(this, ep.guid)
                    DiarisationService.lancer(this, ep.guid)
                }
                signaler()
            }
        }.start()
    }

    /** « Transcrire sur le serveur » : le serveur télécharge l'épisode et le calcule avant tout le reste. */
    private fun demanderAuServeur() {
        Thread {
            val r = runCatching { Partage.demanderCalcul(this, src, ep) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                r.onSuccess {
                    Demandes.noter(this, ep.guid)
                    Toast.makeText(this, "Demandé au serveur : la transcription arrivera ici toute seule", Toast.LENGTH_LONG).show()
                }
                r.onFailure { Toast.makeText(this, "Serveur injoignable : ${it.message}", Toast.LENGTH_LONG).show() }
                verifierServeur()
            }
        }.start()
    }

    private fun heure(t: Long) = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(t)).let { h ->
        val jour = SimpleDateFormat("yyyyMMdd", Locale.FRANCE)
        if (jour.format(Date(t)) == jour.format(Date())) "à $h" else "le " + SimpleDateFormat("d MMM 'à' HH:mm", Locale.FRANCE).format(Date(t))
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        if (::ep.isInitialized && i.getStringExtra(GUID) != ep.guid) {
            setIntent(i)
            recreate()
        }
    }

    override fun onSaveInstanceState(o: Bundle) {
        super.onSaveInstanceState(o)
        o.putInt("noteT", noteT)
        o.putBoolean("reprendre", reprendre)
    }

    override fun onStart() {
        super.onStart()
        if (!::ep.isInitialized) return
        noms = Noms.lire(this, ep.guid)
        // des remarques ont pu être ajoutées depuis la vue texte
        notes = Store.notes(this, ep.guid)
        texteCalculS = Transcriptions.charger(this, ep.guid)?.calculS
        rechargerIA()
        affiche = true
        signaler()
    }

    override fun onStop() {
        super.onStop()
        if (!::ep.isInitialized) return
        affiche = false
        Player.memoriser()
        arreterNote()
    }

    override fun onDestroy() {
        super.onDestroy()
        // un enregistrement ouvert ne doit pas garder le micro après l'écran
        (feuille as? Feuille.Vocale)?.let {
            if (!it.close) {
                it.close = true
                it.enr.arreter()
                it.fichier.delete()
            }
        }
    }

    // ---------------------------------------------------------------- écran

    @Composable
    @NonSkippableComposable
    private fun Ecoute() {
        // tic de 400 ms et écouteurs seulement quand l'écran est visible, comme onStart/onStop
        rafr = rememberRafraichisseur(if (affiche) 400 else 0)
        val v = rafr.version
        if (affiche) {
            Abonnement<() -> Unit>({ Player.ecouter(it) }, { Player.oublier(it) }, ecouteur)
            Abonnement<(String) -> Unit>({ Remarques.ecouter(it) }, { Remarques.oublier(it) }, surRemarques)
            Abonnement<() -> Unit>({ MainsLibres.ecouter(it) }, { MainsLibres.oublier(it) }, surMainsLibres)
            Abonnement<() -> Unit>({ IA.ecouter(it) }, { IA.oublier(it) }, surIA)
            Abonnement<() -> Unit>({ LectureVocale.ecouter(it) }, { LectureVocale.oublier(it) }, ecouteur)
        }
        // les effets de bord (rechargement, lancements différés) hors de la composition
        LaunchedEffect(v) { tic() }

        lanceurDictee = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val txt = if (res.resultCode == RESULT_OK) res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() else null
            // dictée annulée : on ouvre quand même la saisie, au clavier
            ouvrirSaisie(txt ?: "")
        }
        lanceurMicro = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) {
                feuilleEnregistrement()
            } else {
                Toast.makeText(this, "Sans accès au micro, pas de note vocale. La note écrite reste possible.", Toast.LENGTH_LONG).show()
                finNote()
            }
        }

        val repliCalcul = rememberRepli("player:calcul", false)
        val repliLoc = rememberRepli("player:locuteurs", true)
        val repliNotes = rememberRepli("player:notes", true)
        val repliIA = rememberRepli("player:ia", true)

        Column(Modifier.fillMaxSize()) {
            Entete()
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
            ) {
                Presentation()
                Spacer(Modifier.height(18.dp))
                AnimatedVisibility(!lecteurVisible, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    ZoneTelechargement()
                }
                AnimatedVisibility(lecteurVisible, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Lecteur()
                }
                Spacer(Modifier.height(22.dp))
                // « notes seules » (édition publique) : pas de calcul proposé, sauf résultat déjà là (dossier partagé)
                if (Fonctions.transcription(this@PlayerActivity) || resultat != null) {
                    TuileCalcul(repliCalcul)
                    TuileLocuteurs(repliLoc)
                }
                TuileIA(repliIA)
                SectionRemarques(repliNotes)
            }
        }

        when (val f = feuille) {
            is Feuille.Ecrite -> key(f) { FeuilleEcrite(f) }
            is Feuille.Vocale -> key(f) { FeuilleVocale(f) }
            null -> {}
        }
        when (val d = dialogue) {
            is Dialogue.Nommer -> DialogueNommer(d.r, d.loc)
            is Dialogue.AutreNom -> key(d) { DialogueAutreNom(d.loc) }
            is Dialogue.Proposee -> DialogueProposee(d.r, d.loc, d.p)
            is Dialogue.Menu -> DialogueMenu(d.n)
            is Dialogue.Edition -> key(d) { DialogueEdition(d.n) }
            is Dialogue.Suppression -> DialogueSuppression(d.n)
            Dialogue.ChoixArticle -> DialogueArticle()
            Dialogue.Export -> DialogueExport(ep) { dialogue = null }
            Dialogue.SupprimerMp3 -> DialogueSupprimerMp3()
            null -> {}
        }
    }

    @Composable
    @NonSkippableComposable
    private fun Entete() {
        val lib = remember {
            val jour = SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(Date(ep.date)).replaceFirstChar { it.uppercase() }
            val repere = if (src.parties && ep.partie > 0) "Partie ${ep.partie}" else src.nom
            "$jour · $repere"
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 14.dp, top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { finish() }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour", tint = Couleurs.Attenue)
            }
            Text(
                lib, fontSize = 12.5.sp, color = Couleurs.Attenue, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (Store.estTelecharge(this@PlayerActivity, src, ep) && !Diarisation.enCoursPour(ep.guid)) {
                IconButton(onClick = { dialogue = Dialogue.SupprimerMp3 }) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Supprimer le MP3", tint = Couleurs.Attenue, modifier = Modifier.size(20.dp))
                }
            }
            OutlinedButton(
                onClick = { dialogue = Dialogue.Export },
                modifier = Modifier.height(40.dp),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Couleurs.Bord2),
                contentPadding = PaddingValues(start = 12.dp, end = 14.dp),
            ) {
                Icon(Icons.Rounded.IosShare, null, tint = Couleurs.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Exporter", fontSize = 13.sp, color = Couleurs.Texte, fontWeight = FontWeight.Normal)
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun Presentation() = androidx.compose.foundation.text.selection.SelectionContainer {
        Column { PresentationTextes() }
    }

    /** Titre, invités et présentation : sélectionnables pour les copier (appui long). */
    @Composable
    @NonSkippableComposable
    private fun PresentationTextes() {
        Text(ep.titre, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, color = Couleurs.Texte)
        val qui = remember {
            buildString {
                if (!ep.animateur.isNullOrBlank()) append(ep.animateur).append(" reçoit ")
                append(ep.invites.joinToString(", ") { it.nom })
            }
        }
        if (qui.isNotBlank()) {
            Text(qui, fontSize = 12.5.sp, color = Couleurs.Discret, modifier = Modifier.padding(top = 8.dp))
        }
        if (ep.resume.isNotBlank()) {
            // résumé du flux, replié sur trois lignes ; un toucher le déplie
            var deplie by remember { mutableStateOf(false) }
            Text(
                ep.resume, fontSize = 12.5.sp, lineHeight = 16.sp, color = Couleurs.Attenue,
                maxLines = if (deplie) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp).animateContentSize().clickable { deplie = !deplie },
            )
        }
    }

    // --- téléchargement à la volée

    @Composable
    @NonSkippableComposable
    private fun ZoneTelechargement() {
        suivre()
        val dl = Downloads.etat(ep.guid)
        val enCours = dl != null && dl.erreur == null
        val texte = if (enCours && dl != null) {
            val mo = dl.recu / 1_048_576
            val total = if (dl.total > 0) " / ${dl.total / 1_048_576} Mo" else " Mo"
            "Téléchargement de l'épisode · ${(dl.progression * 100).toInt()} %  ($mo$total)"
        } else dlTexte
        val progres by animateFloatAsState(if (enCours && dl != null) dl.progression else 0f, label = "dl")
        Carte(
            surClic = {
                val f = Store.fichierAudio(this, src, ep)
                if (!Downloads.enCours(ep.guid) && f.length() == 0L) preparer()
            },
            modifier = Modifier.padding(bottom = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Download, null, tint = Couleurs.Accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(texte, fontSize = 13.sp, color = Couleurs.Attenue, lineHeight = 18.sp)
            }
            LinearProgressIndicator(
                progress = { progres },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(6.dp).clip(CircleShape),
                color = Couleurs.Accent, trackColor = Couleurs.Bord2,
            )
        }
    }

    // --- lecteur

    @Composable
    @NonSkippableComposable
    private fun Lecteur() {
        suivre()
        var glisse by remember { mutableIntStateOf(-1) }
        val pret = actif() && Player.estPret
        val duree = if (pret) Player.duree() else ep.dureeSec * 1000
        val pos = if (pret) Player.position() else Store.position(this, ep.guid)
        Column {
            FriseLecture(
                duree = duree, position = pos, marques = notes.map { it.tMs }, r = resultat, glisse = glisse,
                surGlisse = { glisse = it },
                surChoix = { t ->
                    glisse = -1
                    allerA(t)
                },
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                Text(
                    Store.court(if (glisse >= 0) glisse else pos), fontFamily = Mono, fontSize = 12.sp,
                    color = if (glisse >= 0) Couleurs.Accent else Couleurs.Clair, modifier = Modifier.weight(1f),
                )
                Text("−" + Store.court(maxOf(0, duree - pos)), fontFamily = Mono, fontSize = 12.sp, color = Couleurs.Discret)
            }
            Transport()
            BoutonsNotes()
            BoutonTexte()
        }
    }

    /**
     * Frise de lecture : progression, pouce déplaçable qui grossit sous le doigt, une marque
     * ambrée à chaque remarque et, si la diarisation existe, la bande des locuteurs.
     */
    @Composable
    @NonSkippableComposable
    private fun FriseLecture(
        duree: Int,
        position: Int,
        marques: List<Int>,
        r: Resultat?,
        glisse: Int,
        surGlisse: (Int) -> Unit,
        surChoix: (Int) -> Unit,
    ) {
        val bande = r?.segments ?: emptyList()
        val pubs = r?.pubs ?: emptyList()
        val teintes = remember(r) { r?.couleurs()?.mapValues { Color(it.value) } ?: emptyMap() }
        val hauteur by animateDpAsState(if (bande.isNotEmpty()) 64.dp else 40.dp, label = "hauteurFrise")
        val enGlisse = glisse >= 0
        val rayon by animateDpAsState(if (enGlisse) 11.dp else 8.dp, spring(stiffness = 800f), label = "pouce")
        val epaisseur by animateDpAsState(if (enGlisse) 8.dp else 6.dp, label = "piste")
        val halo by animateFloatAsState(if (enGlisse) 1f else 0f, label = "halo")
        val dureeA by rememberUpdatedState(duree)
        val glisseA by rememberUpdatedState(surGlisse)
        val choixA by rememberUpdatedState(surChoix)

        Canvas(
            Modifier.fillMaxWidth().height(hauteur).pointerInput(Unit) {
                awaitEachGesture {
                    val bas = awaitFirstDown()
                    val d = dureeA
                    if (d <= 0) return@awaitEachGesture
                    val marge = 9.dp.toPx()
                    val larg = (size.width - 2 * marge).coerceAtLeast(1f)
                    fun temps(x: Float) = (((x - marge) / larg).coerceIn(0f, 1f) * d).toInt()
                    // tout consommer : le défilement de la page ne vole pas le geste
                    bas.consume()
                    glisseA(temps(bas.position.x))
                    var choisi = false
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == bas.id } ?: break
                            val t = temps(ch.position.x)
                            ch.consume()
                            if (!ch.pressed) {
                                choisi = true
                                choixA(t)
                                break
                            }
                            glisseA(t)
                        }
                    } finally {
                        if (!choisi) glisseA(-1)
                    }
                }
            },
        ) {
            val marge = 9.dp.toPx()
            val larg = size.width - 2 * marge
            if (larg <= 0f) return@Canvas
            val y = size.height - 12.dp.toPx()

            if (duree > 0 && bande.isNotEmpty()) {
                val haut = 14.dp.toPx()
                val basB = 34.dp.toPx()
                val contour = Path().apply { addRoundRect(RoundRect(marge, haut, marge + larg, basB, CornerRadius(4.dp.toPx()))) }
                clipPath(contour) {
                    drawRect(Couleurs.Surface2, Offset(marge, haut), Size(larg, basB - haut))
                    for (s in bande) {
                        val teinte = teintes[s.loc] ?: continue   // voix éphémères : pas de couleur
                        val x0 = marge + larg * (s.debutMs.toFloat() / duree).coerceIn(0f, 1f)
                        val x1 = marge + larg * (s.finMs.toFloat() / duree).coerceIn(0f, 1f)
                        drawRect(teinte, Offset(x0, haut), Size(maxOf(x1 - x0, 1f), basB - haut))
                    }
                    for (p in pubs) {
                        val x0 = marge + larg * (p.debutMs.toFloat() / duree).coerceIn(0f, 1f)
                        val x1 = marge + larg * (p.finMs.toFloat() / duree).coerceIn(0f, 1f)
                        drawRect(Couleurs.Pub, Offset(x0, haut), Size(maxOf(x1 - x0, 1f), basB - haut))
                    }
                }
            }

            val e = epaisseur.toPx() / 2
            drawRoundRect(Couleurs.Bord2, Offset(marge, y - e), Size(larg, 2 * e), CornerRadius(e))
            val affichee = if (enGlisse) glisse else position
            val frac = if (duree > 0) (affichee.toFloat() / duree).coerceIn(0f, 1f) else 0f
            if (frac > 0f) drawRoundRect(Couleurs.Texte, Offset(marge, y - e), Size(maxOf(larg * frac, 2 * e), 2 * e), CornerRadius(e))
            if (duree > 0) {
                val un = 1.dp.toPx()
                val hautMarque = if (bande.isNotEmpty()) 2.dp.toPx() else y - 17.dp.toPx()
                val basMarque = if (bande.isNotEmpty()) 11.dp.toPx() else y - 8.dp.toPx()
                for (t in marques) {
                    val x = marge + larg * (t.toFloat() / duree).coerceIn(0f, 1f)
                    drawRoundRect(Couleurs.Accent, Offset(x - un, hautMarque), Size(2 * un, basMarque - hautMarque), CornerRadius(un))
                }
            }
            val centre = Offset(marge + larg * frac, y)
            if (halo > 0f) drawCircle(Couleurs.Accent.copy(alpha = 0.25f * halo), rayon.toPx() * 1.8f, centre)
            drawCircle(Couleurs.Texte, rayon.toPx(), centre)
        }
    }

    /** Vitesse, −30 −15, lecture, +15 +30. */
    @Composable
    @NonSkippableComposable
    private fun Transport() {
        suivre()
        val joue = actif() && Player.enLecture
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Rond(libVitesse(Player.vitesse), Couleurs.Attenue, sansBord = true) { vitesseSuivante() }
            Spacer(Modifier.width(4.dp))
            Rond("−30") { if (actif()) Player.sauter(-30_000) }
            Spacer(Modifier.width(6.dp))
            Rond("−15") { if (actif()) Player.sauter(-15_000) }
            Spacer(Modifier.width(10.dp))
            FilledIconButton(
                onClick = { lecture() },
                modifier = Modifier.size(64.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
            ) {
                Crossfade(joue, label = "lecture") { j ->
                    Icon(
                        if (j) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (j) "Pause" else "Lecture", modifier = Modifier.size(36.dp),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Rond("+15") { if (actif()) Player.sauter(15_000) }
            Spacer(Modifier.width(6.dp))
            Rond("+30") { if (actif()) Player.sauter(30_000) }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun Rond(lib: String, encre: Color = Couleurs.Clair, sansBord: Boolean = false, action: () -> Unit) {
        Box(
            Modifier.size(46.dp).clip(CircleShape)
                .border(1.dp, if (sansBord) Color.Transparent else Couleurs.Bord2, CircleShape)
                .clickable {
                    action()
                    signaler()
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(lib, fontFamily = Mono, fontSize = if (sansBord) 12.5.sp else 12.sp, color = encre, maxLines = 1)
        }
    }

    /** Remarques : un rond micro et un petit rectangle crayon, sur leur propre ligne. */
    @Composable
    @NonSkippableComposable
    private fun BoutonsNotes() {
        suivre()
        val ecoute = MainsLibres.actif && MainsLibres.guid == ep.guid
        val fondMicro by animateColorAsState(if (ecoute) Couleurs.Rouge else Couleurs.Accent, label = "micro")
        // rond rouge et pulsant pendant une remarque dictée aux écouteurs sur cet épisode
        var alpha = 1f
        var echelle = 1f
        if (ecoute) {
            val pulse = rememberInfiniteTransition(label = "pulsation")
            val a by pulse.animateFloat(1f, 0.55f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "alpha")
            val s by pulse.animateFloat(1f, 1.07f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "echelle")
            alpha = a
            echelle = s
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(64.dp)
                    .graphicsLayer {
                        this.alpha = alpha
                        scaleX = echelle
                        scaleY = echelle
                    }
                    .clip(CircleShape).background(fondMicro)
                    .combinedClickable(
                        onClick = {
                            if (MainsLibres.actif && MainsLibres.guid == ep.guid) MainsLibres.terminer(garder = true) else noteVocale()
                        },
                        onLongClick = { Toast.makeText(this@PlayerActivity, "Note vocale", Toast.LENGTH_SHORT).show() },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = "Note vocale", tint = Couleurs.Fond, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.width(28.dp))
            Box(
                Modifier.size(64.dp, 46.dp).clip(RoundedCornerShape(12.dp)).background(Couleurs.Surface)
                    .border(1.dp, Couleurs.Bord2, RoundedCornerShape(12.dp))
                    .combinedClickable(
                        onClick = { noteEcrite() },
                        onLongClick = { Toast.makeText(this@PlayerActivity, "Note écrite", Toast.LENGTH_SHORT).show() },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = "Note écrite", tint = Couleurs.Clair, modifier = Modifier.size(24.dp))
            }
        }
    }

    /**
     * Bouton sous le lecteur : « Voir le texte » dès qu'il existe ;
     * « Transcrire le texte » pour une partie diarisée avant la 0.4.
     */
    @Composable
    @NonSkippableComposable
    private fun BoutonTexte() {
        suivre()
        val asr = Modeles.asrParId(Reglages.asr(this))
        val enCalcul = Diarisation.enCoursPour(ep.guid)
        val choix: Pair<String, () -> Unit>? = when {
            texteCalculS != null && !enCalcul -> "Voir le texte" to {
                startActivity(Intent(this, TexteActivity::class.java).putExtra(TexteActivity.GUID, ep.guid))
            }
            resultat != null && !enCalcul && !Diarisation.enCours() ->
                (if (Modeles.asrInstalle(this, asr)) "Transcrire le texte" else "Installer ${asr.nom} et transcrire") to {
                    if (Modeles.asrInstalle(this, asr)) {
                        DiarisationService.transcrire(this, ep.guid)
                    } else {
                        Reseau.confirmerTelechargement(this, asr.nom, asr.octets) {
                            transcrireApresInstallation = true
                            installerAsr(asr)
                            signaler()
                        }
                    }
                    signaler()
                }
            else -> null
        }
        // garde le dernier libellé pendant l'animation de disparition
        val dernier = remember { arrayOfNulls<Pair<String, () -> Unit>>(1) }
        if (choix != null) dernier[0] = choix
        AnimatedVisibility(choix != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            val c = choix ?: dernier[0] ?: return@AnimatedVisibility
            OutlinedButton(
                onClick = { choix?.second?.invoke() },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(52.dp),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, Couleurs.Accent),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Couleurs.Surface, contentColor = Couleurs.Accent),
            ) {
                Icon(Icons.Rounded.Subtitles, null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(c.first, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    // ---------------------------------------------------------------- lecture

    /** Le lecteur joue-t-il cette partie ? Ouvrir une partie ne coupe jamais celle qui joue. */
    private fun actif() = Player.episode?.guid == ep.guid

    private fun preparer() {
        val f = Store.fichierAudio(this, src, ep)
        if (f.length() > 0) {
            lecteurVisible = true
            val lire = intent.getBooleanExtra(LIRE, false)
            intent.removeExtra(LIRE)
            if (lire) Player.charger(this, ep, f, lecture = true)
            else if (actif() || !Player.enLecture) Player.charger(this, ep, f, lecture = false)
            signaler()
            return
        }
        lecteurVisible = false
        // le MP3 du dossier partagé est celui sur lequel les autres machines ont calculé : on le préfère
        // Le MP3 du dossier partagé est celui sur lequel les autres machines ont calculé : on le préfère.
        // L'index du serveur se lit hors du fil de l'écran — Android y interdit le réseau, et jusqu'à la 1.3.1
        // l'appli retombait alors en silence sur le flux RSS (partie 2 des Experts du 21/09).
        Thread {
            val depuisNas = if (Partage.actif(this)) Partage.urlAudio(this, ep.guid) else null
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                // un fichier du dossier partagé (MP3 calculé, ou son de la mémoire) se télécharge avec la clé d'accès
                val adresse = depuisNas ?: ep.url
                val duNas = depuisNas != null || (Partage.actif(this) && adresse.startsWith(Partage.adresse(this) + "/"))
                Downloads.lancer(adresse, f, ep.guid, if (duNas) Partage.entetes(this) else emptyMap()) { ok ->
                    if (isFinishing || isDestroyed) return@lancer
                    if (ok) {
                        lecteurVisible = true
                        Player.charger(this, ep, f, lecture = true)
                    } else {
                        dlTexte = "Échec du téléchargement : ${Downloads.etat(ep.guid)?.erreur}\nTouchez pour réessayer."
                    }
                    signaler()
                }
            }
        }.start()
    }

    private fun lecture() {
        if (actif()) {
            Player.basculer()
        } else {
            val f = Store.fichierAudio(this, src, ep)
            if (f.length() > 0) Player.charger(this, ep, f, lecture = true)
        }
        signaler()
    }

    private fun allerA(t: Int) {
        if (actif()) Player.aller(t) else Store.sauverPosition(this, ep.guid, t)
        signaler()
    }

    /**
     * Horodatage touché dans le résumé : on veut entendre le passage cité, donc on y va et on lance
     * la lecture, en chargeant cette partie si le lecteur en jouait une autre. La lecture vocale
     * du résumé se met en pause pour ne pas parler par-dessus l'émission.
     */
    private fun ecouterA(t: Int) {
        if (LectureVocale.enLecture) LectureVocale.pause()
        if (actif() && Player.estPret) {
            Player.aller(t)
            if (!Player.enLecture) Player.jouer()
        } else {
            val f = Store.fichierAudio(this, src, ep)
            if (f.length() == 0L) {
                Toast.makeText(this, "L'épisode n'est pas encore téléchargé", Toast.LENGTH_SHORT).show()
                return
            }
            // la position mémorisée sert de point de départ au chargement
            Store.sauverPosition(this, ep.guid, t)
            Player.charger(this, ep, f, lecture = true)
        }
        signaler()
    }

    private fun vitesseSuivante() {
        val i = VITESSES.indexOfFirst { it == Player.vitesse }
        Player.changerVitesse(VITESSES[(i + 1) % VITESSES.size])
        signaler()
    }

    private fun libVitesse(v: Float): String =
        (if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString().replace('.', ',')) + "×"

    /** À chaque rafraîchissement : ce qui modifie des données, jamais pendant la composition. */
    private fun tic() {
        if (!::ep.isInitialized || isDestroyed) return
        val etat = Diarisation.courant

        // un calcul vient de se terminer pour cette partie : on recharge, la bande apparaît
        if (etat != null && etat !== etatVu && etat.guid == ep.guid && etat.fini) {
            etatVu = etat
            resultat = Diarisation.charger(this, ep.guid)
            noms = Noms.lire(this, ep.guid)
            texteCalculS = Transcriptions.charger(this, ep.guid)?.calculS
            signaler()
        }

        val (seg, emb) = Reglages.modeles(this)
        val manquants = listOf(seg, emb).filter { !Modeles.installe(this, it) }.distinctBy { it.id }
        val asr = Modeles.asrParId(Reglages.asr(this))
        val asrManquant = Reglages.transcrire(this) && !Modeles.asrInstalle(this, asr)
        if (lancerApresInstallation && manquants.isEmpty() && !asrManquant) {
            lancerApresInstallation = false
            if (!Diarisation.enCours()) DiarisationService.lancer(this, ep.guid)
        }
        if (transcrireApresInstallation && Modeles.asrInstalle(this, asr)) {
            transcrireApresInstallation = false
            if (!Diarisation.enCours()) DiarisationService.transcrire(this, ep.guid)
        }

        if (!lecteurVisible && Store.estTelecharge(this, src, ep)) preparer()

        // sans résultat ici : le serveur est relu chaque minute (calcul demandé ou en cours là-bas)
        if (Partage.actif(this) && resultat == null && !Diarisation.enCoursPour(ep.guid) &&
            SystemClock.elapsedRealtime() - serveurQuand > 60_000
        ) verifierServeur()
    }

    // ---------------------------------------------------------------- diarisation

    /** Tuile repliable dont le chevron n'existe que quand il y a quelque chose à replier. */
    @Composable
    @NonSkippableComposable
    private fun TuileSouple(
        titre: String,
        deplie: Boolean,
        repliable: Boolean,
        surBascule: () -> Unit,
        resume: String?,
        icone: ImageVector,
        actionEntete: @Composable () -> Unit,
        contenu: @Composable ColumnScope.() -> Unit,
    ) {
        val angle by animateFloatAsState(if (deplie) 180f else 0f, label = "chevron")
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = Couleurs.Surface,
            border = BorderStroke(1.dp, Couleurs.Bord),
        ) {
            Column(Modifier.animateContentSize(spring(stiffness = 500f))) {
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = repliable, onClick = surBascule)
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icone, null, tint = Couleurs.Accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(titre, style = MaterialTheme.typography.titleSmall)
                        if (!deplie && resume != null) {
                            Text(resume, style = MaterialTheme.typography.bodySmall, color = Couleurs.Attenue, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                    actionEntete()
                    if (repliable) {
                        Icon(
                            Icons.Rounded.ExpandMore, contentDescription = if (deplie) "Replier" else "Déplier",
                            tint = Couleurs.Accent, modifier = Modifier.size(26.dp).rotate(angle),
                        )
                    }
                }
                if (deplie) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), content = contenu)
                }
            }
        }
    }

    /** Tuile 1 : la diarisation, un état de fond, jamais un préalable à l'écoute. */
    @Composable
    @NonSkippableComposable
    private fun TuileCalcul(repli: Repli) {
        suivre()
        val etat = Diarisation.courant
        val (seg, emb) = Reglages.modeles(this)
        val manquants = listOf(seg, emb).filter { !Modeles.installe(this, it) }.distinctBy { it.id }
        val asr = Modeles.asrParId(Reglages.asr(this))
        val asrManquant = Reglages.transcrire(this) && !Modeles.asrInstalle(this, asr)
        val telechargeant = manquants.filter { Modeles.enTelechargement(it) }
        val asrTelechargeant = asrManquant && Modeles.asrEnTelechargement(asr)
        val profil = "${Reglages.nomProfil(this)} · ${seg.nom} + ${emb.nom}"
        val r = resultat
        val diarDeplie = repli.deplie
        var resume: String? = null

        val a = when {
            Diarisation.enCoursPour(ep.guid) && etat != null -> {
                val ecoule = (SystemClock.elapsedRealtime() - etat.debut).toInt()
                val reste = Diarisation.texteReste(this, etat)?.let { " · $it" } ?: ""
                val arret = if (etat.arret) "\nArrêt demandé : " + (if (etat.etape == "Transcription") "entre deux morceaux." else "à la fin de cette étape.") else ""
                Affichage(
                    if (etat.texteSeul) "Transcription en cours" else "Diarisation en cours",
                    "${etat.etape} · ${(etat.progres * 100).toInt()} %$reste\n${Store.court(ecoule)} écoulées · ${etat.profil}$arret",
                    etat.progres,
                    avant = if (Partage.actif(this) && serveurLu && serveur?.resultat != true) "La transcription n'est pas sur le serveur : calcul sur ce téléphone." else null,
                    bouton2 = if (etat.arret) null else "Arrêter", action2 = {
                        Diarisation.arreter()
                        signaler()
                    },
                )
            }
            // un calcul tourne pour un autre épisode : on dit lequel, où il en est et quand il devrait finir
            Diarisation.enCours() && r == null -> Affichage(
                "Diarisation",
                (Diarisation.resumeAilleurs(this) ?: "Un autre calcul est en cours.") + "\nTu pourras lancer celle-ci à la fin.",
                etat?.let { Diarisation.avancement(this, it) },
            )
            etat != null && etat.guid == ep.guid && etat.erreur != null && r == null -> Affichage(
                "Diarisation interrompue", "${etat.erreur}\n$profil", null, "Réessayer",
            ) { lancerDiarisation() }
            telechargeant.isNotEmpty() || asrTelechargeant -> {
                val lesNoms = telechargeant.map { it.nom } + (if (asrTelechargeant) listOf(asr.nom) else emptyList())
                val parts = telechargeant.map { Modeles.progression(it) } + (if (asrTelechargeant) listOf(Modeles.asrProgression(this, asr)) else emptyList())
                val pct = parts.average().toFloat()
                Affichage(
                    "Installation des modèles",
                    "${lesNoms.joinToString(" et ")} · ${(pct * 100).toInt()} %\nLe calcul démarrera tout seul.",
                    pct,
                )
            }
            // dossier partagé réglé et rien ici : c'est le serveur qui calcule, le téléphone récupère
            r == null && Partage.actif(this) && serveur?.enCalcul == true -> Affichage(
                "Diarisation",
                "En cours de calcul sur le serveur depuis ${heure(serveur!!.calculDepuis)}.\nLe résultat arrivera ici tout seul.",
                null, bouton2 = "Calculer quand même sur ce téléphone", action2 = { lancerDiarisation() },
            )
            r == null && Memoire.estConference(src) -> Affichage(
                "Diarisation",
                "Le serveur transcrit d'office les vidéos de la mémoire, une à la fois, sans publicité à repérer. " +
                    "Le texte et les voix arriveront ici tout seuls ; en attendant, l'épisode s'écoute et s'annote déjà.",
                null, bouton2 = "Calculer plutôt sur ce téléphone", action2 = { lancerDiarisation() },
            )
            r == null && Partage.actif(this) && (serveur?.enAttente == true || Demandes.depuis(this, ep.guid) > 0) -> Affichage(
                "Diarisation",
                "Demandé au serveur ${heure(Demandes.depuis(this, ep.guid).takeIf { it > 0 } ?: System.currentTimeMillis())} : " +
                    "il télécharge l'épisode puis le transcrit avant tout le reste.\nLe résultat arrivera ici tout seul.",
                null, bouton2 = "Calculer plutôt sur ce téléphone", action2 = { lancerDiarisation() },
            )
            r == null && Partage.actif(this) && serveurLu && serveur?.resultat != true && !Diarisation.enCours() -> Affichage(
                "Diarisation",
                "Voix et texte calculés par le serveur, la lecture et tes remarques continuent ici." +
                    (if (!Store.estTelecharge(this, src, ep)) "\nLe serveur télécharge lui-même l'épisode." else ""),
                null, "Transcrire sur le serveur", { demanderAuServeur() },
                avant = "La transcription n'est pas sur le serveur.",
                bouton2 = if (Store.estTelecharge(this, src, ep)) "Calculer sur ce téléphone" else null, action2 = { lancerDiarisation() },
            )
            r != null -> {
                val bat = r.batterieDebut - r.batterieFin
                val seuilActuel = Reglages.seuil(this)
                val coeursActuels = Reglages.coeurs(this)
                // les réglages ont-ils changé depuis ce calcul ?
                val memes = r.seg == seg.id && r.emb == emb.id &&
                    abs(r.seuil - seuilActuel) < 0.005f && r.coeurs == coeursActuels
                // replié : une seule ligne ; un toucher sur l'en-tête déplie le détail
                val texteCalcul = texteCalculS?.let { " · texte ${Store.court((it * 1000).toInt())}" } ?: ""
                val ligne = "Calcul ${Store.court((r.diarisationS * 1000).toInt())} · " +
                    "%.1f× le temps réel".format(Locale.FRANCE, r.vitesse) + texteCalcul +
                    (if (bat > 0) " · batterie −$bat %" else " · batterie stable")
                resume = ligne
                val detail = buildString {
                    append(ligne)
                    append("\n\nProfil ${r.profil.ifBlank { "—" }} · seuil ${"%.2f".format(Locale.FRANCE, r.seuil)} · ${r.coeurs} cœurs")
                    append("\n${Modeles.parId(r.seg).nom} + ${Modeles.parId(r.emb).nom}")
                    append("\ndécodage ${Store.court((r.decodageS * 1000).toInt())}")
                    if (!memes) {
                        append("\n\nRéglages actuels : ${Reglages.nomProfil(this@PlayerActivity)} · ${seg.nom} + ${emb.nom}")
                        append(" · seuil ${"%.2f".format(Locale.FRANCE, seuilActuel)} · $coeursActuels cœurs")
                    }
                }
                val ailleurs = Diarisation.resumeAilleurs(this)
                if (ailleurs != null) {
                    // relance impossible tant que l'autre calcul tourne : on l'indique à la place du bouton
                    Affichage("Calcul", "$detail\n\n$ailleurs", null)
                } else {
                    Affichage(
                        "Calcul", detail, null,
                        if (memes) "Relancer avec les mêmes réglages" else "Relancer avec le profil ${Reglages.nomProfil(this)}",
                    ) { lancerDiarisation() }
                }
            }
            !Store.estTelecharge(this, src, ep) -> Affichage(
                "Diarisation", "Possible dès que la partie est téléchargée.\n$profil", null,
            )
            manquants.isNotEmpty() || asrManquant -> {
                val octets = manquants.sumOf { it.octets } + (if (asrManquant) asr.octets else 0L)
                Affichage(
                    "Diarisation", "Profil $profil" + (if (Reglages.transcrire(this)) "\nTexte : ${asr.nom}" else ""), null,
                    "Installer ${Modeles.taille(octets)} puis " + (if (Reglages.transcrire(this)) "diariser et transcrire" else "diariser"),
                ) { lancerDiarisation() }
            }
            else -> Affichage(
                "Diarisation",
                "Profil $profil" + (if (Reglages.transcrire(this)) " · texte ${asr.nom}" else "") +
                    "\nLa lecture et tes remarques continuent pendant le calcul.", null,
                if (Reglages.transcrire(this)) "Diariser et transcrire" else "Diariser cette partie",
            ) { lancerDiarisation() }
        }

        // repliable seulement quand un résultat existe et qu'aucun calcul ne tourne pour cette partie
        val repliable = r != null && resume != null && !Diarisation.enCoursPour(ep.guid)
        val deplie = !repliable || diarDeplie
        TuileSouple(
            titre = a.titre,
            deplie = deplie,
            repliable = repliable,
            surBascule = { repli.basculer() },
            resume = resume,
            icone = Icons.Rounded.GraphicEq,
            actionEntete = {
                TextButton(
                    onClick = { startActivity(Intent(this@PlayerActivity, ReglagesActivity::class.java)) },
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Icon(Icons.Rounded.Settings, null, tint = Couleurs.Attenue, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Modèles", fontSize = 12.5.sp, color = Couleurs.Attenue, fontWeight = FontWeight.Normal)
                }
            },
        ) {
            a.avant?.let {
                Text(it, fontSize = 12.5.sp, lineHeight = 17.sp, color = Couleurs.Accent, modifier = Modifier.padding(bottom = 6.dp))
            }
            Text(a.detail, fontSize = 12.5.sp, lineHeight = 17.sp, color = Couleurs.Attenue)
            if (a.progres != null) {
                val p by animateFloatAsState(a.progres, label = "calcul")
                LinearProgressIndicator(
                    progress = { p },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(6.dp).clip(CircleShape),
                    color = Couleurs.Accent, trackColor = Couleurs.Bord2,
                )
            }
            if (a.bouton != null) {
                Button(
                    onClick = a.action,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                ) { Text(a.bouton, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
            if (a.bouton2 != null) {
                OutlinedButton(
                    onClick = a.action2,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (a.bouton2 == "Arrêter") Couleurs.Rouge else Couleurs.Bord2),
                ) { Text(a.bouton2, fontSize = 13.5.sp, color = if (a.bouton2 == "Arrêter") Couleurs.Rouge else Couleurs.Texte) }
            }
            if (Diarisation.enCours()) BoutonEcranCalcul()
        }
    }

    /**
     * Calcul long : l'écran noir garde le téléphone éveillé sans brûler l'OLED ni la batterie,
     * plutôt que de laisser la mise en veille ralentir le calcul.
     */
    @Composable
    @NonSkippableComposable
    private fun BoutonEcranCalcul() {
        OutlinedButton(
            onClick = { startActivity(Intent(this, CalculActivity::class.java)) },
            modifier = Modifier.padding(top = 12.dp).height(40.dp),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, Couleurs.Bord2),
            contentPadding = PaddingValues(start = 12.dp, end = 14.dp),
        ) {
            Icon(Icons.Rounded.DarkMode, null, tint = Couleurs.Accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("Écran de calcul", fontSize = 13.sp, color = Couleurs.Texte, fontWeight = FontWeight.Normal)
        }
        TexteDiscret("Écran noir, reste allumé jusqu'à la fin du calcul", modifier = Modifier.padding(top = 4.dp), taille = 11.5.sp)
    }

    /** Tuile 2 : une ligne par locuteur, avec la couleur de la bande. Toucher pour le nommer ou confirmer. */
    @Composable
    @NonSkippableComposable
    private fun TuileLocuteurs(repli: Repli) {
        suivre()
        val r = resultat
        val montre = r != null && !Diarisation.enCoursPour(ep.guid)
        val dernier = remember { arrayOfNulls<Resultat>(1) }
        if (r != null) dernier[0] = r
        AnimatedVisibility(montre, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            val res = r ?: dernier[0] ?: return@AnimatedVisibility
            val details = Noms.details(this@PlayerActivity, ep.guid)
            val proposees = Propositions.lire(this@PlayerActivity, ep.guid)
            val n = res.recurrentes.size
            val voixTxt = if (n > 1) "$n locuteurs" else "$n locuteur"
            val pubs = if (res.pubs.isEmpty()) "aucune publicité" else "${res.pubs.size} publicité" + (if (res.pubs.size > 1) "s" else "")
            Tuile(
                titre = "$voixTxt · $pubs",
                deplie = repli.deplie,
                surBascule = { repli.basculer() },
                icone = Icons.Rounded.RecordVoiceOver,
                modifier = Modifier.padding(top = 10.dp),
            ) {
                val couleurs = res.couleurs()
                val total = res.recurrentes.sumOf { it.tempsS.toDouble() }.coerceAtLeast(1.0)
                for (v in res.recurrentes) {
                    val d = details[v.loc]
                    val prop = if (d == null) proposees[v.loc] else null
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                            .clickable { dialogue = if (prop != null) Dialogue.Proposee(res, v.loc, prop) else Dialogue.Nommer(res, v.loc) }
                            .heightIn(min = 44.dp).padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Pastille(couleurs[v.loc]?.let { Color(it) } ?: Couleurs.Pub, largeur = 16.dp, hauteur = 12.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (prop != null) "${res.libelle(v.loc, noms)} · ${prop.nom} ?" else res.libelle(v.loc, noms),
                                fontSize = 13.5.sp,
                                color = if (d != null) Couleurs.Texte else if (prop != null) Couleurs.Violet else Couleurs.Clair,
                                fontWeight = if (d != null || prop != null) FontWeight.SemiBold else FontWeight.Normal,
                            )
                            if (d != null && d.auto) {
                                Text("voix reconnue · ressemblance ${(d.score * 100).toInt()} %", fontSize = 11.sp, color = Couleurs.Vert)
                            }
                            if (prop != null) Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.AutoAwesome, null, tint = Couleurs.Violet, modifier = Modifier.size(12.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("proposé par l'IA · à valider", fontSize = 11.sp, color = Couleurs.Violet)
                            }
                        }
                        val part = (100 * v.tempsS / total).toInt()
                        Text("$part %  ·  ${v.minutes} min", fontFamily = Mono, fontSize = 11.5.sp, color = Couleurs.Discret)
                        if (d == null) {
                            Text(
                                if (prop != null) "valider" else "nommer", fontSize = 11.5.sp,
                                color = if (prop != null) Couleurs.Violet else Couleurs.Accent, modifier = Modifier.padding(start = 10.dp),
                            )
                        }
                    }
                }
                // voix encore anonymes : l'IA peut écouter les annonces de l'animateur
                val anonymes = res.recurrentes.count { it.loc !in details && it.loc !in proposees }
                if (anonymes > 0 && ReglagesIA.prete(this@PlayerActivity) && transcrit()) {
                    val enCours = IA.enAttente(TacheIA.Locuteurs(ep.guid))
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                            .clickable(enabled = !enCours) { proposerParIA(automatique = false) }
                            .heightIn(min = 40.dp).padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (enCours) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.5.dp, color = Couleurs.Violet)
                        else Icon(Icons.Rounded.AutoAwesome, null, tint = Couleurs.Violet, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (enCours) "L'IA écoute les annonces de l'animateur…" else "Demander à l'IA qui parle",
                            fontSize = 13.sp, color = Couleurs.Violet,
                        )
                    }
                }
                if (res.pubs.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Pastille(Couleurs.Pub, largeur = 16.dp, hauteur = 12.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Publicité", fontSize = 13.sp, color = Couleurs.Discret)
                    }
                }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun LigneChoix(lib: String, icone: ImageVector? = null, encre: Color = Couleurs.Texte, action: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = action)
                .heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icone != null) {
                Icon(icone, null, tint = if (encre == Couleurs.Texte) Couleurs.Attenue else encre, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(14.dp))
            }
            Text(lib, fontSize = 15.sp, color = encre)
        }
    }

    @Composable
    @NonSkippableComposable
    private fun DialogueNommer(r: Resultat, loc: Int) {
        val candidats = mutableListOf<String>()
        ep.animateur?.takeIf { it.isNotBlank() }?.let { candidats.add(it) }
        ep.invites.forEach { if (it.nom !in candidats) candidats.add(it.nom) }
        val actuel = noms[loc]
        val choix = candidats.map { n ->
            val pris = noms.entries.firstOrNull { it.value == n && it.key != loc }
            if (pris != null) "$n  (déjà ${r.libelle(pris.key, emptyMap())})" else n
        }.toMutableList()
        choix.add("Autre nom…")
        if (actuel != null) choix.add("Retirer le nom")
        AlertDialog(
            onDismissRequest = { dialogue = null },
            containerColor = Couleurs.Surface2,
            title = { Text("Qui est ${r.libelle(loc, noms)} ?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    choix.forEachIndexed { i, lib ->
                        LigneChoix(lib, encre = if (i > candidats.size) Couleurs.Rouge else Couleurs.Texte) {
                            dialogue = null
                            when {
                                i < candidats.size -> {
                                    // un nom ne désigne qu'une voix : on le retire de l'ancienne
                                    noms.entries.filter { it.value == candidats[i] && it.key != loc }
                                        .forEach { Noms.ecrire(this@PlayerActivity, ep.guid, it.key, null) }
                                    attribuer(r, loc, candidats[i])
                                }
                                i == candidats.size -> dialogue = Dialogue.AutreNom(loc)
                                else -> {
                                    Noms.ecrire(this@PlayerActivity, ep.guid, loc, null)
                                    apresNommage()
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialogue = null }) { Text("Annuler") } },
        )
    }

    @Composable
    @NonSkippableComposable
    private fun DialogueAutreNom(loc: Int) {
        var nom by remember { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        AlertDialog(
            onDismissRequest = { dialogue = null },
            containerColor = Couleurs.Surface2,
            title = { Text("Nom du locuteur") },
            text = {
                OutlinedTextField(
                    value = nom, onValueChange = { nom = it }, singleLine = true,
                    placeholder = { Text("Nom", color = Couleurs.Discret) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                LaunchedEffect(Unit) {
                    delay(150)
                    runCatching { focus.requestFocus() }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    dialogue = null
                    val n = nom.trim()
                    val r = resultat
                    if (n.isNotEmpty() && r != null) attribuer(r, loc, n)
                }) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { dialogue = null }) { Text("Annuler", color = Couleurs.Attenue) } },
        )
    }

    /** Nom proposé par l'IA : rien n'est mémorisé avant que l'auditeur valide. */
    @Composable
    @NonSkippableComposable
    private fun DialogueProposee(r: Resultat, loc: Int, p: Proposition) {
        AlertDialog(
            onDismissRequest = { dialogue = null },
            containerColor = Couleurs.Surface2,
            icon = { Icon(Icons.Rounded.AutoAwesome, null, tint = Couleurs.Violet) },
            title = { Text("${r.libelle(loc, noms)} : ${p.nom} ?") },
            text = {
                Column {
                    Text(
                        "Proposé par l'IA" + (if (p.certitude == "forte") ", avec une bonne certitude" else "") +
                            if (p.indice.isNotBlank()) ", d'après :" else ".",
                        fontSize = 14.sp, color = Couleurs.Clair,
                    )
                    if (p.indice.isNotBlank()) {
                        Text(
                            "« ${p.indice} »", fontSize = 14.sp, color = Couleurs.Violet,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    TexteDiscret("Rien n'est mémorisé avant ta validation.", modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                    LigneChoix("Ce n'est pas lui", Icons.Rounded.Delete, Couleurs.Rouge) {
                        dialogue = null
                        Propositions.refuser(this@PlayerActivity, ep.guid, loc)
                        signaler()
                    }
                    LigneChoix("Autre nom…", Icons.Rounded.Edit) { dialogue = Dialogue.AutreNom(loc) }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        dialogue = null
                        noms.entries.filter { it.value == p.nom && it.key != loc }
                            .forEach { Noms.ecrire(this@PlayerActivity, ep.guid, it.key, null) }
                        attribuer(r, loc, p.nom)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Couleurs.Violet, contentColor = Couleurs.Fond),
                ) { Text("Valider") }
            },
            dismissButton = { TextButton(onClick = { dialogue = null }) { Text("Plus tard", color = Couleurs.Attenue) } },
        )
    }

    /** Case « YouTube » des feuilles de remarque : séquence dont il faudra retrouver la vidéo. */
    @Composable
    @NonSkippableComposable
    private fun CaseYoutube(coche: Boolean, surChange: (Boolean) -> Unit) {
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp).clip(MaterialTheme.shapes.small).clickable { surChange(!coche) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = coche, onCheckedChange = surChange,
                colors = CheckboxDefaults.colors(checkedColor = Couleurs.Youtube, uncheckedColor = Couleurs.Discret),
            )
            IconeYoutube(actif = coche)
            Spacer(Modifier.width(10.dp))
            Text("À retrouver sur YouTube pour la vidéo", fontSize = 13.5.sp, color = if (coche) Couleurs.Texte else Couleurs.Clair)
        }
    }

    /** Nom choisi par l'auditeur : il vaut confirmation, la voix entre dans la mémoire. */
    private fun attribuer(r: Resultat, loc: Int, nom: String) {
        Noms.ecrire(this, ep.guid, loc, nom)
        val empreinte = r.empreintes[loc]
        if (empreinte != null) {
            VoixConnues.apprendre(this, nom, r.emb, empreinte)
            Thread { Partage.deposerVoix(this) }.start()
            Toast.makeText(this, "Voix de $nom mémorisée : elle sera reconnue dans les prochains épisodes", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Diarisation d'une version précédente : relance-la pour que cette voix soit mémorisée", Toast.LENGTH_LONG).show()
        }
        apresNommage()
    }

    private fun apresNommage() {
        noms = Noms.lire(this, ep.guid)
        signaler()
    }

    private fun lancerDiarisation() {
        if (Diarisation.enCours()) return
        val (seg, emb) = Reglages.modeles(this)
        val manquants = listOf(seg, emb).filter { !Modeles.installe(this, it) }.distinctBy { it.id }
        val asr = Modeles.asrParId(Reglages.asr(this))
        val asrManquant = Reglages.transcrire(this) && !Modeles.asrInstalle(this, asr)
        if (manquants.isNotEmpty() || asrManquant) {
            val octets = manquants.sumOf { it.octets } + (if (asrManquant) asr.octets else 0L)
            // édition publique : taille et avertissement en données mobiles avant de télécharger
            Reseau.confirmerTelechargement(this, "Modèles de diarisation et de transcription", octets) {
                lancerApresInstallation = true
                for (m in manquants) {
                    Modeles.telecharger(this, m) { ok ->
                        if (!ok && !isDestroyed) Toast.makeText(this, "Échec du téléchargement : ${m.nom}", Toast.LENGTH_LONG).show()
                    }
                }
                if (asrManquant) installerAsr(asr)
                signaler()
            }
        } else {
            DiarisationService.lancer(this, ep.guid)
        }
        signaler()
    }

    private fun installerAsr(asr: ModeleAsr) {
        Modeles.telechargerAsr(this, asr) { ok ->
            if (!ok && !isDestroyed) Toast.makeText(this, "Échec du téléchargement : ${asr.nom}", Toast.LENGTH_LONG).show()
        }
    }

    // ---------------------------------------------------------------- remarques

    /** Met la lecture en pause et renvoie l'instant exact de l'appui. */
    private fun figerInstant(): Int {
        reprendre = actif() && Player.enLecture
        if (reprendre) Player.pause()
        return if (actif() && Player.estPret) Player.position() else Store.position(this, ep.guid)
    }

    private fun finNote() {
        noteT = -1
        if (reprendre) {
            reprendre = false
            Player.jouer()
        }
        signaler()
    }

    /**
     * Recul de l'horodatage : on réagit souvent après le passage entendu.
     * Maintenant / −15 / −30 / −45 s, un seul choix à la fois.
     */
    @Composable
    @NonSkippableComposable
    private fun RangeeRecul(choisi: Int, surChoix: (Int) -> Unit) {
        Text("La remarque porte sur :", fontSize = 12.sp, color = Couleurs.Discret, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (recul in RECULS) {
                val actif = recul == choisi
                val fond by animateColorAsState(if (actif) Couleurs.Accent else Color.Transparent, label = "recul")
                val encre by animateColorAsState(if (actif) Couleurs.Fond else Couleurs.Clair, label = "encreRecul")
                val forme = RoundedCornerShape(10.dp)
                Box(
                    Modifier.weight(if (recul == 0) 1.5f else 1f).height(44.dp).clip(forme).background(fond)
                        .border(1.dp, if (actif) Couleurs.Accent else Couleurs.Bord2, forme)
                        .clickable { surChoix(recul) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (recul == 0) "à l'instant" else "−${recul / 1000} s",
                        fontSize = 13.sp, color = encre, maxLines = 1,
                        fontFamily = if (recul != 0) Mono else null,
                        fontWeight = if (actif) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }

    private fun titreNote(type: String, instant: Int, recul: Int): String {
        val quoi = if (type == "vocal") "Note vocale" else "Note écrite"
        return if (recul == 0) "$quoi à ${Store.court(instant)}" else "$quoi à ${Store.court(maxOf(0, instant - recul))}  (−${recul / 1000} s)"
    }

    // --- note écrite : la dictée démarre tout de suite, le clavier reste là pour corriger

    private fun noteEcrite() {
        noteT = figerInstant()
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Remarque à ${Store.court(noteT)}")
        val l = lanceurDictee
        try {
            if (l == null) throw ActivityNotFoundException()
            l.launch(i)
        } catch (ex: ActivityNotFoundException) {
            ouvrirSaisie("")
        }
    }

    private fun ouvrirSaisie(initial: String) {
        if (noteT < 0) noteT = figerInstant()
        feuille = Feuille.Ecrite(initial, noteT)
    }

    /** Ferme une feuille une seule fois, puis reprend la lecture si elle tournait. */
    private fun clore(f: Feuille) {
        if (feuille === f) {
            feuille = null
            finNote()
        }
    }

    @Composable
    @NonSkippableComposable
    private fun FeuilleEcrite(f: Feuille.Ecrite) {
        val etat = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val scope = rememberCoroutineScope()
        var champ by remember { mutableStateOf(TextFieldValue(f.initial, TextRange(f.initial.length))) }
        var recul by remember { mutableIntStateOf(0) }
        var youtube by remember { mutableStateOf(false) }
        val focus = remember { FocusRequester() }
        val fermer = {
            scope.launch { etat.hide() }.invokeOnCompletion { clore(f) }
            Unit
        }
        ModalBottomSheet(
            onDismissRequest = { clore(f) },
            sheetState = etat,
            containerColor = Couleurs.Surface,
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 20.dp).imePadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Edit, null, tint = Couleurs.Accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(titreNote("texte", f.instant, recul), style = MaterialTheme.typography.titleMedium)
                }
                OutlinedTextField(
                    value = champ, onValueChange = { champ = it },
                    minLines = 3,
                    placeholder = { Text("Ta remarque…", color = Couleurs.Discret) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp).focusRequester(focus),
                )
                RangeeRecul(recul) { recul = it }
                CaseYoutube(youtube) { youtube = it }
                Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = fermer) { Text("Annuler", color = Couleurs.Attenue) }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        val t = champ.text.trim()
                        if (t.isNotEmpty()) {
                            val maintenant = System.currentTimeMillis()
                            // par Remarques : c'est là que se déclenche la réponse automatique de l'IA
                            Remarques.ajouter(this@PlayerActivity, ep.guid, Note(maintenant, maxOf(0, f.instant - recul), "texte", t, maintenant, decalageMs = recul, youtube = youtube))
                            notes = Store.notes(this@PlayerActivity, ep.guid)
                            signaler()
                        }
                        fermer()
                    }) { Text("Enregistrer") }
                }
                // clavier ouvert d'emblée, comme SOFT_INPUT_STATE_VISIBLE
                LaunchedEffect(Unit) {
                    delay(200)
                    runCatching { focus.requestFocus() }
                }
            }
        }
    }

    // --- note vocale : enregistrement conservé, transcription juste après

    private fun noteVocale() {
        noteT = figerInstant()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            val l = lanceurMicro
            if (l != null) l.launch(Manifest.permission.RECORD_AUDIO) else finNote()
            return
        }
        feuilleEnregistrement()
    }

    private fun feuilleEnregistrement() {
        val instant = if (noteT >= 0) noteT else figerInstant()
        val id = System.currentTimeMillis()
        val nomFichier = "note-$id.wav"
        val fichier = NotesVocales.fichier(this, nomFichier)
        val enr = Enregistreur(fichier)
        if (!enr.demarrer()) {
            Toast.makeText(this, "Micro indisponible", Toast.LENGTH_LONG).show()
            finNote()
            return
        }
        feuille = Feuille.Vocale(enr, fichier, nomFichier, id, instant)
    }

    @Composable
    @NonSkippableComposable
    private fun FeuilleVocale(f: Feuille.Vocale) {
        // la feuille ne se ferme que par ses boutons, comme l'ancien dialogue non annulable
        val autorise = remember { booleanArrayOf(false) }
        val etat = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || autorise[0] },
        )
        val scope = rememberCoroutineScope()
        var recul by remember { mutableIntStateOf(0) }
        var youtube by remember { mutableStateOf(false) }
        var ms by remember { mutableIntStateOf(0) }
        var niveau by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(f) {
            while (true) {
                ms = f.enr.dureeMs
                niveau = (f.enr.niveau * 140).coerceAtMost(100f) / 100f
                delay(100)
            }
        }
        val niveauDoux by animateFloatAsState(niveau, tween(100), label = "niveau")
        val pulse = rememberInfiniteTransition(label = "enregistrement")
        val point by pulse.animateFloat(1f, 0.3f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "point")

        fun terminer(garde: Boolean) {
            if (f.close) return
            f.close = true
            f.enr.arreter()
            if (garde && f.enr.dureeMs >= 700) {
                val n = Note(f.id, maxOf(0, f.instant - recul), "vocal", "", f.id, decalageMs = recul, audio = f.nomFichier, etat = "transcription", youtube = youtube)
                Remarques.ajouter(this, ep.guid, n)
                notes = Store.notes(this, ep.guid)
                transcrireNote(n.id)
            } else {
                f.fichier.delete()
            }
            finNote()
            autorise[0] = true
            scope.launch { etat.hide() }.invokeOnCompletion { if (feuille === f) feuille = null }
        }

        ModalBottomSheet(
            onDismissRequest = { terminer(false) },
            sheetState = etat,
            containerColor = Couleurs.Surface,
            properties = ModalBottomSheetProperties(SecureFlagPolicy.Inherit, isFocusable = true, shouldDismissOnBackPress = false),
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 20.dp)) {
                Text(titreNote("vocal", f.instant, recul), style = MaterialTheme.typography.titleMedium)
                Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).graphicsLayer { alpha = point }.clip(CircleShape).background(Couleurs.Rouge))
                    Spacer(Modifier.width(12.dp))
                    val s = ms / 1000
                    Text("%d:%02d".format(s / 60, s % 60), fontFamily = Mono, fontSize = 34.sp, color = Couleurs.Texte)
                }
                LinearProgressIndicator(
                    progress = { niveauDoux },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(8.dp).clip(CircleShape),
                    color = Couleurs.Accent, trackColor = Couleurs.Bord2,
                )
                TexteDiscret(
                    "Parle, puis Enregistrer : l'audio est conservé et transcrit juste après.",
                    modifier = Modifier.padding(top = 10.dp),
                )
                RangeeRecul(recul) { recul = it }
                CaseYoutube(youtube) { youtube = it }
                Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { terminer(false) }) { Text("Annuler", color = Couleurs.Attenue) }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { terminer(true) }) {
                        Icon(Icons.Rounded.Mic, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Enregistrer")
                    }
                }
            }
        }
    }

    /** Transcrit une note vocale ; installe d'abord Whisper si besoin. Écrit dans le stockage même si l'écran a fermé. */
    private fun transcrireNote(id: Long) = Remarques.transcrire(this, ep.guid, id)

    /** L'écran se redessine via l'écouteur de Remarques. */
    private fun modifierNote(guid: String, id: Long, maj: (Note) -> Unit) = Remarques.modifier(this, guid, id, maj)

    /** Transcriptions coupées par la fermeture de l'application : on les relance. */
    private fun reprendreTranscriptionsInterrompues() {
        if (Transcripteur.occupe) return
        notes.filter { it.type == "vocal" && (it.etat == "transcription" || it.etat == "installation") }
            .forEach { transcrireNote(it.id) }
    }

    @Composable
    @NonSkippableComposable
    private fun SectionRemarques(repli: Repli) {
        suivre()
        val angle by animateFloatAsState(if (repli.deplie) 180f else 0f, label = "chevronNotes")
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp).clip(MaterialTheme.shapes.small)
                .clickable { repli.basculer() }.heightIn(min = 44.dp).padding(start = 2.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (notes.isEmpty()) "Mes remarques" else "Mes remarques · ${notes.size}",
                style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Rounded.ExpandMore, contentDescription = if (repli.deplie) "Replier" else "Déplier",
                tint = Couleurs.Accent, modifier = Modifier.size(26.dp).rotate(angle),
            )
        }
        AnimatedVisibility(repli.deplie, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(Modifier.fillMaxWidth()) {
                if (notes.isEmpty()) {
                    TexteDiscret(
                        "Aucune remarque. Pendant l'écoute, le rond micro enregistre ta voix, le crayon lance la dictée ; " +
                            "avec tes écouteurs, un double appui suffit. La lecture se met en pause et tu peux reculer " +
                            "l'horodatage de 15, 30 ou 45 secondes.",
                        taille = 12.5.sp,
                    )
                } else {
                    val r = resultat
                    val couleurs = r?.couleurs() ?: emptyMap()
                    val modele = Modeles.asrParId(Reglages.asr(this@PlayerActivity))
                    for (n in notes.sortedBy { it.tMs }) {
                        key(n.id) { LigneRemarque(n, r, couleurs, modele) }
                    }
                }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun LigneRemarque(n: Note, r: Resultat?, couleurs: Map<Int, Int>, modele: ModeleAsr) {
        // couleur de la personne qui parlait à cet instant
        val loc = r?.locA(n.tMs)
        val teinte = loc?.let { couleurs[it] }
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                .combinedClickable(onClick = { allerA(n.tMs) }, onLongClick = { dialogue = Dialogue.Menu(n) })
                .padding(vertical = 10.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (r != null) {
                Pastille(teinte?.let { Color(it) } ?: Couleurs.Surface2, modifier = Modifier.padding(top = 1.dp))
                Spacer(Modifier.width(10.dp))
            }
            Column {
                Text(Store.court(n.tMs), fontFamily = Mono, fontSize = 11.5.sp, color = Couleurs.Accent)
                if (n.decalageMs > 0) Text("−${n.decalageMs / 1000} s", fontFamily = Mono, fontSize = 10.sp, color = Couleurs.Discret)
                if (n.youtube) IconeYoutube(Modifier.padding(top = 4.dp), hauteur = 12.dp)
            }
            Spacer(Modifier.width(10.dp))
            if (n.type == "vocal" && n.audio != null) {
                val joue = noteJouee == n.id
                val fond by animateColorAsState(if (joue) Couleurs.Accent else Couleurs.Clair, label = "reecoute")
                Box(
                    Modifier.size(26.dp).clip(CircleShape).background(fond).clickable { jouerNote(n) },
                    contentAlignment = Alignment.Center,
                ) {
                    Crossfade(joue, label = "iconeReecoute") { j ->
                        Icon(
                            if (j) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (j) "Arrêter" else "Réécouter",
                            tint = Couleurs.Fond, modifier = Modifier.size(18.dp),
                        )
                    }
                }
            } else {
                Icon(Icons.Rounded.Edit, null, tint = Couleurs.Attenue, modifier = Modifier.padding(top = 2.dp).size(15.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                val etat = n.etat
                when {
                    etat == "transcription" -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = Couleurs.Accent)
                        Spacer(Modifier.width(8.dp))
                        Text("Transcription en cours…", fontSize = 13.sp, color = Couleurs.Accent)
                    }
                    etat == "installation" -> Text(
                        "Téléchargement de ${modele.nom} · ${(Modeles.asrProgression(this@PlayerActivity, modele) * 100).toInt()} %",
                        fontSize = 13.sp, color = Couleurs.Accent,
                    )
                    etat != null && etat.startsWith("erreur:") -> Text(
                        "Transcription impossible : ${etat.removePrefix("erreur:")}\nAppui long pour réessayer.",
                        fontSize = 12.5.sp, lineHeight = 17.sp, color = Couleurs.Rouge,
                    )
                    else -> Text(n.texte, fontSize = 13.5.sp, lineHeight = 18.sp, color = Couleurs.Clair)
                }
                if (loc != null && noms[loc] != null) {
                    Text("pendant ${noms[loc]}", fontSize = 11.sp, color = Couleurs.Discret, modifier = Modifier.padding(top = 3.dp))
                }
                BulleReponse(n)
            }
        }
    }

    private fun jouerNote(n: Note) {
        val deja = noteJouee == n.id
        arreterNote()
        if (deja) {
            signaler()
            return
        }
        val f = NotesVocales.fichier(this, n.audio ?: return)
        if (!f.exists()) {
            Toast.makeText(this, "Enregistrement introuvable", Toast.LENGTH_SHORT).show()
            return
        }
        if (Player.enLecture) Player.pause()
        try {
            lecteurNote = MediaPlayer().apply {
                setDataSource(f.absolutePath)
                setOnCompletionListener {
                    arreterNote()
                    signaler()
                }
                prepare()
                start()
            }
            noteJouee = n.id
        } catch (e: Exception) {
            arreterNote()
        }
        signaler()
    }

    private fun arreterNote() {
        lecteurNote?.release()
        lecteurNote = null
        noteJouee = -1L
        signaler()
    }

    @Composable
    @NonSkippableComposable
    private fun DialogueMenu(n: Note) {
        AlertDialog(
            onDismissRequest = { dialogue = null },
            containerColor = Couleurs.Surface2,
            title = { Text("Remarque à ${Store.court(n.tMs)}") },
            text = {
                Column {
                    LigneChoix("Modifier le texte", Icons.Rounded.Edit) { dialogue = Dialogue.Edition(n) }
                    if (n.type == "vocal" && n.audio != null) {
                        LigneChoix("Transcrire à nouveau", Icons.Rounded.Subtitles) {
                            dialogue = null
                            transcrireNote(n.id)
                        }
                    }
                    if (ReglagesIA.prete(this@PlayerActivity) && transcrit() && n.texte.isNotBlank()) {
                        LigneChoix(if (n.reponse != null) "Refaire la réponse" else "Demander une réponse à l'IA", Icons.Rounded.AutoAwesome) {
                            dialogue = null
                            IA.demander(this@PlayerActivity, TacheIA.ReponseNote(ep.guid, n.id))
                            signaler()
                        }
                    }
                    LigneChoix(
                        if (n.youtube) "Retirer « à retrouver sur YouTube »" else "À retrouver sur YouTube",
                        Icons.Rounded.SmartDisplay, if (n.youtube) Couleurs.Texte else Couleurs.Youtube,
                    ) {
                        dialogue = null
                        modifierNote(ep.guid, n.id) { it.youtube = !it.youtube }
                    }
                    LigneChoix("Supprimer", Icons.Rounded.Delete, Couleurs.Rouge) { dialogue = Dialogue.Suppression(n) }
                }
            },
            confirmButton = { TextButton(onClick = { dialogue = null }) { Text("Annuler") } },
        )
    }

    @Composable
    @NonSkippableComposable
    private fun DialogueEdition(n: Note) {
        var champ by remember { mutableStateOf(TextFieldValue(n.texte, TextRange(n.texte.length))) }
        AlertDialog(
            onDismissRequest = { dialogue = null },
            containerColor = Couleurs.Surface2,
            title = { Text("Modifier · ${Store.court(n.tMs)}") },
            text = {
                OutlinedTextField(
                    value = champ, onValueChange = { champ = it }, minLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    dialogue = null
                    val t = champ.text.trim()
                    if (t.isNotEmpty()) modifierNote(ep.guid, n.id) {
                        it.texte = t
                        it.etat = null
                    }
                }) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { dialogue = null }) { Text("Annuler", color = Couleurs.Attenue) } },
        )
    }

    /** Place disque : le MP3 part, remarques, voix, texte et IA restent ; réécouter le retélécharge. */
    @Composable
    @NonSkippableComposable
    private fun DialogueSupprimerMp3() {
        AlertDialog(
            onDismissRequest = { dialogue = null },
            containerColor = Couleurs.Surface2,
            title = { Text("Supprimer le MP3 ?") },
            text = {
                Text(
                    "Libère ${Modeles.taille(Store.fichierAudio(this, src, ep).length())}. Tes remarques, les voix, la transcription " +
                        "et les productions de l'IA sont gardées ; pour réécouter, l'épisode se retélécharge.",
                    fontSize = 14.sp, color = Couleurs.Clair,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    dialogue = null
                    Nettoyage.supprimerMp3(this, src, ep)
                    lecteurVisible = false
                    signaler()
                }) { Text("Supprimer", color = Couleurs.Rouge) }
            },
            dismissButton = { TextButton(onClick = { dialogue = null }) { Text("Annuler") } },
        )
    }

    @Composable
    @NonSkippableComposable
    private fun DialogueSuppression(n: Note) {
        AlertDialog(
            onDismissRequest = { dialogue = null },
            containerColor = Couleurs.Surface2,
            text = {
                Text(
                    if (n.type == "vocal") "Supprimer cette remarque et son enregistrement ?" else "Supprimer cette remarque ?",
                    fontSize = 15.sp, color = Couleurs.Texte,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    dialogue = null
                    if (noteJouee == n.id) arreterNote()
                    n.audio?.let { NotesVocales.fichier(this, it).delete() }
                    notes.removeAll { it.id == n.id }
                    Store.sauverNotes(this, ep.guid, notes)
                    signaler()
                }) { Text("Supprimer", color = Couleurs.Rouge) }
            },
            dismissButton = { TextButton(onClick = { dialogue = null }) { Text("Annuler") } },
        )
    }

    // ---------------------------------------------------------------- intelligence artificielle

    /** L'IA lit la transcription : sans elle, ni résumé, ni réponse, ni article. */
    private fun transcrit() = texteCalculS != null || Transcriptions.existe(this, ep.guid)

    /**
     * Tuile 3 : résumé et articles. Les demandes partent dans la file de l'IA et se calculent
     * en arrière-plan, écran fermé compris ; la tuile ne fait que suivre.
     */
    @Composable
    @NonSkippableComposable
    private fun TuileIA(repli: Repli) {
        suivre()
        val active = ReglagesIA.active(this)
        val prete = active && ReglagesIA.prete(this)
        val transcrit = transcrit()
        val res = resumeIA
        val arts = articlesIA
        // les réponses aux remarques s'affichent sous chaque remarque, pas ici
        val taches = IA.enCoursPour(ep.guid).filter { it !is TacheIA.ReponseNote }
        val cour = IA.courant
        val enCalcul = cour?.tache?.takeIf { it.guid == ep.guid && it !is TacheIA.ReponseNote }
        val resumeReplie = when {
            enCalcul != null -> "${enCalcul.libelle} en cours"
            taches.isNotEmpty() -> "${taches.first().libelle} en attente"
            else -> listOfNotNull(
                res?.let { "résumé prêt" },
                arts.size.takeIf { it > 0 }?.let { if (it > 1) "$it articles" else "1 article" },
            ).joinToString(" · ").ifBlank { if (active) "Résumé, réponses et articles" else "désactivée" }
                .replaceFirstChar { it.uppercase() }
        }
        Tuile(
            titre = "Intelligence artificielle",
            deplie = repli.deplie,
            surBascule = { repli.basculer() },
            resume = resumeReplie,
            icone = Icons.Rounded.AutoAwesome,
            modifier = Modifier.padding(top = 10.dp),
        ) {
            // état : ce qui manque avant de pouvoir demander quoi que ce soit
            when {
                !active -> {
                    TexteDiscret("Résumés, réponses et articles : active l'IA dans les réglages", taille = 12.5.sp)
                    BoutonReglagesIA()
                }
                !prete -> {
                    val f = ReglagesIA.fournisseur(this@PlayerActivity)
                    val manque = if (f == Fournisseur.LOCAL) "Le modèle ${ReglagesIA.modele(this@PlayerActivity).nom} n'est pas encore installé."
                    else "Il manque la clé d'API ${f.nom}."
                    TexteDiscret("$manque L'IA s'en sert pour les résumés, les réponses et les articles.", taille = 12.5.sp, couleur = Couleurs.Attenue)
                    BoutonReglagesIA()
                }
                !transcrit -> TexteDiscret(
                    "L'IA travaille à partir de la transcription : transcris d'abord l'épisode.",
                    taille = 12.5.sp, couleur = Couleurs.Attenue,
                )
                else -> TexteDiscret("Moteur : ${ReglagesIA.nomMoteur(this@PlayerActivity)}", taille = 11.5.sp)
            }
            if (prete && Diarisation.enCours()) {
                TexteDiscret(
                    "Un calcul de diarisation ou de transcription tourne : les demandes à l'IA attendront qu'il se termine.",
                    modifier = Modifier.padding(top = 6.dp), taille = 12.sp, couleur = Couleurs.Accent,
                )
            }

            if (prete) {
                val tacheResume = TacheIA.Resume(ep.guid)
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            IA.demander(this@PlayerActivity, tacheResume)
                            signaler()
                        },
                        enabled = transcrit && !IA.enAttente(tacheResume),
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) { Text(if (res != null) "Refaire le résumé" else "Résumer", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                    OutlinedButton(
                        onClick = { dialogue = Dialogue.ChoixArticle },
                        enabled = transcrit,
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (transcrit) Couleurs.Accent else Couleurs.Bord2),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) { Text("Générer un article", fontSize = 13.sp, color = if (transcrit) Couleurs.Accent else Couleurs.Discret, maxLines = 1) }
                }
                // la conversation se tient sur son propre écran ; le compteur rappelle qu'elle est gardée
                OutlinedButton(
                    onClick = {
                        startActivity(Intent(this@PlayerActivity, ConversationActivity::class.java).putExtra(ConversationActivity.GUID, ep.guid))
                    },
                    enabled = transcrit,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (transcrit) Couleurs.Accent else Couleurs.Bord2),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    val encre = if (transcrit) Couleurs.Accent else Couleurs.Discret
                    Icon(Icons.Rounded.QuestionAnswer, null, tint = encre, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (echangesIA > 0) "Conversation avec l'IA ($echangesIA)" else "Poser une question à l'IA",
                        fontSize = 13.sp, color = encre, maxLines = 1,
                    )
                }
            }

            // progression : la tâche en cours pour cet épisode, puis celles qui attendent leur tour
            if (taches.isNotEmpty()) {
                val ligne = when {
                    enCalcul != null -> "${enCalcul.libelle} · ${cour?.etape ?: ""}" + (IA.ecoule()?.let { " · $it" } ?: "")
                    Diarisation.enCours() -> "${taches.first().libelle} · en attente de la fin du calcul"
                    cour != null -> "${taches.first().libelle} · en attente : l'IA termine une autre demande"
                    else -> "${taches.first().libelle} · en attente"
                }
                val ensuite = taches.filter { it !== enCalcul }.let { if (enCalcul == null) it.drop(1) else it }
                Text(ligne, fontSize = 12.5.sp, lineHeight = 17.sp, color = Couleurs.Accent, modifier = Modifier.padding(top = 12.dp))
                if (ensuite.isNotEmpty()) TexteDiscret("Ensuite : " + ensuite.joinToString(", ") { it.libelle.lowercase(Locale.FRANCE) })
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp).clip(CircleShape),
                    color = Couleurs.Accent, trackColor = Couleurs.Bord2,
                )
            }
            val erreurs = (listOf<TacheIA>(TacheIA.Resume(ep.guid)) + TypeArticle.entries.map { TacheIA.Article(ep.guid, it) })
                .filter { !IA.enAttente(it) }
                .mapNotNull { t -> IA.erreurs[IA.cle(t)]?.let { "${t.libelle} impossible : $it" } }
            for (e in erreurs) {
                Text(e, fontSize = 12.5.sp, lineHeight = 17.sp, color = Couleurs.Rouge, modifier = Modifier.padding(top = 8.dp))
            }
            if (IA.courant != null) BoutonEcranCalcul()

            if (res != null) ResumeIA(res)

            if (arts.isNotEmpty()) {
                Text("Articles", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp, bottom = 2.dp))
                val format = remember { SimpleDateFormat("d MMMM 'à' HH:mm", Locale.FRANCE) }
                for ((t, f) in arts) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Description, null, tint = Couleurs.Attenue, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.nom, fontSize = 13.5.sp, color = Couleurs.Texte)
                            TexteDiscret(format.format(Date(f.lastModified())), taille = 11.sp)
                        }
                        TextButton(onClick = {
                            startActivity(
                                Intent(this@PlayerActivity, ArticleActivity::class.java)
                                    .putExtra(ArticleActivity.GUID, ep.guid).putExtra(ArticleActivity.TYPE, t.id)
                            )
                        }) { Text("Ouvrir", color = Couleurs.Accent) }
                    }
                }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun BoutonReglagesIA() {
        OutlinedButton(
            onClick = { startActivity(Intent(this, ReglagesActivity::class.java)) },
            modifier = Modifier.padding(top = 10.dp).height(40.dp),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, Couleurs.Bord2),
            contentPadding = PaddingValues(start = 12.dp, end = 14.dp),
        ) {
            Icon(Icons.Rounded.Settings, null, tint = Couleurs.Accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("Réglages de l'IA", fontSize = 13.sp, color = Couleurs.Texte, fontWeight = FontWeight.Normal)
        }
    }

    /**
     * Résumé replié sur quelques lignes ; toucher un horodatage lance l'émission à ce passage.
     * Dessous, le petit lecteur qui lit le résumé à voix haute et garde sa position.
     */
    @Composable
    @NonSkippableComposable
    private fun ResumeIA(res: Productions.Resume) {
        Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
            Text("Résumé", style = MaterialTheme.typography.titleSmall)
            val quand = remember(res.date) { SimpleDateFormat("d MMMM 'à' HH:mm", Locale.FRANCE).format(Date(res.date)) }
            TexteDiscret(listOf(res.moteur, quand).filter { it.isNotBlank() }.joinToString(" · "), taille = 11.sp)
        }
        var deplie by remember { mutableStateOf(false) }
        // TexteMarkdown ne signale pas le débordement : on l'estime d'après le texte lui-même
        val deborde = remember(res.texte) { res.texte.trim().lines().size > 8 || res.texte.length > 600 }
        TexteMarkdown(
            res.texte,
            surHorodatage = { ms -> ecouterA(ms) },
            modifier = Modifier.padding(top = 6.dp).animateContentSize(),
            lignesMax = if (deplie) Int.MAX_VALUE else 8,
            taille = 13f,
        )
        if (deborde || deplie) {
            Text(
                if (deplie) "Replier" else "Lire la suite", fontSize = 12.5.sp, color = Couleurs.Accent,
                modifier = Modifier.clip(MaterialTheme.shapes.small).clickable { deplie = !deplie }.padding(vertical = 6.dp),
            )
        }
        LecteurResume(ep.guid, res.texte, Modifier.padding(top = 8.dp))
    }

    /**
     * Choix du type d'article et consigne libre. La dernière consigne est reproposée :
     * on garde souvent le même angle d'un épisode à l'autre.
     */
    @Composable
    @NonSkippableComposable
    private fun DialogueArticle() {
        var type by remember { mutableStateOf(TypeArticle.BLOG) }
        var instruction by remember { mutableStateOf(Productions.derniereInstruction(this)) }
        // dictée Google : le texte reconnu s'ajoute à la consigne, sans remplacer ce qui est déjà écrit
        val dictee = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val txt = if (r.resultCode == RESULT_OK) r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() else null
            if (!txt.isNullOrBlank()) instruction = if (instruction.isBlank()) txt else instruction.trimEnd() + " " + txt
        }
        AlertDialog(
            onDismissRequest = { dialogue = null },
            containerColor = Couleurs.Surface2,
            title = { Text("Générer un article") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TexteDiscret(
                        "À partir de la transcription et de tes remarques. Le calcul se fait en arrière-plan.",
                        modifier = Modifier.padding(bottom = 8.dp), taille = 12.5.sp,
                    )
                    for (t in TypeArticle.entries) {
                        val existe = articlesIA.any { it.first == t }
                        Row(
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { type = t }
                                .heightIn(min = 48.dp).padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = type == t, onClick = { type = t },
                                colors = RadioButtonDefaults.colors(selectedColor = Couleurs.Accent, unselectedColor = Couleurs.Attenue),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(t.nom, fontSize = 15.sp, color = Couleurs.Texte)
                                if (existe) TexteDiscret("remplace l'actuel", taille = 11.sp)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = instruction, onValueChange = { instruction = it },
                        minLines = 2, maxLines = 6,
                        label = { Text("Ton instruction pour l'IA (facultatif)") },
                        placeholder = { Text("angle critique, pour des dirigeants de PME, ton ironique…", color = Couleurs.Discret) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        trailingIcon = {
                            IconButton(onClick = {
                                val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
                                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Ton instruction pour l'IA")
                                try {
                                    dictee.launch(i)
                                } catch (ex: ActivityNotFoundException) {
                                    Toast.makeText(this@PlayerActivity, "Dictée indisponible sur ce téléphone", Toast.LENGTH_SHORT).show()
                                }
                            }) { Icon(Icons.Rounded.Mic, contentDescription = "Dicter l'instruction", tint = Couleurs.Accent) }
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    dialogue = null
                    val texte = instruction.trim()
                    Productions.noterInstruction(this@PlayerActivity, texte)
                    IA.demander(this@PlayerActivity, TacheIA.Article(ep.guid, type, texte))
                    signaler()
                }) { Text("Générer") }
            },
            dismissButton = { TextButton(onClick = { dialogue = null }) { Text("Annuler", color = Couleurs.Attenue) } },
        )
    }

    /**
     * Réponse de l'IA sous une remarque. Pas de Surface ni de texte cliquable dans la bulle :
     * le toucher et l'appui long doivent rester ceux de la ligne (aller à l'instant, menu).
     */
    @Composable
    @NonSkippableComposable
    private fun BulleReponse(n: Note) {
        val etat = n.reponseEtat
        val attente = etat == "attente" || etat == "calcul"
        val erreur = etat?.takeIf { it.startsWith("erreur:") }?.removePrefix("erreur:")
        val rep = n.reponse
        if (rep == null && !attente && erreur == null) return
        val forme = MaterialTheme.shapes.small
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp).clip(forme)
                .background(Couleurs.AccentSombre.copy(alpha = 0.6f))
                .border(1.dp, Couleurs.Accent.copy(alpha = 0.22f), forme)
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = Couleurs.Accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("Réponse de l'IA", fontSize = 11.5.sp, color = Couleurs.Accent, fontWeight = FontWeight.SemiBold)
            }
            if (attente) {
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = Couleurs.Accent)
                    Spacer(Modifier.width(8.dp))
                    Text("L'IA prépare une réponse…", fontSize = 12.5.sp, color = Couleurs.Attenue)
                }
            }
            if (erreur != null) {
                Text("Réponse impossible : $erreur", fontSize = 12.5.sp, lineHeight = 17.sp, color = Couleurs.Rouge, modifier = Modifier.padding(top = 6.dp))
            }
            if (rep != null) {
                val md = remember(rep) { markdown(rep) }
                var deplie by remember { mutableStateOf(false) }
                var deborde by remember { mutableStateOf(false) }
                Text(
                    md, fontSize = 13.sp, lineHeight = 18.sp, color = Couleurs.Clair,
                    maxLines = if (deplie) Int.MAX_VALUE else 6, overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!deplie) deborde = it.hasVisualOverflow },
                    modifier = Modifier.padding(top = 6.dp).animateContentSize(),
                )
                if (deborde || deplie) {
                    Text(
                        if (deplie) "Replier" else "Lire la suite", fontSize = 12.5.sp, color = Couleurs.Accent,
                        modifier = Modifier.clip(MaterialTheme.shapes.small).clickable { deplie = !deplie }.padding(top = 6.dp, bottom = 2.dp),
                    )
                }
            }
        }
    }

    // --- Markdown simple, tel que l'écrivent les consignes : ## titres, - puces, **gras**, [mm:ss]

    private val motifEnLigne = Regex("\\*\\*(.+?)\\*\\*|\\[(\\d{1,2}(?::\\d{2}){1,2})]")

    /** Gras et horodatages ; chaque horodatage porte sa position en ms (annotation « horo »). */
    private fun AnnotatedString.Builder.enLigne(s: String) {
        var i = 0
        for (m in motifEnLigne.findAll(s)) {
            append(s.substring(i, m.range.first))
            val gras = m.groups[1]
            if (gras != null) {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Couleurs.Texte)) { enLigne(gras.value) }
            } else {
                val h = m.groupValues[2]
                val ms = h.split(':').fold(0) { acc, p -> acc * 60 + p.toInt() } * 1000
                pushStringAnnotation("horo", ms.toString())
                withStyle(SpanStyle(fontFamily = Mono, color = Couleurs.Accent)) { append(h) }
                pop()
            }
            i = m.range.last + 1
        }
        append(s.substring(i))
    }

    /** Un seul texte annoté : il se replie avec maxLines, sans mesurer des blocs séparés. */
    private fun markdown(md: String): AnnotatedString = buildAnnotatedString {
        var premier = true
        var blanc = false
        for (brut in md.trim().lines()) {
            val l = brut.trimEnd()
            if (l.isBlank()) {
                blanc = true
                continue
            }
            val titre = l.startsWith("#")
            if (!premier) append(if (blanc || titre) "\n\n" else "\n")
            premier = false
            blanc = false
            val t = l.trimStart()
            when {
                titre -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Couleurs.Texte, fontSize = 14.sp)) {
                    enLigne(l.trimStart('#').trim())
                }
                t.startsWith("- ") || t.startsWith("* ") -> {
                    append("•  ")
                    enLigne(t.drop(2))
                }
                else -> enLigne(l)
            }
        }
    }
}
