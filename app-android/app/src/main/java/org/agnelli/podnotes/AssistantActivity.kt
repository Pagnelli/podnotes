package org.agnelli.podnotes

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.agnelli.podnotes.ui.BarreHaut
import org.agnelli.podnotes.ui.Carte
import org.agnelli.podnotes.ui.Couleurs
import org.agnelli.podnotes.ui.TexteDiscret
import org.agnelli.podnotes.ui.ecran
import org.agnelli.podnotes.ui.rememberRafraichisseur

/**
 * Assistant du premier lancement de l'édition publique, en trois écrans :
 *  1. ce que fait PodNotes, et ce qui reste sur le téléphone ;
 *  2. les fonctions voulues (« notes seules » ou « notes et transcription », puis les options) ;
 *  3. des émissions à cocher et, si la transcription est choisie, les modèles à installer en Wi-Fi.
 * Les autorisations (notifications, micro) sont demandées à la fin, une fois leur usage expliqué.
 * Tout se règle ensuite dans Réglages › Écoute › Fonctions.
 */
class AssistantActivity : ComponentActivity() {
    private var etape by mutableIntStateOf(0)
    private var transcription by mutableStateOf(true)
    private var personnes by mutableStateOf(true)
    private var ia by mutableStateOf(false)
    private var partage by mutableStateOf(false)
    private var choisies by mutableStateOf(setOf<String>())
    /** Relecture immédiate après un choix rangé dans les réglages (modèle de transcription, installation). */
    private var tic by mutableIntStateOf(0)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        transcription = Fonctions.transcription(this)
        personnes = Fonctions.personnes(this)
        ia = ReglagesIA.active(this)
        partage = Fonctions.partage(this)
        ecran { Assistant() }
    }

    /** Fin de l'assistant : choix enregistrés, émissions ajoutées, puis les autorisations système. */
    private fun terminer() {
        Fonctions.changerTranscription(this, transcription)
        Fonctions.changerPersonnes(this, personnes)
        Fonctions.changerPartage(this, partage)
        ReglagesIA.changerActive(this, ia)
        // « notes seules » : pas de transcription derrière une diarisation lancée par erreur
        if (!transcription) Reglages.changerTranscrire(this, false)
        for (id in choisies) Sources.suivre(this, id)
        val ajoutees = Sources.TOUTES.filter { it.id in choisies }
        if (ajoutees.isNotEmpty()) Thread { for (s in ajoutees) runCatching { Catalogue.rafraichir(this, s) } }.start()
        Fonctions.finirAssistant(this)
        val demandes = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) demandes.add(Manifest.permission.POST_NOTIFICATIONS)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            demandes.add(Manifest.permission.RECORD_AUDIO)
        }
        if (demandes.isEmpty()) finish() else requestPermissions(demandes.toTypedArray(), 1)
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        @Suppress("DEPRECATION")
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        finish()
    }

    // ---------------------------------------------------------------- écrans

    @Composable
    @NonSkippableComposable
    private fun Assistant() {
        val r = rememberRafraichisseur(1000)
        r.version
        tic
        BackHandler(etape > 0) { etape-- }
        Column(Modifier.fillMaxSize()) {
            BarreHaut(titre = "Bienvenue dans PodNotes", sousTitre = "Étape ${etape + 1} sur 3")
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                when (etape) {
                    0 -> Presentation()
                    1 -> ChoixFonctions()
                    else -> EmissionsEtModeles()
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (etape > 0) {
                    OutlinedButton(
                        onClick = { etape-- }, border = BorderStroke(1.dp, Couleurs.Bord2),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) { Text("Retour", color = Couleurs.Texte) }
                }
                Button(
                    onClick = { if (etape < 2) etape++ else terminer() },
                    colors = ButtonDefaults.buttonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) { Text(if (etape < 2) "Continuer" else "Commencer") }
            }
        }
    }

    @Composable
    private fun Paragraphe(texte: String) {
        Text(texte, fontSize = 15.sp, lineHeight = 21.sp, color = Couleurs.Texte, modifier = Modifier.padding(bottom = 12.dp))
    }

    @Composable
    @NonSkippableComposable
    private fun Presentation() {
        Spacer(Modifier.height(8.dp))
        Paragraphe("PodNotes sert à écouter des podcasts en prenant des notes, écrites ou dictées, chacune attachée à son instant.")
        Paragraphe(
            "Si tu le souhaites, il sépare aussi les voix (qui parle, et quand) et écrit le texte de l'émission. " +
                "Tu retrouves alors ce qui se disait au moment de chaque note."
        )
        Carte(Modifier.padding(top = 4.dp)) {
            Text("Ce qui reste sur ton téléphone", style = MaterialTheme.typography.titleSmall)
            TexteDiscret(
                "Les notes, les calculs, le texte et les empreintes de voix restent sur le téléphone. Rien n'est envoyé " +
                    "sans ton accord : l'intelligence artificielle en ligne et le dossier partagé sont désactivés.",
                taille = 13.sp, modifier = Modifier.padding(top = 6.dp),
            )
        }
        Carte(Modifier.padding(top = 10.dp)) {
            Text("Usage privé", style = MaterialTheme.typography.titleSmall)
            TexteDiscret(
                "Les transcriptions et extraits sont pour ton usage personnel : les émissions appartiennent à leurs auteurs.",
                taille = 13.sp, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }

    @Composable
    @NonSkippableComposable
    private fun ChoixFonctions() {
        Paragraphe("Que veux-tu faire avec PodNotes ? Tout se change ensuite dans Réglages › Écoute › Fonctions.")
        Choix(
            "Prendre des notes seulement", "Écoute et notes horodatées. Rien de lourd à installer.", !transcription,
        ) { transcription = false }
        Choix(
            "Notes, voix et texte de l'émission",
            "En plus : séparation des voix et transcription sur le téléphone. Modèles d'environ 1,1 Go à installer une fois, en Wi-Fi.",
            transcription,
        ) { transcription = true }
        TexteDiscret("Options", taille = 13.sp, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
        Case("Personnes suivies", "Retrouver les émissions où parle une personne que tu suis.", personnes) { personnes = it }
        Case(
            "Intelligence artificielle", "Résumés et questions sur l'épisode, sur le téléphone ou avec ta propre clé d'un service en ligne. " +
                "Rien n'est installé tant que tu ne l'as pas choisi.", ia,
        ) { ia = it }
        Case("Dossier partagé", "Seulement si tu as ton propre serveur (NAS, PC toujours allumé).", partage) { partage = it }
    }

    @Composable
    @NonSkippableComposable
    private fun EmissionsEtModeles() {
        Paragraphe("Coche des émissions pour commencer, ou passe : la recherche de l'accueil trouve tous les podcasts.")
        Carte(rembourrage = 6.dp) {
            for (s in Sources.SUGGESTIONS) {
                Case(s.nom, s.diffuseur, s.id in choisies) { choisies = if (it) choisies + s.id else choisies - s.id }
            }
        }
        if (transcription) {
            TexteDiscret("Texte de l'émission", taille = 13.sp, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
            val turbo = Modeles.asrParId("asr-whisper-turbo")
            val small = Modeles.asrParId("asr-whisper-small")
            val asr = Reglages.asr(this)
            Choix("${turbo.nom} · ${Modeles.taille(turbo.octets)}", "Le plus fidèle en français.", asr == turbo.id) {
                Reglages.choisirAsr(this, turbo.id)
                tic++
            }
            Choix("${small.nom} · ${Modeles.taille(small.octets)}", "Trois fois plus léger, pour un téléphone modeste ; quelques fautes.", asr == small.id) {
                Reglages.choisirAsr(this, small.id)
                tic++
            }
            Installation()
        }
    }

    /** Les modèles du profil choisi et de la transcription : installables tout de suite, en Wi-Fi seulement. */
    @Composable
    @NonSkippableComposable
    private fun Installation() {
        val (seg, emb) = Reglages.modeles(this)
        val asr = Modeles.asrParId(Reglages.asr(this))
        val manquants = listOf(seg, emb).filter { !Modeles.installe(this, it) }.distinctBy { it.id }
        val asrManquant = !Modeles.asrInstalle(this, asr)
        val octets = manquants.sumOf { it.octets } + (if (asrManquant) asr.octets else 0L)
        val enCours = manquants.any { Downloads.enCours("modele:" + it.id) } || Modeles.asrEnTelechargement(asr)
        Carte(Modifier.padding(top = 10.dp)) {
            when {
                octets == 0L -> Text("Modèles installés : tout est prêt.", fontSize = 14.sp, color = Couleurs.Vert)
                enCours -> Text(
                    "Installation en cours… Tu peux commencer : elle continue pendant que tu explores.",
                    fontSize = 14.sp, color = Couleurs.Accent,
                )
                Reseau.limite(this@AssistantActivity) -> TexteDiscret(
                    "Tu n'es pas en Wi-Fi : les modèles (${Modeles.taille(octets)}) s'installeront au premier calcul, " +
                        "avec une confirmation. Fais-le en Wi-Fi.",
                    taille = 13.5.sp, couleur = Couleurs.Attenue,
                )
                else -> {
                    TexteDiscret(
                        "Modèles à installer une fois : ${Modeles.taille(octets)}. Tu peux le faire maintenant, en Wi-Fi, " +
                            "ou plus tard, au premier calcul.",
                        taille = 13.5.sp, couleur = Couleurs.Attenue,
                    )
                    OutlinedButton(
                        onClick = {
                            for (m in manquants) Modeles.telecharger(this@AssistantActivity, m) {}
                            if (asrManquant) Modeles.telechargerAsr(this@AssistantActivity, asr) {}
                            tic++
                        },
                        border = BorderStroke(1.dp, Couleurs.Accent),
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(44.dp),
                    ) { Text("Installer maintenant (${Modeles.taille(octets)})", color = Couleurs.Accent) }
                }
            }
        }
    }

    @Composable
    private fun Choix(titre: String, aide: String, choisi: Boolean, choisir: () -> Unit) {
        Surface(
            onClick = choisir,
            shape = MaterialTheme.shapes.large,
            color = if (choisi) Couleurs.Surface2 else Couleurs.Surface,
            border = BorderStroke(if (choisi) 1.5.dp else 1.dp, if (choisi) Couleurs.Accent else Couleurs.Bord),
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                RadioButton(
                    selected = choisi, onClick = choisir,
                    colors = RadioButtonDefaults.colors(selectedColor = Couleurs.Accent, unselectedColor = Couleurs.Bord2),
                )
                Column(Modifier.weight(1f).padding(top = 10.dp, start = 4.dp)) {
                    Text(titre, style = MaterialTheme.typography.titleSmall)
                    TexteDiscret(aide, taille = 12.5.sp, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
    }

    @Composable
    private fun Case(titre: String, aide: String, coche: Boolean, changer: (Boolean) -> Unit) {
        Row(
            Modifier.fillMaxWidth().clickable { changer(!coche) }.padding(vertical = 2.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Checkbox(
                checked = coche,
                onCheckedChange = changer,
                colors = CheckboxDefaults.colors(checkedColor = Couleurs.Accent, uncheckedColor = Couleurs.Bord2, checkmarkColor = Couleurs.Fond),
            )
            Column(Modifier.weight(1f).padding(top = 12.dp)) {
                Text(titre, fontSize = 14.5.sp, color = Couleurs.Texte)
                if (aide.isNotBlank()) TexteDiscret(aide, taille = 12.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}
