package org.agnelli.podnotes

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.agnelli.podnotes.ui.BarreHaut
import org.agnelli.podnotes.ui.Carte
import org.agnelli.podnotes.ui.Couleurs
import org.agnelli.podnotes.ui.Rafraichisseur
import org.agnelli.podnotes.ui.Separateur
import org.agnelli.podnotes.ui.TexteDiscret
import org.agnelli.podnotes.ui.TexteMarkdown
import org.agnelli.podnotes.ui.ecran
import org.agnelli.podnotes.ui.rememberRafraichisseur

/**
 * Questions à l'IA sur un épisode, sous forme de conversation. Les échanges sont rangés
 * par `Productions` (ils survivent à la fermeture de l'écran) et calculés par la file de l'IA :
 * l'écran ne fait que relire la conversation à chaque signal.
 */
class ConversationActivity : ComponentActivity() {
    companion object {
        const val GUID = "guid"
    }

    private lateinit var ep: Episode
    private val rafraichi = Rafraichisseur()

    /** Les lambdas à récepteur masquent `this` : `c` désigne toujours l'activité. */
    private val c: ConversationActivity get() = this

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val e = Catalogue.trouver(this, intent.getStringExtra(GUID))
        if (e == null) {
            finish()
            return
        }
        ep = e
        ecran { EcranConversation() }
    }

    override fun onResume() {
        super.onResume()
        // l'IA a pu répondre pendant qu'on était ailleurs
        signaler()
    }

    private fun signaler() = rafraichi.signaler()

    /**
     * Horodatage touché dans une réponse : on veut entendre le passage cité. Même logique que
     * l'écran d'écoute : on y va si l'épisode est chargé, sinon la position mémorisée sert de départ.
     */
    private fun ecouterA(ms: Int) {
        if (LectureVocale.enLecture) LectureVocale.pause()
        if (Player.episode?.guid == ep.guid && Player.estPret) {
            Player.aller(ms)
            if (!Player.enLecture) Player.jouer()
        } else {
            val f = Store.fichierAudio(this, Sources.parId(ep.source), ep)
            Store.sauverPosition(this, ep.guid, ms)
            if (f.length() > 0L) Player.charger(this, ep, f, lecture = true)
        }
        // on revient à l'écran d'écoute déjà ouvert plutôt que d'en empiler un second
        startActivity(
            Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.GUID, ep.guid)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
    }

    /** Nouvel essai sur le même échange : la question n'est pas dupliquée dans la conversation. */
    private fun reessayer(e: Productions.Echange) {
        Productions.majEchange(this, ep.guid, e.id) { it.copy(reponse = null, etat = "attente") }
        IA.demander(applicationContext, TacheIA.Question(ep.guid, e.id))
        signaler()
    }

    // ---------------------------------------------------------------- écran

    @Composable
    @NonSkippableComposable
    private fun EcranConversation() {
        val v = rafraichi.version
        DisposableEffect(Unit) {
            val f: () -> Unit = { signaler() }
            IA.ecouter(f)
            onDispose { IA.oublier(f) }
        }
        val echanges = remember(v) { Productions.conversation(c, ep.guid) }
        var effacer by remember { mutableStateOf(false) }
        val liste = rememberLazyListState()
        // on suit le dernier échange : nouvelle question, puis sa réponse quand elle arrive
        val dernier = echanges.lastOrNull()
        LaunchedEffect(echanges.size, dernier?.reponse, dernier?.etat) {
            if (echanges.isNotEmpty()) liste.animateScrollToItem(echanges.size - 1)
        }

        Column(Modifier.fillMaxSize()) {
            BarreHaut(titre = "Questions à l'IA", sousTitre = ep.titre, retour = { finish() }) {
                if (echanges.isNotEmpty()) {
                    IconButton(onClick = { effacer = true }) {
                        Icon(Icons.Rounded.DeleteOutline, "Effacer la conversation", tint = Couleurs.Attenue)
                    }
                }
            }
            Separateur()
            if (echanges.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = Couleurs.Discret, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.size(10.dp))
                        TexteDiscret(
                            "Pose une question sur l'épisode : qui a dit quoi, ce qu'un invité pense d'un sujet, " +
                                "un passage à retrouver. Les horodatages des réponses mènent au passage.",
                            taille = 13.5.sp, couleur = Couleurs.Attenue,
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = liste,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(echanges, key = { it.id }) { e -> Echange(e) }
                }
            }
            Saisie()
        }

        if (effacer) {
            AlertDialog(
                onDismissRequest = { effacer = false },
                title = { Text("Effacer la conversation ?") },
                text = { Text("Toutes les questions et réponses sur cet épisode disparaissent. Les remarques et articles sont conservés.") },
                confirmButton = {
                    TextButton(onClick = {
                        effacer = false
                        Productions.effacerConversation(c, ep.guid)
                        signaler()
                    }) { Text("Effacer", color = Couleurs.Rouge) }
                },
                dismissButton = { TextButton(onClick = { effacer = false }) { Text("Annuler") } },
                containerColor = Couleurs.Surface2,
            )
        }
    }

    /** Une question (à droite) et ce qu'il advient de sa réponse (à gauche). */
    @Composable
    @NonSkippableComposable
    private fun Echange(e: Productions.Echange) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Surface(
                    shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp),
                    color = Couleurs.AccentSombre,
                    border = BorderStroke(1.dp, Couleurs.Accent.copy(alpha = 0.35f)),
                    modifier = Modifier.padding(start = 48.dp),
                ) {
                    Text(
                        e.question, fontSize = 14.sp, lineHeight = 19.sp, color = Couleurs.Texte,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                Surface(
                    shape = RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp),
                    color = Couleurs.Surface,
                    border = BorderStroke(1.dp, Couleurs.Bord),
                    modifier = Modifier.padding(end = 24.dp),
                ) {
                    Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        val erreur = e.etat?.takeIf { it.startsWith("erreur:") }?.removePrefix("erreur:")
                        // une réponse restée « en attente » sans tâche dans la file : l'application a été arrêtée entre-temps
                        val interrompue = e.reponse == null && erreur == null && !IA.enAttente(TacheIA.Question(ep.guid, e.id))
                        when {
                            e.reponse != null -> TexteMarkdown(e.reponse, surHorodatage = { ecouterA(it) }, taille = 14f)
                            erreur != null -> Erreur("La réponse n'a pas pu être rédigée : $erreur", e)
                            interrompue -> Erreur("Le calcul a été interrompu.", e)
                            else -> Reflexion(e)
                        }
                    }
                }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun Erreur(message: String, e: Productions.Echange) {
        Column {
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.ErrorOutline, null, tint = Couleurs.Rouge, modifier = Modifier.size(18.dp).padding(top = 1.dp))
                Spacer(Modifier.width(8.dp))
                Text(message, fontSize = 13.5.sp, lineHeight = 18.sp, color = Couleurs.Rouge)
            }
            TextButton(onClick = { reessayer(e) }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                Icon(Icons.Rounded.Refresh, null, tint = Couleurs.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Réessayer", color = Couleurs.Accent, fontSize = 13.5.sp)
            }
        }
    }

    /** Réponse en préparation : l'étape et la durée se relisent chaque seconde. */
    @Composable
    @NonSkippableComposable
    private fun Reflexion(e: Productions.Echange) {
        val tic = rememberRafraichisseur(1000)
        tic.version
        val courant = IA.courant
        val moi = (courant?.tache as? TacheIA.Question)?.let { it.guid == ep.guid && it.echangeId == e.id } == true
        val detail = when {
            moi && courant != null -> courant.etape + (IA.ecoule()?.let { " · $it" } ?: "")
            Diarisation.enCours() -> "En attente de la fin de la diarisation"
            courant != null -> "En file d'attente, après : ${courant.tache.libelle.lowercase()}"
            else -> "En file d'attente"
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Couleurs.Accent)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("L'IA réfléchit…", fontSize = 14.sp, color = Couleurs.Clair)
                Text(detail, fontSize = 12.sp, color = Couleurs.Discret, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }

    // ---------------------------------------------------------------- saisie

    @Composable
    @NonSkippableComposable
    private fun Saisie() {
        rafraichi.version
        var texte by rememberSaveable { mutableStateOf("") }
        val clavier = LocalSoftwareKeyboardController.current
        val prete = ReglagesIA.prete(c)
        val transcrit = Transcriptions.existe(c, ep.guid)
        val possible = prete && transcrit
        val dictee = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val txt = if (res.resultCode == RESULT_OK) res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() else null
            if (!txt.isNullOrBlank()) texte = if (texte.isBlank()) txt else texte.trimEnd() + " " + txt
        }

        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 10.dp)) {
            if (!possible) {
                Carte(Modifier.padding(bottom = 8.dp), rembourrage = 12.dp) {
                    Text(
                        if (!prete) "L'IA n'est pas encore prête (${ReglagesIA.nomMoteur(c)}) : choisis un moteur dans Réglages › IA."
                        else "Transcris d'abord l'épisode : l'IA répond à partir de ce qui a été dit.",
                        fontSize = 13.sp, lineHeight = 17.sp, color = Couleurs.Accent,
                    )
                    if (!prete) {
                        TextButton(
                            onClick = { startActivity(Intent(c, ReglagesActivity::class.java)) },
                            contentPadding = PaddingValues(horizontal = 4.dp),
                        ) { Text("Ouvrir les réglages", color = Couleurs.Accent) }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = texte,
                    onValueChange = { texte = it },
                    enabled = possible,
                    placeholder = { Text("Ta question sur l'épisode") },
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = MaterialTheme.shapes.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Couleurs.Texte, unfocusedTextColor = Couleurs.Texte, disabledTextColor = Couleurs.Discret,
                        focusedContainerColor = Couleurs.Surface, unfocusedContainerColor = Couleurs.Surface, disabledContainerColor = Couleurs.Fond,
                        focusedBorderColor = Couleurs.Accent, unfocusedBorderColor = Couleurs.Bord2, disabledBorderColor = Couleurs.Bord,
                        cursorColor = Couleurs.Accent,
                        focusedPlaceholderColor = Couleurs.Discret, unfocusedPlaceholderColor = Couleurs.Discret, disabledPlaceholderColor = Couleurs.Bord2,
                    ),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { dicter { dictee.launch(it) } }, enabled = possible) {
                    Icon(Icons.Rounded.Mic, "Dicter la question", tint = if (possible) Couleurs.Attenue else Couleurs.Bord2)
                }
                val envoyable = possible && texte.isNotBlank()
                IconButton(
                    onClick = {
                        IA.poserQuestion(c, ep.guid, texte.trim())
                        texte = ""
                        clavier?.hide()
                        signaler()
                    },
                    enabled = envoyable,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, "Envoyer", tint = if (envoyable) Couleurs.Accent else Couleurs.Bord2)
                }
            }
            TexteDiscret(
                "L'IA s'appuie sur la transcription entière, tes remarques et les articles déjà rédigés. " +
                    "Cette conversation peut être exportée.",
                modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp), taille = 11.sp,
            )
        }
    }

    /** Dictée Google en français ; absente sur certains téléphones sans services Google. */
    private fun dicter(lancer: (Intent) -> Unit) {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Ta question")
        try {
            lancer(i)
        } catch (ex: ActivityNotFoundException) {
            Toast.makeText(this, "La dictée vocale n'est pas disponible sur ce téléphone", Toast.LENGTH_SHORT).show()
        }
    }
}
