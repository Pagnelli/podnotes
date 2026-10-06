package org.agnelli.podnotes

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import org.agnelli.podnotes.ui.Mono
import org.agnelli.podnotes.ui.Rafraichisseur
import org.agnelli.podnotes.ui.ecran
import org.agnelli.podnotes.ui.rememberRafraichisseur

/**
 * Écran de calcul : noir complet, écran allumé. Sur un OLED le noir ne consomme rien, et un écran
 * allumé empêche HyperOS d'endormir la diarisation ou l'IA. Texte gris sombre qui se déplace
 * doucement chaque minute, pour ne rien marquer. On quitte par retour ou appui long ; le calcul continue.
 */
class CalculActivity : ComponentActivity() {
    private companion object {
        val GRIS = Color(0xFF5E646A)
        val GRIS_FONCE = Color(0xFF3A3F44)
        val GRIS_CLAIR = Color(0xFF80878D)
        val ROUGE = Color(0xFFB0453B)

        /** Parcours du bloc central, un pas par minute : quelques dp suffisent contre le marquage. */
        val DECALAGES = listOf(0 to 0, 8 to -6, 14 to 4, 6 to 12, -4 to 8, -12 to -2, -8 to -12, 2 to -8)
    }

    private val rafraichi = Rafraichisseur()

