package org.agnelli.podnotes

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Surface
import org.agnelli.podnotes.ui.Badge
import org.agnelli.podnotes.ui.BarreHaut
import org.agnelli.podnotes.ui.Carte
import org.agnelli.podnotes.ui.ColonneReordonnable
import org.agnelli.podnotes.ui.Couleurs
import org.agnelli.podnotes.ui.LogoEmission
import org.agnelli.podnotes.ui.Mono
import org.agnelli.podnotes.ui.Rubrique
import org.agnelli.podnotes.ui.Separateur
import org.agnelli.podnotes.ui.TexteDiscret
import org.agnelli.podnotes.ui.ecran
import org.agnelli.podnotes.ui.rememberRafraichisseur
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Premier écran : reprendre la dernière écoute, puis deux onglets —
 * les émissions suivies (ouvert par défaut) et l'historique d'écoute.
 */
class AccueilActivity : ComponentActivity() {
    /** Émissions en cours de mise à jour ; lu par l'écran à chaque rafraîchissement. */
    private val enCours = HashSet<String>()
    private var signal: (() -> Unit)? = null
    /** Nouvelle version trouvée sur AgnelliStore, proposée une fois par une fenêtre. */
    private var miseAJour by mutableStateOf<MiseAJour.Version?>(null)
    /** MP3 terminés depuis longtemps, proposés au nettoyage (calculé hors du fil principal). */
    private var nettoyage by mutableStateOf<List<Nettoyage.Candidat>>(emptyList())
    /** Onglet choisi ; la tuile des personnes suivies y renvoie. */
    private var onglet by mutableIntStateOf(0)
    @Volatile private var chercheEnCours = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        // édition publique : l'assistant du premier lancement (fonctions, suggestions, modèles, autorisations)
        if (!Fonctions.assistantFait(this)) startActivity(Intent(this, AssistantActivity::class.java))
        ecran { Accueil() }
        rafraichirTout()
        verifierMiseAJour()
        // en fond : personnes suivies (liste du serveur), remarques pas encore parties, sauvegarde du jour,
        // résultats demandés au serveur
        Thread {
            runCatching { Personnes.rafraichir(this, local = false) }
            runCatching { EnvoiRemarques.reprendre(this) }
            runCatching { EnvoiNoms.reprendre(this) }
            runCatching { Sauvegarde.siNecessaire(this) }
            runCatching { Demandes.verifier(this) }
            val l = runCatching { if (Nettoyage.aProposer(this)) Nettoyage.candidats(this) else emptyList() }.getOrElse { emptyList() }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                nettoyage = l
                signal?.invoke()
            }
        }.start()
        val demandes = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) demandes.add(Manifest.permission.POST_NOTIFICATIONS)
        // le micro doit être accordé avant la lecture pour dicter aux écouteurs, écran éteint
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            demandes.add(Manifest.permission.RECORD_AUDIO)
        }
        // édition publique : l'assistant explique d'abord à quoi servent ces autorisations, puis les demande
        if (demandes.isNotEmpty() && !Edition.publique) requestPermissions(demandes.toTypedArray(), 1)
    }

    override fun onResume() {
        super.onResume()
        signal?.invoke()
    }

    private fun ouvrir(e: Episode, lire: Boolean) {
        startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.GUID, e.guid).putExtra(PlayerActivity.LIRE, lire))
    }

    /** Toutes les émissions se mettent à jour l'une après l'autre, en arrière-plan. */
    private fun rafraichirTout() {
        Thread {
            for (s in Sources.TOUTES) {
                synchronized(enCours) { enCours.add(s.id) }
                runOnUiThread { signal?.invoke() }
                runCatching { Catalogue.rafraichir(this, s) }
                synchronized(enCours) { enCours.remove(s.id) }
                runOnUiThread { signal?.invoke() }
            }
        }.start()
    }

    /** Appel réseau hors du fil principal ; `verifier` ne réinterroge le serveur qu'une fois toutes les 6 heures. */
    private fun verifierMiseAJour() {
        if (!MiseAJour.active()) return
        Thread {
            val v = runCatching { MiseAJour.verifier(this) }.getOrNull() ?: return@Thread
            if (MiseAJour.ignoree(this, v)) return@Thread
            runOnUiThread { if (!isDestroyed) miseAJour = v }
        }.start()
    }

    @Composable
    @NonSkippableComposable
    private fun FenetreMiseAJour(v: MiseAJour.Version) {
        AlertDialog(
            onDismissRequest = { miseAJour = null },
            title = { Text("PodNotes ${v.nom} est disponible") },
            text = {
                Column {
                    if (v.octets > 0) {
                        Text("Taille : ${Modeles.taille(v.octets)}", color = Couleurs.Attenue, fontSize = 13.sp)
                        Spacer(Modifier.height(8.dp))
                    }
                    Text("Le téléchargement s'ouvre dans le navigateur ; ouvre ensuite le fichier pour l'installer par-dessus : tes données sont conservées.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    miseAJour = null
                    MiseAJour.telecharger(this, v)
                }) { Text("Télécharger", color = Couleurs.Accent) }
            },
            dismissButton = {
                TextButton(onClick = {
                    miseAJour = null
                    MiseAJour.ignorer(this, v)
                }) { Text("Plus tard", color = Couleurs.Attenue) }
            },
            containerColor = Couleurs.Surface2,
        )
    }

    // ---------------------------------------------------------------- écran

    @Composable
    @NonSkippableComposable
    private fun Accueil() {
        val r = rememberRafraichisseur()
        signal = { r.signaler() }
        val v = r.version
        val defil = rememberScrollState()

        Column(Modifier.fillMaxSize()) {
            BarreHaut(titre = "PodNotes", sousTitre = "Écouter, annoter, transcrire") {
                OutlinedIconButton(
                    onClick = { startActivity(Intent(this@AccueilActivity, ReglagesActivity::class.java)) },
                    border = BorderStroke(1.dp, Couleurs.Bord),
                ) { Icon(Icons.Rounded.Settings, "Réglages", tint = Couleurs.Attenue) }
            }
            Column(
                Modifier.weight(1f).verticalScroll(defil).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            ) {
                key(v) { CartePlantage() }
                key(v) { CarteInterruption() }
                key(v) { CartePersonnes() }
                key(v) { CarteNettoyage() }
                key(v) { CarteReprendre() }
                Spacer(Modifier.height(6.dp))
                // « Personnes suivies » décochée (édition publique) : l'onglet disparaît ; onglet = 0, 1 ou 2, quel que soit l'ordre affiché
                val ids = listOfNotNull(0, 1.takeIf { Fonctions.personnes(this@AccueilActivity) }, 2)
                if (onglet !in ids) onglet = 0
                TabRow(
                    selectedTabIndex = ids.indexOf(onglet).coerceAtLeast(0),
                    containerColor = Couleurs.Fond,
                    contentColor = Couleurs.Texte,
                    indicator = { pos ->
                        TabRowDefaults.PrimaryIndicator(Modifier.tabIndicatorOffset(pos[ids.indexOf(onglet).coerceAtLeast(0)]), width = 64.dp, color = Couleurs.Accent)
                    },
                    divider = { Separateur() },
                ) {
                    listOf(
                        "Abonnements" to Icons.Rounded.Podcasts,
                        "Personnes suivies" to Icons.Rounded.Groups,
                        "Historique" to Icons.Rounded.History,
                    ).forEachIndexed { i, (nom, ic) ->
                        if (i !in ids) return@forEachIndexed
                        Tab(
                            selected = onglet == i, onClick = { onglet = i },
                            text = { Text(nom, style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                            icon = { Icon(ic, null, modifier = Modifier.size(20.dp)) },
                            selectedContentColor = Couleurs.Texte, unselectedContentColor = Couleurs.Discret,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                AnimatedContent(
                    targetState = onglet,
                    transitionSpec = {
                        val sens = if (targetState > initialState) 1 else -1
                        (slideInHorizontally { it * sens / 5 } + fadeIn()) togetherWith (slideOutHorizontally { -it * sens / 5 } + fadeOut())
                    },
                    label = "onglets",
                ) { o ->
                    // un parent explicite : sans lui, les éléments de l'onglet s'empilent dans la Box d'AnimatedContent
                    key(v) {
                        Column(Modifier.fillMaxWidth()) {
                            when (o) {
                                0 -> Abonnements()
                                1 -> OngletPersonnes()
                                else -> OngletHistorique()
                            }
                        }
                    }
                }
            }
            Text(
                "PodNotes bêta ${BuildConfig.VERSION_NAME}", fontFamily = Mono, fontSize = 11.sp, color = Couleurs.Discret,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }
        miseAJour?.let { FenetreMiseAJour(it) }
    }

    // ---------------------------------------------------------------- plantage

    /** Rapport du dernier arrêt brutal : proposé une fois au lancement, jusqu'à ce qu'on l'envoie ou l'écarte. */
    @Composable
    @NonSkippableComposable
    private fun CartePlantage() {
        val rapport = Plantages.dernier(this) ?: return
        val lignes = rapport.lines()
        Surface(
            shape = MaterialTheme.shapes.large,
            color = Couleurs.Surface,
            border = BorderStroke(1.5.dp, Couleurs.Rouge),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        ) {
            Column(Modifier.padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ErrorOutline, null, tint = Couleurs.Rouge, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("PodNotes s'est arrêté la dernière fois", style = MaterialTheme.typography.titleSmall)
                }
                // la date, puis la première ligne de la trace : de quoi reconnaître le plantage sans l'ouvrir
                lignes.getOrNull(1)?.let { TexteDiscret(it, modifier = Modifier.padding(top = 6.dp), taille = 12.sp, couleur = Couleurs.Attenue) }
                lignes.drop(3).firstOrNull { it.isNotBlank() }?.let {
                    Text(
                        it.trim(), fontFamily = Mono, fontSize = 11.sp, color = Couleurs.Discret, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
                    )
                }
                TexteDiscret(
                    "Envoyer le rapport aide à corriger le problème.",
                    modifier = Modifier.padding(top = 6.dp, end = 6.dp), taille = 12.5.sp, couleur = Couleurs.Attenue,
                )
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { copier(rapport) }) { Text("Copier", color = Couleurs.Accent) }
                    TextButton(onClick = {
                        Plantages.effacer(this@AccueilActivity)
                        signal?.invoke()
                    }) { Text("Ignorer", color = Couleurs.Attenue) }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = { envoyerRapport(rapport) },
                        colors = ButtonDefaults.buttonColors(containerColor = Couleurs.Rouge, contentColor = Couleurs.Fond),
                    ) { Text("Envoyer le rapport") }
                }
            }
        }
    }

    /** Un calcul coupé par le téléphone : ce qui s'est passé, pourquoi, et reprise au point d'arrêt. */
    @Composable
    @NonSkippableComposable
    private fun CarteInterruption() {
        val i = Reprise.interruption(this) ?: return
        Surface(
            shape = MaterialTheme.shapes.large,
            color = Couleurs.Surface,
            border = BorderStroke(1.5.dp, Couleurs.Accent),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        ) {
            Column(Modifier.padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ErrorOutline, null, tint = Couleurs.Accent, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(if (i.texteSeul) "Transcription interrompue" else "Calcul interrompu", style = MaterialTheme.typography.titleSmall)
                }
                TexteDiscret(Reprise.resume(i), modifier = Modifier.padding(top = 6.dp, end = 6.dp), taille = 12.5.sp, couleur = Couleurs.Attenue)
                TexteDiscret(
                    "La reprise repart de là où le calcul s'était arrêté. Pour éviter une nouvelle coupure : Réglages › Calcul › Économie d'énergie.",
                    modifier = Modifier.padding(top = 6.dp, end = 6.dp), taille = 12.sp,
                )
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                    // texte complet dans le presse-papiers : plus simple qu'une capture d'écran pour le transmettre
                    TextButton(onClick = {
                        copier("PodNotes ${BuildConfig.VERSION_NAME}\n" + Reprise.resume(i) + (i.detail?.let { "\n\nDétail technique :\n$it" } ?: ""))
                    }) { Text("Copier", color = Couleurs.Accent) }
                    TextButton(onClick = {
                        Reprise.oublier(this@AccueilActivity)
                        signal?.invoke()
                    }) { Text("Ignorer", color = Couleurs.Attenue) }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = {
                            Reprise.reprendre(this@AccueilActivity, i)
                            signal?.invoke()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
                    ) { Text("Reprendre") }
                }
            }
        }
    }

    private fun copier(texte: String) {
        val cp = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cp.setPrimaryClip(android.content.ClipData.newPlainText("PodNotes", texte))
        android.widget.Toast.makeText(this, "Texte copié : colle-le dans ton message", android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun envoyerRapport(rapport: String) {
        val envoi = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Rapport de plantage PodNotes")
            .putExtra(Intent.EXTRA_TEXT, rapport)
        startActivity(Intent.createChooser(envoi, "Envoyer le rapport"))
    }

    // ---------------------------------------------------------------- personnes suivies

    /**
     * Tuile temporaire : une personne suivie est apparue dans de nouvelles émissions depuis la dernière
     * ouverture. Elle disparaît dès qu'on l'a regardée ou fermée.
     */
    @Composable
    @NonSkippableComposable
    private fun CartePersonnes() {
        val c = LocalContext.current
        if (!Fonctions.personnes(c)) return
        val l = Personnes.nouvelles(c)
        if (l.isEmpty()) return
        Surface(
            shape = MaterialTheme.shapes.large, color = Couleurs.Surface, border = BorderStroke(1.5.dp, Couleurs.Accent),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        ) {
            Column(Modifier.padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Groups, null, tint = Couleurs.Accent, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (l.size == 1) "Une nouvelle apparition" else "${l.size} nouvelles apparitions",
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                l.take(3).forEach { t ->
                    Text(
                        "${t.personne} — ${t.role}, « ${t.emission} », ${SimpleDateFormat("d MMM", Locale.FRANCE).format(Date(t.date))} : ${t.titre}",
                        fontSize = 12.5.sp, lineHeight = 16.sp, color = Couleurs.Clair, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp, end = 6.dp).fillMaxWidth(),
                    )
                }
                if (l.size > 3) TexteDiscret("et ${l.size - 3} autre(s)", modifier = Modifier.padding(top = 4.dp), taille = 12.sp)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = {
                        Personnes.marquerVues(c)
                        signal?.invoke()
                    }) { Text("Fermer", color = Couleurs.Attenue) }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = {
                            Personnes.marquerVues(c)
                            onglet = 1
                            signal?.invoke()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
                    ) { Text("Voir") }
                }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun OngletPersonnes() {
        val c = LocalContext.current
        val suivies = Personnes.suivies(c)
        var saisie by remember { mutableStateOf("") }
        var oubli by remember { mutableStateOf<String?>(null) }
        if (suivies.isEmpty()) {
            TexteDiscret(
                "Suis une personne pour retrouver toutes les émissions où elle parle ou dont elle est le sujet : " +
                    (if (RadioFrance.disponible()) "Radio France, tes abonnements, et les autres podcasts. " else "tes abonnements et les autres podcasts. ") +
                    "Exemple : Jean-Marc Jancovici.",
                taille = 13.5.sp, couleur = Couleurs.Attenue, modifier = Modifier.padding(bottom = 12.dp),
            )
        }
        val toutes = Personnes.trouvailles(c)
        suivies.forEach { p ->
            val siennes = toutes.filter { it.personne == p.nom }.sortedByDescending { it.date }
            Carte(
                rembourrage = 12.dp, modifier = Modifier.padding(bottom = 8.dp),
                surClic = { startActivity(Intent(this, PersonneActivity::class.java).putExtra(PersonneActivity.NOM, p.nom)) },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = Couleurs.Surface2, modifier = Modifier.size(48.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                p.nom.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() },
                                color = Couleurs.Accent, style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.nom, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val info = siennes.firstOrNull()?.let {
                            "${siennes.size} apparition" + (if (siennes.size > 1) "s" else "") + " · dernière : « ${it.emission} », " +
                                SimpleDateFormat("d MMM", Locale.FRANCE).format(Date(it.date))
                        } ?: "aucune apparition pour l'instant"
                        Text(info, style = MaterialTheme.typography.bodySmall, color = Couleurs.Discret, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { oubli = p.nom }) {
                        Icon(Icons.Rounded.Close, "Ne plus suivre", tint = Couleurs.Rouge, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.OutlinedTextField(
                value = saisie, onValueChange = { saisie = it },
                placeholder = { Text("Prénom et nom") },
                singleLine = true, shape = MaterialTheme.shapes.medium,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = {
                    if (saisie.trim().length >= 3) {
                        Personnes.suivre(c, saisie)
                        saisie = ""
                        chercher()
                    }
                },
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
            ) { Icon(Icons.Rounded.PersonAdd, "Suivre") }
        }
        if (suivies.isNotEmpty()) {
            androidx.compose.material3.OutlinedButton(
                onClick = { chercher() }, enabled = !chercheEnCours,
                shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, Couleurs.Bord2),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(46.dp),
            ) {
                if (chercheEnCours) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Couleurs.Accent)
                    Spacer(Modifier.width(10.dp))
                    Text("Recherche en cours…", color = Couleurs.Clair)
                } else {
                    Icon(Icons.Rounded.Search, null, tint = Couleurs.Accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Chercher maintenant", color = Couleurs.Clair)
                }
            }
            if (!Edition.publique) TexteDiscret(
                "Le serveur cherche aussi chaque matin et te prévient sur Discord.",
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp), taille = 11.5.sp,
            )
        }
        oubli?.let { nom ->
            AlertDialog(
                onDismissRequest = { oubli = null },
                title = { Text("Ne plus suivre $nom ?") },
                text = { Text("Ses apparitions disparaissent de la liste. Les épisodes déjà écoutés ou annotés sont conservés.") },
                confirmButton = {
                    TextButton(onClick = {
                        Personnes.oublier(c, nom)
                        oubli = null
                        signal?.invoke()
                    }) { Text("Ne plus suivre", color = Couleurs.Rouge) }
                },
                dismissButton = { TextButton(onClick = { oubli = null }) { Text("Annuler") } },
                containerColor = Couleurs.Surface2,
            )
        }
    }

    /** Recherche complète (serveur + téléphone) des personnes suivies ; réseau, en fond. */
    private fun chercher() {
        if (chercheEnCours) return
        chercheEnCours = true
        signal?.invoke()
        Thread {
            runCatching { Personnes.rafraichir(this, local = true) }
            chercheEnCours = false
            runOnUiThread { signal?.invoke() }
        }.start()
    }

    // ---------------------------------------------------------------- nettoyage

    /** Proposé une fois par semaine au plus, jamais fait sans confirmation. */
    @Composable
    @NonSkippableComposable
    private fun CarteNettoyage() {
        val c = LocalContext.current
        val l = nettoyage
        if (l.isEmpty()) return
        val total = l.sumOf { it.octets }
        Surface(
            shape = MaterialTheme.shapes.large, color = Couleurs.Surface, border = BorderStroke(1.dp, Couleurs.Bord2),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        ) {
            Column(Modifier.padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CleaningServices, null, tint = Couleurs.Accent, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Libérer ${Modeles.taille(total)} ?", style = MaterialTheme.typography.titleSmall)
                }
                TexteDiscret(
                    "${l.size} épisode(s) terminé(s) depuis plus de ${Nettoyage.delai(c)} jours. Les MP3 partent ; " +
                        "remarques, voix et transcriptions restent. Pour réécouter, l'épisode se retélécharge.",
                    modifier = Modifier.padding(top = 6.dp, end = 6.dp), taille = 12.5.sp, couleur = Couleurs.Attenue,
                )
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = {
                        Nettoyage.propose(c)
                        nettoyage = emptyList()
                    }) { Text("Plus tard", color = Couleurs.Attenue) }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = {
                            val libere = Nettoyage.supprimer(c, l)
                            Nettoyage.propose(c)
                            nettoyage = emptyList()
                            android.widget.Toast.makeText(c, "${Modeles.taille(libere)} libérés", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
                    ) { Text("Supprimer les MP3") }
                }
            }
        }
    }

    // ---------------------------------------------------------------- reprendre

    @Composable
    @NonSkippableComposable
    private fun CarteReprendre() {
        val c = LocalContext.current
        val h = Historique.liste(c).firstOrNull() ?: return
        val e = Catalogue.trouver(c, h.guid) ?: return
        // écoute terminée : on propose la suite de la même émission
        val suite = if (h.fini) Historique.suivant(c, e) else null
        val cible = suite ?: e
        val sc = Sources.parId(cible.source)
        val pos = Store.position(c, cible.guid)
        val duree = cible.dureeSec * 1000
        val entete = when {
            suite != null -> "À suivre"
            h.fini -> "Dernière écoute · terminée"
            else -> "Reprendre ma dernière écoute"
        }
        val partie = if (sc.parties && cible.partie > 0) " · partie ${cible.partie}" else ""
        val ou = when {
            suite != null -> "après « ${e.titre.take(40)} »"
            h.fini -> "terminé"
            duree > 0 -> "${Store.court(pos)} sur ${Store.court(duree)}"
            else -> Store.court(pos)
        }
        Carte(mise = true, surClic = { ouvrir(cible, false) }, rembourrage = 12.dp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LogoEmission(sc, 56.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Rubrique(entete, couleur = Couleurs.Accent)
                    Text(
                        cible.titre, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                    Text(
                        "${sc.nom}$partie · $ou", style = MaterialTheme.typography.bodySmall, color = Couleurs.Attenue,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
                    )
                    if (suite == null && !h.fini && duree > 0) {
                        LinearProgressIndicator(
                            progress = { (pos.toFloat() / duree).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp),
                            color = Couleurs.Accent, trackColor = Couleurs.Bord2,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                FilledIconButton(
                    onClick = { ouvrir(cible, true) },
                    modifier = Modifier.size(52.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
                ) { Icon(Icons.Rounded.PlayArrow, "Lire", modifier = Modifier.size(30.dp)) }
            }
        }
    }

    // ---------------------------------------------------------------- abonnements

    @Composable
    @NonSkippableComposable
    private fun Abonnements() {
        val c = LocalContext.current
        var retrait by remember { mutableStateOf<Source?>(null) }
        val toutes = Sources.TOUTES
        if (toutes.isEmpty()) {
            TexteDiscret("Aucune émission. Ajoute un flux RSS ou réactive une émission dans les réglages.", taille = 14.sp, couleur = Couleurs.Attenue)
            if (Edition.publique) Suggestions()
            BoutonRecherche()
            return
        }
        ColonneReordonnable(
            elements = toutes,
            cle = { it.id },
            surDepot = { depart, arrivee ->
                Sources.deplacerVers(c, toutes[depart].id, arrivee)
                signal?.invoke()
            },
        ) { s, enGlisse -> CarteEmission(s, enGlisse) { retrait = s } }
        TexteDiscret(
            "Appui long sur une émission puis glisse-la pour changer l'ordre.",
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp), taille = 11.5.sp,
        )
        BoutonRecherche()
        retrait?.let { s ->
            AlertDialog(
                onDismissRequest = { retrait = null },
                title = { Text("Retirer ${s.nom} ?") },
                text = { Text("Elle disparaît de l'accueil. Ses épisodes, remarques et transcriptions sont conservés ; tu pourras la réactiver dans les réglages.") },
                confirmButton = {
                    TextButton(onClick = {
                        Sources.retirer(c, s.id)
                        retrait = null
                        signal?.invoke()
                    }) { Text("Retirer", color = Couleurs.Rouge) }
                },
                dismissButton = { TextButton(onClick = { retrait = null }) { Text("Annuler") } },
                containerColor = Couleurs.Surface2,
            )
        }
    }

    @Composable
    @NonSkippableComposable
    private fun BoutonRecherche() {
        androidx.compose.material3.OutlinedButton(
            onClick = { startActivity(Intent(this, RechercheActivity::class.java)) },
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, Couleurs.Bord2),
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp).height(48.dp),
        ) {
            Icon(Icons.Rounded.Search, null, tint = Couleurs.Accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Trouver d'autres podcasts", color = Couleurs.Clair)
        }
    }

    /** Édition publique, accueil vide : quelques émissions à ajouter d'un geste (rien n'est imposé). */
    @Composable
    @NonSkippableComposable
    private fun Suggestions() {
        val l = Sources.SUGGESTIONS
        if (l.isEmpty()) return
        TexteDiscret("Quelques suggestions pour commencer :", modifier = Modifier.padding(top = 14.dp, bottom = 6.dp), taille = 13.sp)
        for (s in l) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.nom, style = MaterialTheme.typography.bodyLarge)
                    Text(s.diffuseur, style = MaterialTheme.typography.bodySmall, color = Couleurs.Attenue)
                }
                TextButton(onClick = {
                    Sources.suivre(this@AccueilActivity, s.id)
                    Thread { runCatching { Catalogue.rafraichir(this@AccueilActivity, s) } }.start()
                    signal?.invoke()
                }) { Text("Ajouter", color = Couleurs.Accent) }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun CarteEmission(s: Source, enGlisse: Boolean, surRetrait: () -> Unit) {
        val c = LocalContext.current
        val episodes = Catalogue.episodes(c, s)
        val nouveaux = Nouveautes.nombre(c, s, episodes)
        val charge = synchronized(enCours) { s.id in enCours }
        Carte(
            mise = enGlisse, rembourrage = 12.dp,
            surClic = { startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.SOURCE, s.id)) },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LogoEmission(s, 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.nom, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.diffuseur, style = MaterialTheme.typography.bodySmall, color = Couleurs.Attenue, maxLines = 1)
                    val dernier = episodes.maxOfOrNull { it.date }
                    val info = when {
                        episodes.isEmpty() && charge -> "chargement des épisodes…"
                        episodes.isEmpty() -> "pas encore chargée"
                        else -> "${episodes.size} épisode" + (if (episodes.size > 1) "s" else "") +
                            " · dernier le " + SimpleDateFormat("d MMM", Locale.FRANCE).format(Date(dernier ?: 0))
                    }
                    Text(info, style = MaterialTheme.typography.bodySmall, color = Couleurs.Discret, modifier = Modifier.padding(top = 3.dp))
                }
                if (charge) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Couleurs.Accent)
                    Spacer(Modifier.width(6.dp))
                }
                if (nouveaux > 0) {
                    Badge(nouveaux.toString())
                    Spacer(Modifier.width(2.dp))
                }
                if (enGlisse) {
                    Icon(Icons.Rounded.DragIndicator, null, tint = Couleurs.Accent, modifier = Modifier.padding(8.dp))
                } else {
                    IconButton(onClick = surRetrait) {
                        Icon(Icons.Rounded.Close, "Retirer", tint = Couleurs.Rouge, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- historique

    @Composable
    @NonSkippableComposable
    private fun OngletHistorique() {
        val c = LocalContext.current
        val entrees = Historique.liste(c)
        if (entrees.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.History, null, tint = Couleurs.Discret, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(10.dp))
                    TexteDiscret(
                        "Rien pour l'instant. Les épisodes que tu écoutes apparaîtront ici, du plus récent au plus ancien.",
                        taille = 13.5.sp, couleur = Couleurs.Attenue,
                    )
                }
            }
            return
        }
        val parGuid = remember(entrees.size) {
            val m = HashMap<String, Episode>()
            for (s in Sources.PARTOUT) Catalogue.episodes(c, s).forEach { m[it.guid] = it }
            Player.episode?.let { m[it.guid] = it }
            m
        }
        Carte(rembourrage = 0.dp) {
            var premier = true
            for (h in entrees) {
                val e = parGuid[h.guid] ?: continue
                if (!premier) Separateur(Modifier.padding(horizontal = 12.dp))
                premier = false
                LigneHistorique(e, h)
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun LigneHistorique(e: Episode, h: org.agnelli.podnotes.Historique.Entree) {
        val c = LocalContext.current
        val s = Sources.parId(e.source)
        Surface(onClick = { ouvrir(e, false) }, color = androidx.compose.ui.graphics.Color.Transparent) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                LogoEmission(s, 42.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.titre, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val partie = if (s.parties && e.partie > 0) " · partie ${e.partie}" else ""
                    Text(
                        "${s.nom}$partie · ${quand(h.vu)}", style = MaterialTheme.typography.bodySmall, color = Couleurs.Attenue,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
                    )
                    val details = mutableListOf<String>()
                    details.add(if (h.fini) "terminé" else "en cours · ${Store.court(Store.position(c, e.guid))}")
                    val n = Store.notes(c, e.guid).size
                    if (n > 0) details.add("$n remarque" + if (n > 1) "s" else "")
                    if (Transcriptions.existe(c, e.guid)) details.add("texte")
                    Text(
                        details.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                        color = if (h.fini) Couleurs.Discret else Couleurs.Accent, modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlinedIconButton(onClick = { ouvrir(e, true) }, border = BorderStroke(1.dp, Couleurs.Bord2)) {
                    Icon(Icons.Rounded.PlayArrow, "Lire", tint = Couleurs.Accent)
                }
            }
        }
    }

    private fun quand(t: Long): String {
        if (t <= 0) return "écouté avant la 0.5"
        val cal = Calendar.getInstance()
        val auj = cal.get(Calendar.DAY_OF_YEAR) to cal.get(Calendar.YEAR)
        cal.add(Calendar.DAY_OF_YEAR, -1)
        val hier = cal.get(Calendar.DAY_OF_YEAR) to cal.get(Calendar.YEAR)
        cal.timeInMillis = t
        val jour = cal.get(Calendar.DAY_OF_YEAR) to cal.get(Calendar.YEAR)
        val heure = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(t))
        return when (jour) {
            auj -> "aujourd'hui à $heure"
            hier -> "hier à $heure"
            else -> SimpleDateFormat("EEE d MMM", Locale.FRANCE).format(Date(t))
        }
    }
}

/**
 * Nouveautés d'une émission : épisodes publiés depuis la dernière fois qu'on l'a ouverte.
 * Au tout premier chargement, rien n'est « nouveau » : la liste initiale n'est pas une nouveauté.
 */
object Nouveautes {
    private fun prefs(c: Context) = c.getSharedPreferences("nouveautes", Context.MODE_PRIVATE)

    fun nombre(c: Context, s: Source, episodes: List<Episode>): Int {
        if (episodes.isEmpty()) return 0
        val p = prefs(c)
        if (!p.contains(s.id)) {
            p.edit().putLong(s.id, episodes.maxOf { it.date }).apply()
            return 0
        }
        val vu = p.getLong(s.id, 0L)
        return episodes.count { it.date > vu }
    }

    fun marquerVu(c: Context, s: Source, episodes: List<Episode>) {
        val max = episodes.maxOfOrNull { it.date } ?: return
        prefs(c).edit().putLong(s.id, max).apply()
    }
}

/**
 * Historique d'écoute : date de la dernière lecture et fin d'écoute, par épisode.
 * Les épisodes entamés avant la 0.5 (position enregistrée, sans date) viennent en fin de liste.
 */
object Historique {
    data class Entree(val guid: String, val vu: Long, val fini: Boolean)

    private fun prefs(c: Context) = c.getSharedPreferences("historique", Context.MODE_PRIVATE)

    /** Lecture lancée : `fini` si elle reprend déjà dans la pub finale ou les dernières secondes. */
    fun noter(c: Context, guid: String, fini: Boolean = false) {
        prefs(c).edit().putString(guid, JSONObject().put("vu", System.currentTimeMillis()).put("fini", fini).toString()).apply()
    }

    /** Dernière lecture de l'épisode, 0 si inconnue. */
    fun vu(c: Context, guid: String): Long =
        prefs(c).getString(guid, null)?.let { runCatching { JSONObject(it).optLong("vu") }.getOrNull() } ?: 0L

    fun estFini(c: Context, guid: String): Boolean =
        prefs(c).getString(guid, null)?.let { runCatching { JSONObject(it).optBoolean("fini") }.getOrNull() } == true

    fun finir(c: Context, guid: String) {
        prefs(c).edit().putString(guid, JSONObject().put("vu", System.currentTimeMillis()).put("fini", true).toString()).apply()
    }

    fun liste(c: Context): List<Entree> {
        val out = ArrayList<Entree>()
        for ((guid, v) in prefs(c).all) {
            val o = runCatching { JSONObject(v as String) }.getOrNull() ?: continue
            out.add(Entree(guid, o.optLong("vu"), o.optBoolean("fini")))
        }
        val connus = out.map { it.guid }.toHashSet()
        for ((guid, v) in c.getSharedPreferences("positions", Context.MODE_PRIVATE).all) {
            if (guid !in connus && (v as? Int ?: 0) > 0) out.add(Entree(guid, 0L, false))
        }
        return out.sortedByDescending { it.vu }.take(60)
    }

    /** Après un épisode terminé : la partie suivante du même jour, sinon le plus récent pas encore écouté. */
    fun suivant(c: Context, e: Episode): Episode? {
        val src = Sources.parId(e.source)
        val deja = liste(c).map { it.guid }.toHashSet()
        val eps = Catalogue.episodes(c, src).filter { it.guid != e.guid && it.guid !in deja }
        return eps.filter { it.date == e.date && it.partie > e.partie }.minByOrNull { it.partie }
            ?: eps.filter { it.date > e.date }.minByOrNull { it.date }
            ?: eps.maxByOrNull { it.date }
    }
}