    /** Instant figé au toucher du crayon : la dictée prend plusieurs secondes. */
    private var noteGuid: String? = null
    private var noteT = 0

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.setBackgroundColor(android.graphics.Color.BLACK)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        ecran { EcranCalcul() }
    }

    override fun onResume() {
        super.onResume()
        rafraichi.signaler()
    }

    /** Une diarisation, une transcription ou une tâche d'IA en cours ou en file. */
    private fun calculEnCours() = Diarisation.enCours() || IA.courant != null || IA.taille() > 0

    private fun terminer() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        finish()
    }

    // ---------------------------------------------------------------- écran

    @Composable
    @NonSkippableComposable
    private fun EcranCalcul() {
        val tic = rememberRafraichisseur(1000)
        tic.version
        rafraichi.version
        val enCours = calculEnCours()
        var fini by remember { mutableStateOf(false) }
        LaunchedEffect(enCours) {
            if (enCours) {
                fini = false
                return@LaunchedEffect
            }
            // entre deux tâches la file est brièvement vide : on laisse deux secondes avant de conclure
            delay(2_000)
            if (calculEnCours()) return@LaunchedEffect
            fini = true
            if (Diarisation.courant?.erreur != null) {
                // interruption : le message reste affiché, seul le maintien de l'écran allumé est levé
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                delay(3_000)
                terminer()
            }
        }
        val minute = (SystemClock.elapsedRealtime() / 60_000).toInt()
        val (dx, dy) = DECALAGES[minute % DECALAGES.size]
        val x by animateDpAsState(dx.dp, tween(4_000), label = "x")
        val y by animateDpAsState(dy.dp, tween(4_000), label = "y")

        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .pointerInputAppuiLong { finish() },
        ) {
            TexteGris(
                "Appui long pour quitter · le calcul continue", GRIS_FONCE, 11.sp,
                Modifier.align(Alignment.TopCenter).padding(top = 28.dp),
            )
            Column(
                Modifier.align(Alignment.Center).offset(x, y).padding(horizontal = 36.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (fini) Termine() else Avancement()
            }
            if (Player.episode != null) {
                Controles(Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp))
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun Termine() {
        // une erreur ne doit pas passer pour une fin normale
        val erreur = Diarisation.courant?.erreur
        if (erreur != null) {
            TexteGris("Interrompu", GRIS_CLAIR, 28.sp)
            TexteGris(erreur, GRIS_FONCE, 13.sp, Modifier.padding(top = 10.dp))
        } else {
            TexteGris("Terminé", GRIS_CLAIR, 28.sp)
        }
    }

    @Composable
    @NonSkippableComposable
    private fun Avancement() {
        val diar = Diarisation.courant?.takeIf { Diarisation.enCours() }
        val ia = IA.courant
        when {
            diar != null -> {
                TexteGris(if (diar.texteSeul) "Transcription" else "Diarisation", GRIS, 15.sp)
                if (diar.titre.isNotBlank()) TexteGris(diar.titre, GRIS_FONCE, 13.sp, Modifier.padding(top = 4.dp))
                val f = Diarisation.avancement(this, diar) ?: diar.progres
                TexteGris("${(f.coerceIn(0f, 1f) * 100).toInt()} %", GRIS_CLAIR, 64.sp, Modifier.padding(top = 18.dp, bottom = 10.dp), mono = true)
                TexteGris(diar.etape, GRIS, 14.sp)
                Diarisation.texteReste(this, diar)?.let { TexteGris(it, GRIS_FONCE, 13.sp, Modifier.padding(top = 4.dp)) }
            }
            ia != null -> {
                TexteGris("Intelligence artificielle", GRIS, 15.sp)
                val titre = remember(ia.tache.guid) { Catalogue.trouver(this, ia.tache.guid)?.titre }
                TexteGris(ia.tache.libelle, GRIS_CLAIR, 26.sp, Modifier.padding(top = 18.dp))
                if (titre != null) TexteGris(titre, GRIS_FONCE, 13.sp, Modifier.padding(top = 4.dp))
                LinearProgressIndicator(
                    modifier = Modifier.padding(vertical = 18.dp).width(160.dp).height(2.dp),
                    color = GRIS, trackColor = Color(0xFF15171A),
                )
                TexteGris(ia.etape, GRIS, 14.sp)
                IA.ecoule()?.let { TexteGris(it, GRIS_FONCE, 20.sp, Modifier.padding(top = 6.dp), mono = true) }
                val n = IA.taille() - 1
                if (n > 0) TexteGris("puis $n autre" + (if (n > 1) "s tâches" else " tâche"), GRIS_FONCE, 12.sp, Modifier.padding(top = 10.dp))
            }
            IA.taille() > 0 -> TexteGris("Calcul en attente", GRIS, 15.sp)
            else -> TexteGris("Aucun calcul en cours", GRIS, 15.sp)
        }
    }

    // ---------------------------------------------------------------- lecture et remarques

    @Composable
    @NonSkippableComposable
    private fun Controles(modifier: Modifier) {
        val ep = Player.episode ?: return
        val dictee = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val txt = if (res.resultCode == RESULT_OK) res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() else null
            val g = noteGuid
            if (!txt.isNullOrBlank() && g != null) {
                val maintenant = System.currentTimeMillis()
                Remarques.ajouter(this, g, Note(maintenant, noteT, "texte", txt, maintenant, decalageMs = 15_000))
                Toast.makeText(this, "Remarque enregistrée", Toast.LENGTH_SHORT).show()
            }
        }
        Column(modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TexteGris(ep.titre, GRIS_FONCE, 12.sp, lignes = 1)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { Player.sauter(-15_000); rafraichi.signaler() }) {
                    Text("−15 s", fontFamily = Mono, fontSize = 13.sp, color = GRIS)
                }
                IconButton(onClick = { Player.basculer(); rafraichi.signaler() }, enabled = Player.estPret) {
                    Icon(
                        if (Player.enLecture) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (Player.enLecture) "Pause" else "Lecture", tint = GRIS_CLAIR, modifier = Modifier.size(30.dp),
                    )
                }
                TextButton(onClick = { Player.sauter(15_000); rafraichi.signaler() }) {
                    Text("+15 s", fontFamily = Mono, fontSize = 13.sp, color = GRIS)
                }
                Spacer(Modifier.width(8.dp))
                Text("${Store.court(Player.position())} / ${Store.court(Player.duree())}", fontFamily = Mono, fontSize = 12.sp, color = GRIS)
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                Micro()
                Box(
                    Modifier.size(52.dp).clip(CircleShape).border(1.dp, GRIS_FONCE, CircleShape)
                        .clickable {
                            noteGuid = ep.guid
                            noteT = maxOf(0, Player.position() - 15_000)
                            dicter { dictee.launch(it) }
                        },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Edit, "Remarque dictée", tint = GRIS) }
            }
        }
    }

    /** Remarque mains libres : la voix annonce l'écoute ; rouge pulsé tant qu'elle dure. */
    @Composable
    @NonSkippableComposable
    private fun Micro() {
        val actif = MainsLibres.actif
        val pulsation = rememberInfiniteTransition(label = "micro")
        val alpha by pulsation.animateFloat(0.35f, 0.9f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "alpha")
        Box(
            Modifier.size(64.dp).clip(CircleShape)
                .background(if (actif) ROUGE.copy(alpha = alpha) else Color.Transparent)
                .border(1.dp, if (actif) ROUGE else GRIS_FONCE, CircleShape)
                .clickable {
                    // un second toucher clôt la remarque, comme le geste des écouteurs
                    if (actif) MainsLibres.terminer(garder = true) else MainsLibres.demarrer(this)
                    rafraichi.signaler()
                },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Mic, "Remarque vocale mains libres", tint = if (actif) Color.Black else GRIS_CLAIR, modifier = Modifier.size(30.dp)) }
    }

    @Composable
    @NonSkippableComposable
    private fun TexteGris(
        texte: String,
        couleur: Color,
        taille: androidx.compose.ui.unit.TextUnit,
        modifier: Modifier = Modifier,
        mono: Boolean = false,
        lignes: Int = 3,
    ) {
        Text(
            texte, color = couleur, fontSize = taille, fontFamily = if (mono) Mono else null,
            textAlign = TextAlign.Center, maxLines = lignes, overflow = TextOverflow.Ellipsis, modifier = modifier,
        )
    }

    private fun Modifier.pointerInputAppuiLong(action: () -> Unit): Modifier =
        this.then(Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { action() }) })

    private fun dicter(lancer: (Intent) -> Unit) {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Remarque à ${Store.court(noteT)}")
        try {
            lancer(i)
        } catch (ex: ActivityNotFoundException) {
            Toast.makeText(this, "La dictée vocale n'est pas disponible sur ce téléphone", Toast.LENGTH_SHORT).show()
        }
    }
}
