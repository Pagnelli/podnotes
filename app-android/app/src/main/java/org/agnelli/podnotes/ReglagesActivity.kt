package org.agnelli.podnotes

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonSkippableComposable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.agnelli.podnotes.ui.Carte
import org.agnelli.podnotes.ui.BarreHaut
import org.agnelli.podnotes.ui.ColonneReordonnable
import org.agnelli.podnotes.ui.Couleurs
import org.agnelli.podnotes.ui.LogoEmission
import org.agnelli.podnotes.ui.Mono
import org.agnelli.podnotes.ui.Rafraichisseur
import org.agnelli.podnotes.ui.Separateur
import org.agnelli.podnotes.ui.TexteDiscret
import org.agnelli.podnotes.ui.ecran
import org.agnelli.podnotes.ui.rememberRafraichisseur
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Choisir comment diariser. Trois profils prêts à l'emploi, un réglage fin pour
 * qui veut comparer, et l'historique de ce que chaque choix a coûté sur ce téléphone.
 */
class ReglagesActivity : ComponentActivity() {
    /** Les réglages vivent dans des préférences ordinaires : chaque action relit l'écran par ce compteur. */
    private val rafraichi = Rafraichisseur()

    /** Les lambdas à récepteur (ColumnScope…) masquent `this` : `c` désigne toujours l'activité. */
    private val c: ReglagesActivity get() = this

    // état qui doit survivre au fil d'ajout RSS et aux rappels de téléchargement
    private var adresse by mutableStateOf("")
    private var ajoutEnCours by mutableStateOf(false)
    private var etatAjout by mutableStateOf<Pair<String, Boolean>?>(null)
    private var confirmation by mutableStateOf<Confirmation?>(null)
    private var annonce by mutableStateOf<Annonce?>(null)
    // recherche de mise à jour : en cours, faite au moins une fois, version trouvée
    private var majEnCours by mutableStateOf(false)
    private var majVerifiee by mutableStateOf(false)
    private var majTrouvee by mutableStateOf<MiseAJour.Version?>(null)

    /** Demande de confirmation avant une action irréversible ; `titre` peut manquer. */
    private class Confirmation(val titre: String?, val message: String, val bouton: String, val action: () -> Unit)

    /** Nouvel objet à chaque message, pour qu'un même texte répété s'affiche encore. */
    private class Annonce(val texte: String)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        ecran { EcranReglages() }
    }

    override fun onResume() {
        super.onResume()
        // la dernière touche d'écouteur ou un téléchargement ont pu changer ailleurs
        signaler()
    }

    private fun signaler() = rafraichi.signaler()

    private fun annoncer(texte: String) {
        annonce = Annonce(texte)
    }

    private fun confirmer(titre: String?, message: String, bouton: String, action: () -> Unit) {
        confirmation = Confirmation(titre, message, bouton, action)
    }

    // ---------------------------------------------------------------- écran

    @Composable
    @NonSkippableComposable
    private fun EcranReglages() {
        val annonces = remember { SnackbarHostState() }
        LaunchedEffect(annonce) {
            annonce?.let { annonces.showSnackbar(it.texte, duration = SnackbarDuration.Long) }
        }
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                BarreHaut(titre = "Réglages", retour = { finish() })
                var onglet by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
                val onglets = listOf(
                    "Écoute" to Icons.Rounded.Headphones,
                    "Émissions" to Icons.Rounded.Podcasts,
                    "Calcul" to Icons.Rounded.Tune,
                    "IA" to Icons.Rounded.AutoAwesome,
                    "Stockage" to Icons.Rounded.Storage,
                )
                androidx.compose.material3.TabRow(
                    selectedTabIndex = onglet,
                    containerColor = Couleurs.Fond,
                    contentColor = Couleurs.Texte,
                    divider = { Separateur() },
                    indicator = { pos ->
                        androidx.compose.material3.TabRowDefaults.PrimaryIndicator(
                            with(androidx.compose.material3.TabRowDefaults) { Modifier.tabIndicatorOffset(pos[onglet]) },
                            width = 40.dp, color = Couleurs.Accent,
                        )
                    },
                ) {
                    onglets.forEachIndexed { i, (nom, icone) ->
                        androidx.compose.material3.Tab(
                            selected = onglet == i, onClick = { onglet = i },
                            text = { Text(nom, fontSize = 11.5.sp, maxLines = 1) },
                            icon = { Icon(icone, null, modifier = Modifier.size(20.dp)) },
                            selectedContentColor = Couleurs.Texte, unselectedContentColor = Couleurs.Discret,
                        )
                    }
                }
                // une page par onglet, défilement remis en haut à chaque changement ; toutes les sections arrivent repliées
                androidx.compose.runtime.key(onglet) {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
                    ) {
                        when (onglet) {
                            0 -> {
                                if (Edition.publique) Section("Fonctions", Icons.Rounded.Tune) { FonctionsChoisies() }
                                Section("Tes remarques", Icons.Rounded.Person) { Donneur() }
                                Section("Lecture", Icons.Rounded.PlayCircle) { ReglagesLecture() }
                                Section("Écouteurs", Icons.Rounded.Headphones) { Ecouteurs() }
                            }
                            1 -> {
                                Section("Émissions", Icons.Rounded.Podcasts) { Emissions() }
                                // sans clé compilée (édition publique) : chacun peut saisir la sienne, facultative
                                if (BuildConfig.RADIO_FRANCE.isBlank()) Section("Radio France", Icons.Rounded.Key) { CleRadioFrance() }
                            }
                            2 -> {
                                Section("Économie d'énergie", Icons.Rounded.BatteryChargingFull) { EconomieEnergie() }
                                Section("Diarisation", Icons.Rounded.GraphicEq) { ChoixDiarisation() }
                                Section("Transcription", Icons.Rounded.Subtitles) { ChoixTranscription() }
                                Section("Voix connues", Icons.Rounded.RecordVoiceOver) { VoixMemorisees() }
                                Section("Réglages avancés", Icons.Rounded.Tune) {
                                    Seuil()
                                    Coeurs()
                                }
                                Section("Mesures sur ce téléphone", Icons.Rounded.Speed) { Mesures() }
                            }
                            3 -> Section("Intelligence artificielle", Icons.Rounded.AutoAwesome) { ChoixIA() }
                            else -> {
                                if (Fonctions.partage(c)) Section("Dossier partagé", Icons.Rounded.Cloud) { DossierPartage() }
                                if (Partage.actif(c)) Section("Sauvegarde du téléphone", Icons.Rounded.Cloud) { SauvegardeTelephone() }
                                Section("Stockage", Icons.Rounded.Storage) {
                                    Stockage()
                                    NettoyageMp3()
                                }
                                if (MiseAJour.active()) Section("Application", Icons.Rounded.SystemUpdate) { Application() }
                            }
                        }
                    }
                }
            }
            SnackbarHost(annonces, Modifier.align(Alignment.BottomCenter).padding(16.dp)) {
                Snackbar(it, containerColor = Couleurs.Surface2, contentColor = Couleurs.Texte, shape = MaterialTheme.shapes.small)
            }
            confirmation?.let { Dialogue(it) }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun Dialogue(d: Confirmation) {
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = d.titre?.let { t -> @Composable { Text(t) } },
            text = { Text(d.message) },
            confirmButton = {
                TextButton(onClick = {
                    confirmation = null
                    d.action()
                    signaler()
                }) { Text(d.bouton, color = Couleurs.Rouge) }
            },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Annuler") } },
            containerColor = Couleurs.Surface2,
        )
    }

    // ---------------------------------------------------------------- éléments

    /**
     * Titre de section repliable, chevron qui pivote et contenu animé. Toujours repliée à
     * l'arrivée dans les réglages : trop de réglages dépliés d'un coup, on ne s'y retrouve plus.
     */
    @Composable
    @NonSkippableComposable
    private fun Section(titre: String, icone: ImageVector, contenu: @Composable ColumnScope.() -> Unit) {
        var repliee by remember { mutableStateOf(true) }
        val angle by animateFloatAsState(if (repliee) 0f else 180f, label = "chevron")
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp).clip(MaterialTheme.shapes.small)
                    .clickable { repliee = !repliee }
                    .heightIn(min = 44.dp).padding(start = 2.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icone, null, tint = Couleurs.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    titre.uppercase(Locale.FRANCE), style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.5.sp, color = Couleurs.Attenue, modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.Rounded.ExpandMore, contentDescription = if (repliee) "Déplier" else "Replier",
                    tint = Couleurs.Accent, modifier = Modifier.size(24.dp).rotate(angle),
                )
            }
            Separateur(Modifier.padding(bottom = 10.dp))
            AnimatedVisibility(
                visible = !repliee,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(Modifier.fillMaxWidth(), content = contenu)
            }
        }
    }

    /**
     * Rangée de choix exclusifs, comme `Puces` mais sur deux lignes au besoin :
     * « Piste précédente » ne tient pas en un tiers de largeur sur un petit écran.
     */
    @Composable
    @NonSkippableComposable
    private fun Choix(options: List<String>, choisi: Int, surChoix: (Int) -> Unit, modifier: Modifier = Modifier, mono: Boolean = false) {
        Row(modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { i, lib ->
                val actif = i == choisi
                Box(
                    Modifier.weight(1f).heightIn(min = 42.dp).clip(MaterialTheme.shapes.small)
                        .background(if (actif) Couleurs.Accent else Color.Transparent)
                        .border(1.dp, if (actif) Couleurs.Accent else Couleurs.Bord2, MaterialTheme.shapes.small)
                        .clickable { surChoix(i) }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        lib, color = if (actif) Couleurs.Fond else Couleurs.Clair,
                        fontWeight = if (actif) FontWeight.SemiBold else FontWeight.Normal,
                        fontFamily = if (mono) Mono else null, fontSize = if (mono) 15.sp else 13.sp,
                        textAlign = TextAlign.Center, maxLines = 2, lineHeight = 15.sp,
                    )
                }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun Radio(choisi: Boolean, modifier: Modifier = Modifier) {
        RadioButton(
            selected = choisi, onClick = null, modifier = modifier,
            colors = RadioButtonDefaults.colors(selectedColor = Couleurs.Accent, unselectedColor = Couleurs.Bord2),
        )
    }

    @Composable
    @NonSkippableComposable
    private fun champCouleurs() = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Couleurs.Texte, unfocusedTextColor = Couleurs.Texte,
        focusedContainerColor = Couleurs.Fond, unfocusedContainerColor = Couleurs.Fond,
        focusedBorderColor = Couleurs.Accent, unfocusedBorderColor = Couleurs.Bord2,
        cursorColor = Couleurs.Accent,
        focusedPlaceholderColor = Couleurs.Discret, unfocusedPlaceholderColor = Couleurs.Discret,
        focusedLeadingIconColor = Couleurs.Accent, unfocusedLeadingIconColor = Couleurs.Discret,
    )

    @Composable
    @NonSkippableComposable
    private fun Titre(texte: String, modifier: Modifier = Modifier) {
        Text(texte, fontSize = 14.sp, color = Couleurs.Texte, modifier = modifier)
    }

    @Composable
    @NonSkippableComposable
    private fun Aide(texte: String, modifier: Modifier = Modifier, taille: Float = 12f) {
        TexteDiscret(texte, modifier = modifier, taille = taille.sp)
    }

    /**
     * Téléchargement en cours : pourcentage et barre relus toutes les 500 ms. Quand il se
     * termine (lancé ici ou depuis la lecture), tout l'écran est relu pour afficher l'état installé.
     */
    @Composable
    @NonSkippableComposable
    private fun Progression(fraction: () -> Float, enCours: () -> Boolean, modifier: Modifier = Modifier, petit: Boolean = false) {
        val tic = rememberRafraichisseur(500)
        val v = tic.version
        val f = fraction().coerceIn(0f, 1f)
        LaunchedEffect(v) { if (!enCours()) signaler() }
        val anime by animateFloatAsState(f, label = "telechargement")
        Column(modifier.fillMaxWidth()) {
            Text("Téléchargement · ${(f * 100).toInt()} %", fontSize = if (petit) 11.5.sp else 12.5.sp, color = Couleurs.Accent)
            LinearProgressIndicator(
                progress = { anime },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(if (petit) 5.dp else 6.dp).clip(CircleShape),
                color = Couleurs.Accent, trackColor = Couleurs.Bord2,
            )
        }
    }

    // ---------------------------------------------------------------- tes remarques

    /** Nom du donneur d'ordre : les remarques deviennent « Remarque de Camille » dans le texte exporté. */
    @Composable
    @NonSkippableComposable
    private fun Donneur() {
        // l'état du champ reste local : relire la préférence (rognée) empêcherait de taper une espace
        var nom by remember { mutableStateOf(Reglages.donneurOrdre(c)) }
        Carte {
            Titre("Qui fait les remarques ?")
            OutlinedTextField(
                value = nom,
                onValueChange = {
                    nom = it
                    Reglages.changerDonneurOrdre(c, it)
                },
                placeholder = { Text("Ton prénom (sinon : donneur d'ordre)") },
                leadingIcon = { Icon(Icons.Rounded.Person, null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                shape = MaterialTheme.shapes.small,
                colors = champCouleurs(),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
            // `nom` est lu juste au-dessus : l'aperçu se recalcule à chaque lettre
            Text(
                "Dans le texte : « ${Transcriptions.etiquetteRemarque(c)} »", fontSize = 12.sp, color = Couleurs.Accent,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }

    // ---------------------------------------------------------------- écouteurs

    /** Remarque dictée aux écouteurs : geste, recul, silence de fin, et la dernière touche reçue pour vérifier. */
    @Composable
    @NonSkippableComposable
    private fun Ecouteurs() {
        rafraichi.version
        Aide(
            "Pendant l'écoute, un double appui sur l'écouteur met en pause, une voix dit « J'écoute ta remarque », " +
                "tu parles, et la lecture reprend après « C'est noté ». La remarque est une note vocale, transcrite ensuite.",
            Modifier.padding(bottom = 12.dp), 12.5f,
        )
        Carte(Modifier.padding(bottom = 10.dp)) {
            Titre("Touche qui lance la remarque")
            val geste = Reglages.gesteEcouteurs(c)
            val gestes = listOf("suivante" to "Piste suivante", "precedente" to "Piste précédente", "aucun" to "Désactivé")
            Choix(gestes.map { it.second }, gestes.indexOfFirst { it.first == geste }, { i ->
                Reglages.choisirGeste(c, gestes[i].first)
                signaler()
            })
            Aide(
                (if (Edition.publique) "Sur la plupart des écouteurs, le double appui se règle dans l'application du fabricant (geste « Piste suivante »). "
                else "Écouteurs Huawei : application AI Life › tes écouteurs › Gestes › Double appui › « Piste suivante ». ") +
                    "L'autre touche garde son rôle : suivante avance de 30 s, précédente recule de 15 s.",
                Modifier.padding(top = 6.dp),
            )
            val derniere = MainsLibres.derniereTouche(c)
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (derniere != null) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = Couleurs.Vert, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    if (derniere == null) "Aucune touche d'écouteur reçue pour l'instant. Lance un épisode puis fais le geste pour vérifier."
                    else "Dernière touche reçue : $derniere",
                    fontSize = 12.5.sp, lineHeight = 16.sp, color = if (derniere == null) Couleurs.Attenue else Couleurs.Vert,
                )
            }
        }

        Carte(Modifier.padding(bottom = 10.dp)) {
            Titre("La remarque porte sur")
            val recul = Reglages.reculEcouteurs(c)
            val reculs = listOf(0, 15_000, 30_000, 45_000)
            Choix(reculs.map { v -> if (v == 0) "l'instant" else "−${v / 1000} s" }, reculs.indexOf(recul), { i ->
                Reglages.changerReculEcouteurs(c, reculs[i])
                signaler()
            })
            Aide("On réagit souvent après le passage entendu : le recul avance l'horodatage d'autant.", Modifier.padding(top = 6.dp))
        }

        Carte {
            Titre("Fin de la dictée après un silence de")
            val silence = Reglages.silenceEcouteurs(c)
            val silences = listOf(1_500, 2_000, 3_000)
            Choix(silences.map { v -> if (v == 1_500) "1,5 s" else "${v / 1000} s" }, silences.indexOf(silence), { i ->
                Reglages.changerSilenceEcouteurs(c, silences[i])
                signaler()
            })
            Aide("Un nouveau double appui termine aussi la remarque. Sans parole pendant 8 s, elle est annulée.", Modifier.padding(top = 6.dp))
            Button(
                onClick = {
                    if (Player.episode == null || !Player.estPret) annoncer("Ouvre d'abord un épisode téléchargé")
                    else MainsLibres.demarrer(c)
                },
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.buttonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(44.dp),
            ) {
                Icon(Icons.Rounded.Mic, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Essayer maintenant", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    // ---------------------------------------------------------------- lecture

    /** Sauts de pub et de jingle : c'est la diarisation qui les repère, sans elle rien ne change. */
    @Composable
    @NonSkippableComposable
    private fun ReglagesLecture() {
        rafraichi.version
        Carte(rembourrage = 6.dp) {
            CaseACocher(
                "Démarrer après la pub ou le jingle du début",
                "Actif dès que l'épisode est diarisé : la lecture part après le passage repéré.",
                Reglages.sauterDebut(c),
            ) { Reglages.changerSauterDebut(c, it) }
            Separateur(Modifier.padding(horizontal = 10.dp))
            CaseACocher(
                "Arrêter avant la pub ou le jingle de fin (l'épisode passe à terminé)",
                "Actif dès que l'épisode est diarisé : la lecture s'arrête au début du passage repéré.",
                Reglages.arreterFin(c),
            ) { Reglages.changerArreterFin(c, it) }
        }
    }

    /** Rangée entière touchable : la case seule est une cible trop petite. */
    @Composable
    @NonSkippableComposable
    private fun CaseACocher(titre: String, aide: String, coche: Boolean, changer: (Boolean) -> Unit) {
        val basculer = { v: Boolean ->
            changer(v)
            signaler()
        }
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { basculer(!coche) }
                .padding(end = 8.dp, top = 2.dp, bottom = 6.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Checkbox(
                checked = coche, onCheckedChange = basculer,
                colors = CheckboxDefaults.colors(checkedColor = Couleurs.Accent, uncheckedColor = Couleurs.Bord2, checkmarkColor = Couleurs.Fond),
            )
            Column(Modifier.weight(1f).padding(top = 12.dp)) {
                Titre(titre)
                Aide(aide, Modifier.padding(top = 2.dp))
            }
        }
    }

    // ---------------------------------------------------------------- fonctions (édition publique)

    /** Les grandes fonctions choisies dans l'assistant : une case décochée retire ses écrans, sans rien effacer. */
    @Composable
    @NonSkippableComposable
    private fun FonctionsChoisies() {
        rafraichi.version
        Carte {
            CaseACocher(
                "Séparer les voix et transcrire",
                "Sur le téléphone, sans connexion. Modèles à installer une fois en Wi-Fi : environ 1,1 Go.",
                Fonctions.transcription(c),
            ) { Fonctions.changerTranscription(c, it) }
            CaseACocher(
                "Intelligence artificielle",
                "Résumés, articles, questions sur l'épisode. Réglages dans l'onglet IA.",
                ReglagesIA.active(c),
            ) { ReglagesIA.changerActive(c, it) }
            CaseACocher(
                "Personnes suivies",
                "Retrouver les émissions où une personne parle. Onglet de l'accueil.",
                Fonctions.personnes(c),
            ) { Fonctions.changerPersonnes(c, it) }
            CaseACocher(
                "Dossier partagé",
                "Pour qui a son propre serveur : calculs et voix communs à plusieurs machines. Onglet Stockage.",
                Fonctions.partage(c),
            ) { Fonctions.changerPartage(c, it) }
        }
        Aide("Décocher une fonction la retire des écrans ; tes remarques, textes et voix sont conservés.", Modifier.padding(top = 8.dp))
    }

    /**
     * Clé de l'API ouverte de Radio France, facultative : les émissions de Radio France se trouvent déjà par la
     * recherche ordinaire (flux RSS publics). La clé ajoute les chaînes, les invités de chaque épisode et la
     * recherche des personnes suivies sur Radio France. Chiffrée dans le coffre Android.
     */
    @Composable
    @NonSkippableComposable
    private fun CleRadioFrance() {
        rafraichi.version
        var saisie by remember { mutableStateOf("") }
        Carte {
            Aide(
                "Facultatif. Sans clé, les émissions de Radio France se trouvent par la recherche, comme les autres podcasts. " +
                    "Avec ta propre clé (gratuite), PodNotes ajoute les chaînes, les invités de chaque épisode (utile pour nommer " +
                    "les voix) et la recherche des personnes suivies sur Radio France.",
            )
            if (RadioFrance.cleSaisie()) {
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = Couleurs.Vert, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clé enregistrée", fontSize = 13.5.sp, color = Couleurs.Vert, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        RadioFrance.changerCle(c, "")
                        signaler()
                    }) { Text("Effacer", color = Couleurs.Rouge, fontSize = 13.sp) }
                }
            } else {
                OutlinedTextField(
                    value = saisie,
                    onValueChange = { saisie = it.trim() },
                    placeholder = { Text("ta clé de l'API Radio France") },
                    leadingIcon = { Icon(Icons.Rounded.Key, null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrect = false, imeAction = ImeAction.Done),
                    shape = MaterialTheme.shapes.small,
                    colors = champCouleurs(),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = {
                            RadioFrance.changerCle(c, saisie)
                            saisie = ""
                            annoncer("Clé Radio France enregistrée")
                            signaler()
                        },
                        enabled = saisie.length >= 8,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Couleurs.Bord2),
                    ) { Text("Enregistrer", fontSize = 13.sp, color = Couleurs.Texte) }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = {
                        runCatching {
                            startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://developers.radiofrance.fr/")))
                        }
                    }) { Text("Demander une clé", color = Couleurs.Accent, fontSize = 13.sp) }
                }
            }
        }
    }

    // ---------------------------------------------------------------- émissions

    /** Lecture du flux sur un fil à part : le réseau ne doit pas figer l'écran. */
    private fun ajouterEmission() {
        val url = adresse.trim()
        if (url.isEmpty() || ajoutEnCours) return
        ajoutEnCours = true
        etatAjout = "Lecture du flux…" to false
        Thread {
            val r = runCatching { Sources.ajouter(this, url) }
            runOnUiThread {
                ajoutEnCours = false
                if (isDestroyed) return@runOnUiThread
                r.onSuccess { s ->
                    annoncer("${s.nom} ajoutée : ${Catalogue.episodes(this, s).size} épisodes")
                    adresse = ""
                    etatAjout = null
                    signaler()
                }
                r.onFailure { e -> etatAjout = "Impossible d'ajouter ce flux : ${e.message}" to true }
            }
        }.start()
    }

    /**
     * Émissions : ajout par adresse RSS, liste des actives (appui long : réordonner),
     * retrait avec confirmation, et émissions retirées à réactiver.
     */
    @Composable
    @NonSkippableComposable
    private fun Emissions() {
        rafraichi.version
        Carte(Modifier.padding(bottom = 12.dp)) {
            Titre("Ajouter une émission")
            Aide(
                "Colle l'adresse de son flux RSS : logo, invités et 10 derniers épisodes sont récupérés.",
                Modifier.padding(top = 2.dp, bottom = 8.dp),
            )
            OutlinedTextField(
                value = adresse,
                onValueChange = { adresse = it },
                placeholder = { Text("https://…") },
                leadingIcon = { Icon(Icons.Rounded.RssFeed, null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { ajouterEmission() }),
                shape = MaterialTheme.shapes.small,
                colors = champCouleurs(),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { ajouterEmission() },
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Couleurs.Accent, contentColor = Couleurs.Fond,
                    disabledContainerColor = Couleurs.AccentSombre, disabledContentColor = Couleurs.Accent,
                ),
                enabled = !ajoutEnCours,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(44.dp),
            ) {
                if (ajoutEnCours) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Couleurs.Accent)
                    Spacer(Modifier.width(10.dp))
                }
                Text(if (ajoutEnCours) "Ajout en cours…" else "Ajouter", fontWeight = FontWeight.SemiBold)
            }
            etatAjout?.let { (t, erreur) ->
                Text(t, fontSize = 12.5.sp, lineHeight = 16.sp, color = if (erreur) Couleurs.Rouge else Couleurs.Attenue, modifier = Modifier.padding(top = 6.dp))
            }
            // sans adresse : recherche par nom, thématique ou diffuseur, sur un écran dédié
            androidx.compose.material3.OutlinedButton(
                onClick = { startActivity(android.content.Intent(c, RechercheActivity::class.java)) },
                shape = MaterialTheme.shapes.small,
                border = androidx.compose.foundation.BorderStroke(1.dp, Couleurs.Accent),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Couleurs.Accent),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(44.dp),
            ) {
                Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Rechercher des podcasts", fontWeight = FontWeight.SemiBold)
            }
        }

        Text("Sur l'accueil, dans cet ordre", fontSize = 13.sp, color = Couleurs.Attenue, modifier = Modifier.padding(start = 2.dp, bottom = 6.dp))
        val actives = Sources.TOUTES
        ColonneReordonnable(
            elements = actives,
            cle = { it.id },
            surDepot = { depart, arrivee ->
                Sources.deplacerVers(c, actives[depart].id, arrivee)
                signaler()
            },
            espacement = 8.dp,
        ) { s, enGlisse ->
            Carte(mise = enGlisse, rembourrage = 10.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LogoEmission(s, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.nom, fontSize = 14.sp, color = Couleurs.Texte, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.flux, fontSize = 10.5.sp, fontFamily = Mono, color = Couleurs.Discret, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (enGlisse) {
                        Icon(Icons.Rounded.DragIndicator, null, tint = Couleurs.Accent, modifier = Modifier.padding(12.dp))
                    } else {
                        IconButton(onClick = {
                            confirmer(
                                "Retirer ${s.nom} ?",
                                "Elle disparaît de l'accueil. Ses épisodes, remarques et transcriptions sont conservés ; tu pourras la réactiver ici.",
                                "Retirer",
                            ) { Sources.retirer(c, s.id) }
                        }) { Icon(Icons.Rounded.Close, "Retirer", tint = Couleurs.Rouge, modifier = Modifier.size(20.dp)) }
                    }
                }
            }
        }
        Aide("Appui long sur une émission puis glisse-la pour changer l'ordre.", Modifier.padding(start = 2.dp, top = 8.dp), 11.5f)

        val retirees = Sources.RETIREES
        if (retirees.isNotEmpty()) {
            Text("Émissions retirées", fontSize = 13.sp, color = Couleurs.Attenue, modifier = Modifier.padding(start = 2.dp, top = 18.dp, bottom = 6.dp))
            Carte(rembourrage = 0.dp) {
                retirees.forEachIndexed { i, s ->
                    if (i > 0) Separateur(Modifier.padding(horizontal = 12.dp))
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LogoEmission(s, 28.dp, Modifier.padding(end = 10.dp))
                        Text(s.nom, fontSize = 14.sp, color = Couleurs.Attenue, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            Sources.reactiver(c, s.id)
                            signaler()
                        }) { Text("Réactiver", color = Couleurs.Accent, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- diarisation

    private fun precisionPaire(seg: Modele, emb: Modele): Float? = when {
        emb.id == "emb-titanet-s" -> seg.precision
        seg.id == "seg-pyannote" -> emb.precision
        else -> null
    }

    private fun infosPaire(seg: Modele, emb: Modele): String {
        val morceaux = mutableListOf(Modeles.taille(seg.octets + emb.octets))
        val prec = precisionPaire(seg, emb)
        morceaux.add(if (prec != null) "précision ${Modeles.pourcent(prec)}" else "précision à mesurer")
        return morceaux.joinToString("  ·  ")
    }

    private fun lignePrete(seg: Modele, emb: Modele): String {
        val v = Diarisation.vitesseMesuree(this, seg.id, emb.id)
        return if (v != null) {
            val moyenne = if (v.second > 1) " (moyenne de ${v.second})" else ""
            "%.1f× le temps réel ici".format(Locale.FRANCE, v.first) + moyenne
        } else {
            "vitesse pas encore mesurée sur ce téléphone"
        }
    }

    private fun installer(modeles: List<Modele>) {
        Reseau.confirmerTelechargement(this, "Modèles de diarisation", modeles.sumOf { it.octets }) {
            for (m in modeles) {
                Modeles.telecharger(this, m) { ok ->
                    if (isDestroyed) return@telecharger
                    if (!ok) annoncer("Échec : ${m.nom}")
                    signaler()
                }
            }
            signaler()
        }
        signaler()
    }

    @Composable
    @NonSkippableComposable
    private fun ChoixDiarisation() {
        rafraichi.version
        Aide(
            "Choisis un profil. La précision vient de mesures faites " + (if (Edition.publique) "sur des émissions de référence ; " else "sur le serveur ; ") +
                "la vitesse s'affiche dès que ce téléphone a diarisé une partie avec ces modèles.",
            Modifier.padding(bottom = 12.dp), 12.5f,
        )
        for (p in Modeles.PROFILS) CarteProfil(p)
        CartePerso()

        AnimatedVisibility(
            visible = Reglages.profil(c) == Reglages.PERSO,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column {
                SousSection("Segmentation", "Découpe l'audio en tours de parole")
                Modeles.TOUS.filter { it.type == TypeModele.SEGMENTATION }.forEach { m ->
                    LigneModele(m, Reglages.segPerso(c) == m.id) { Reglages.choisirSeg(c, m.id) }
                }
                SousSection("Empreintes vocales", "Reconnaît quels tours viennent de la même voix")
                Modeles.TOUS.filter { it.type == TypeModele.EMPREINTES }.forEach { m ->
                    LigneModele(m, Reglages.embPerso(c) == m.id) { Reglages.choisirEmb(c, m.id) }
                }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun SousSection(titre: String, aide: String) {
        Text(titre, style = MaterialTheme.typography.titleSmall, color = Couleurs.Texte, modifier = Modifier.padding(top = 16.dp))
        Aide(aide, Modifier.padding(top = 2.dp, bottom = 8.dp))
    }

    @Composable
    @NonSkippableComposable
    private fun EnteteCarte(nom: String, choisi: Boolean, recommande: Boolean) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Radio(choisi)
            Spacer(Modifier.width(12.dp))
            Text(nom, style = MaterialTheme.typography.titleMedium, color = Couleurs.Texte, modifier = Modifier.weight(1f))
            if (recommande) {
                Text(
                    "Recommandé", fontSize = 11.sp, color = Couleurs.Accent,
                    modifier = Modifier.border(1.dp, Couleurs.Accent, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun DetailsPaire(seg: Modele, emb: Modele) {
        Text("${seg.nom} + ${emb.nom}", fontSize = 12.5.sp, color = Couleurs.Clair, modifier = Modifier.padding(top = 6.dp))
        Text(infosPaire(seg, emb), fontSize = 12.sp, fontFamily = Mono, color = Couleurs.Discret, modifier = Modifier.padding(top = 3.dp))
        Text(lignePrete(seg, emb), fontSize = 12.sp, fontFamily = Mono, color = Couleurs.Discret, modifier = Modifier.padding(top = 2.dp))
    }

    @Composable
    @NonSkippableComposable
    private fun CarteProfil(p: Profil) {
        val choisi = Reglages.profil(c) == p.id
        val seg = Modeles.parId(p.seg)
        val emb = Modeles.parId(p.emb)
        Carte(
            mise = choisi,
            surClic = {
                Reglages.choisirProfil(c, p.id)
                signaler()
            },
            modifier = Modifier.padding(bottom = 10.dp).animateContentSize(),
        ) {
            EnteteCarte(p.nom, choisi, p.recommande)
            Column(Modifier.padding(start = 36.dp, top = 6.dp)) {
                Text(p.resume, fontSize = 12.5.sp, lineHeight = 16.sp, color = Couleurs.Attenue)
                DetailsPaire(seg, emb)
                EtatInstallation(listOf(seg, emb))
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun CartePerso() {
        val choisi = Reglages.profil(c) == Reglages.PERSO
        Carte(
            mise = choisi,
            surClic = {
                Reglages.choisirProfil(c, Reglages.PERSO)
                signaler()
            },
            modifier = Modifier.padding(bottom = 4.dp).animateContentSize(),
        ) {
            EnteteCarte("Personnalisé", choisi, false)
            Column(Modifier.padding(start = 36.dp, top = 6.dp)) {
                Text("Choisis toi-même chaque modèle, pour comparer", fontSize = 12.5.sp, color = Couleurs.Attenue)
                if (choisi) DetailsPaire(Modeles.parId(Reglages.segPerso(c)), Modeles.parId(Reglages.embPerso(c)))
            }
        }
    }

    /** Pied de carte : prêt, en téléchargement, ou bouton pour installer. */
    @Composable
    @NonSkippableComposable
    private fun EtatInstallation(modeles: List<Modele>) {
        val manquants = modeles.filter { !Modeles.installe(c, it) }.distinctBy { it.id }
        val enCours = manquants.firstOrNull { Modeles.enTelechargement(it) }
        when {
            manquants.isEmpty() -> Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, null, tint = Couleurs.Vert, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Installé", fontSize = 12.5.sp, color = Couleurs.Vert)
            }
            enCours != null -> Progression(
                { Modeles.progression(enCours) }, { Modeles.enTelechargement(enCours) },
                Modifier.padding(top = 10.dp),
            )
            else -> {
                OutlinedButton(
                    onClick = { installer(manquants) },
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, Couleurs.Accent),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.padding(top = 12.dp).height(40.dp),
                ) {
                    Icon(Icons.Rounded.Download, null, tint = Couleurs.Accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Télécharger ${Modeles.taille(manquants.sumOf { it.octets })}", fontSize = 13.sp, color = Couleurs.Accent)
                }
                manquants.firstNotNullOfOrNull { Modeles.erreur(it) }?.let {
                    Text("Dernier essai échoué : $it", fontSize = 11.5.sp, color = Couleurs.Rouge, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }

    /**
     * Rangée d'un modèle à choisir (Personnalisé ou Transcription) : un toucher le retient
     * et le télécharge s'il manque, un appui long propose de le supprimer.
     */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    @NonSkippableComposable
    private fun LigneChoix(
        nom: String,
        detail: String,
        info: String,
        choisi: Boolean,
        installe: Boolean,
        enCours: Boolean,
        progression: () -> Float,
        telecharge: () -> Boolean,
        surClic: () -> Unit,
        surAppuiLong: () -> Unit,
        detailRouge: Boolean = false,
        erreur: String? = null,
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (choisi) Couleurs.Surface2 else Couleurs.Surface,
            border = BorderStroke(1.dp, if (choisi) Couleurs.Accent else Couleurs.Bord),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().combinedClickable(onClick = surClic, onLongClick = surAppuiLong)
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Radio(choisi)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f).animateContentSize()) {
                    Text(nom, fontSize = 14.5.sp, color = Couleurs.Texte, fontWeight = if (choisi) FontWeight.SemiBold else FontWeight.Normal)
                    Text(
                        detail, fontSize = 12.sp, lineHeight = 16.sp, color = if (detailRouge) Couleurs.Rouge else Couleurs.Attenue,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Text(info, fontSize = 11.5.sp, fontFamily = Mono, color = Couleurs.Discret, modifier = Modifier.padding(top = 4.dp))
                    if (enCours) {
                        Progression(progression, telecharge, Modifier.padding(top = 6.dp), petit = true)
                    } else if (erreur != null) {
                        Text("Dernier essai échoué : $erreur", fontSize = 11.5.sp, color = Couleurs.Rouge, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                Spacer(Modifier.width(8.dp))
                when {
                    installe -> Icon(Icons.Rounded.CheckCircle, "Installé", tint = Couleurs.Vert, modifier = Modifier.size(22.dp))
                    enCours -> Spacer(Modifier.size(22.dp))
                    else -> Icon(Icons.Rounded.Download, "À télécharger", tint = Couleurs.Attenue, modifier = Modifier.size(22.dp))
                }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun LigneModele(m: Modele, choisi: Boolean, choisir: () -> Unit) {
        val installe = Modeles.installe(c, m)
        val enCours = Modeles.enTelechargement(m)
        LigneChoix(
            nom = m.nom,
            detail = m.detail,
            detailRouge = m.deconseille,
            info = Modeles.taille(m.octets) + "  ·  " + (m.precision?.let { "précision ${Modeles.pourcent(it)}" } ?: "précision à mesurer"),
            choisi = choisi, installe = installe, enCours = enCours,
            progression = { Modeles.progression(m) },
            telecharge = { Modeles.enTelechargement(m) },
            surClic = {
                choisir()
                if (!installe && !enCours) installer(listOf(m)) else signaler()
            },
            surAppuiLong = {
                if (installe) {
                    confirmer(m.nom, "Supprimer ce modèle (${Modeles.taille(m.octets)}) ? Il faudra le retélécharger pour s'en servir.", "Supprimer") {
                        Modeles.supprimer(c, m)
                    }
                }
            },
        )
    }

    // ---------------------------------------------------------------- transcription

    @Composable
    @NonSkippableComposable
    private fun ChoixTranscription() {
        rafraichi.version
        val actif = Reglages.transcrire(c)
        val basculer = { v: Boolean ->
            Reglages.changerTranscrire(c, v)
            signaler()
        }
        Carte(surClic = { basculer(!actif) }, rembourrage = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Titre("Transcrire le texte après la diarisation")
                    Text(
                        if (actif) "Le bouton « Voir le texte » apparaît à la fin du calcul" else "Diarisation seule, plus rapide",
                        fontSize = 12.sp, color = Couleurs.Discret, modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = actif, onCheckedChange = basculer,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Couleurs.Fond, checkedTrackColor = Couleurs.Accent, checkedBorderColor = Couleurs.Accent,
                        uncheckedThumbColor = Couleurs.Attenue, uncheckedTrackColor = Couleurs.Surface2, uncheckedBorderColor = Couleurs.Bord2,
                    ),
                )
            }
        }
        Aide(
            "Whisper, sur le téléphone, en français imposé : pour le texte des émissions comme pour tes notes vocales. " +
                "Téléchargé une fois ; il faut compter à peu près la durée de l'émission en calcul.",
            Modifier.padding(top = 10.dp, bottom = 12.dp), 12.5f,
        )
        Modeles.ASR.forEach { LigneAsr(it) }
    }

    @Composable
    @NonSkippableComposable
    private fun LigneAsr(m: ModeleAsr) {
        val installe = Modeles.asrInstalle(c, m)
        val enCours = Modeles.asrEnTelechargement(m)
        LigneChoix(
            nom = m.nom,
            detail = m.detail,
            info = Modeles.taille(m.octets),
            choisi = Reglages.asr(c) == m.id, installe = installe, enCours = enCours,
            erreur = Modeles.asrErreur(m),
            progression = { Modeles.asrProgression(c, m) },
            telecharge = { Modeles.asrEnTelechargement(m) },
            surClic = {
                Reglages.choisirAsr(c, m.id)
                if (!installe && !enCours) {
                    Reseau.confirmerTelechargement(this, m.nom, m.octets) {
                        Modeles.telechargerAsr(c, m) { ok ->
                            if (isDestroyed) return@telechargerAsr
                            if (!ok) annoncer("Échec : ${m.nom}")
                            signaler()
                        }
                        signaler()
                    }
                }
                signaler()
            },
            surAppuiLong = {
                if (installe) confirmer(m.nom, "Supprimer ce modèle (${Modeles.taille(m.octets)}) ?", "Supprimer") { Modeles.supprimerAsr(c, m) }
            },
        )
    }

    // ---------------------------------------------------------------- intelligence artificielle

    /** Carte à interrupteur, comme celle de la transcription : toute la carte bascule. */
    @Composable
    @NonSkippableComposable
    private fun CarteInterrupteur(titre: String, sousTitre: String?, actif: Boolean, modifier: Modifier = Modifier, changer: (Boolean) -> Unit) {
        val basculer = { v: Boolean ->
            changer(v)
            signaler()
        }
        Carte(modifier, surClic = { basculer(!actif) }, rembourrage = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Titre(titre)
                    if (sousTitre != null) {
                        Text(sousTitre, fontSize = 12.sp, lineHeight = 16.sp, color = Couleurs.Discret, modifier = Modifier.padding(top = 2.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = actif, onCheckedChange = basculer,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Couleurs.Fond, checkedTrackColor = Couleurs.Accent, checkedBorderColor = Couleurs.Accent,
                        uncheckedThumbColor = Couleurs.Attenue, uncheckedTrackColor = Couleurs.Surface2, uncheckedBorderColor = Couleurs.Bord2,
                    ),
                )
            }
        }
    }

    /** Facultative : tant qu'elle est éteinte, seuls l'explication et l'interrupteur s'affichent. */
    @Composable
    @NonSkippableComposable
    private fun ChoixIA() {
        rafraichi.version
        // la file de calcul avance hors de l'écran : l'état affiché suit ses signaux
        DisposableEffect(Unit) {
            val suivre = { signaler() }
            IA.ecouter(suivre)
            onDispose { IA.oublier(suivre) }
        }
        Aide(
            "Facultative, désactivée par défaut. Elle rédige à la demande un résumé de l'épisode, propose une réponse " +
                "à chaque remarque et écrit un article en HTML. Il lui faut la transcription de l'épisode.",
            Modifier.padding(bottom = 12.dp), 12.5f,
        )
        val active = ReglagesIA.active(c)
        CarteInterrupteur(
            "Activer l'intelligence artificielle",
            if (active) "Résumé, réponses et articles depuis la page de l'épisode" else "Rien n'est téléchargé ni envoyé",
            active,
        ) { ReglagesIA.changerActive(c, it) }
        AnimatedVisibility(
            visible = active,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column { ReglagesIAActifs() }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun ReglagesIAActifs() {
        rafraichi.version
        EtatIA()
        val choisi = ReglagesIA.fournisseur(c)
        SousSection("Moteur", "Sur le téléphone : gratuit, rien ne sort de l'appareil. En ligne : avec ta propre clé d'API.")
        Carte(rembourrage = 0.dp) {
            Fournisseur.entries.forEachIndexed { i, f ->
                if (i > 0) Separateur(Modifier.padding(horizontal = 12.dp))
                Row(
                    Modifier.fillMaxWidth()
                        .clickable {
                            ReglagesIA.choisirFournisseur(c, f)
                            signaler()
                        }
                        .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Radio(f == choisi)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        f.nom, fontSize = 14.sp, color = if (f == choisi) Couleurs.Texte else Couleurs.Clair,
                        fontWeight = if (f == choisi) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
        if (choisi == Fournisseur.LOCAL) {
            CeTelephone()
            ModelesIA.TOUS.forEach { CarteModeleIA(it) }
        } else {
            CleDistante(choisi)
        }

        SousSection("Réponses aux remarques", "Une réponse appuyée sur la transcription, rangée sous la remarque")
        CarteInterrupteur(
            "Proposer une réponse à chaque nouvelle remarque",
            "Dès que la remarque a son texte, si l'épisode est transcrit",
            ReglagesIA.reponseAuto(c),
        ) { ReglagesIA.changerReponseAuto(c, it) }
        Carte(Modifier.padding(top = 10.dp)) {
            Titre("Longueur des réponses")
            val longueurs = Longueur.entries
            Choix(longueurs.map { it.nom }, longueurs.indexOf(ReglagesIA.longueur(c)), { i ->
                ReglagesIA.choisirLongueur(c, longueurs[i])
                signaler()
            })
        }

        SousSection("Internet", "Des sources extérieures pour compléter ce qui est dit dans l'émission")
        CarteInterrupteur(
            "Compléter avec Wikipédia",
            "Quelques extraits d'articles joints à chaque demande",
            ReglagesIA.wikipedia(c),
        ) { ReglagesIA.changerWikipedia(c, it) }
        Aide(
            "Seul fr.wikipedia.org est consulté pour l'instant. Les textes produits peuvent contenir des erreurs : " +
                "vérifie les citations et les faits. Les passages du podcast sont cités avec leur horodatage et leur " +
                "locuteur, ceux de Wikipédia avec leur adresse.",
            Modifier.padding(top = 10.dp),
        )
    }

    /** Prête ou pas, et ce qui manque ; le calcul en cours quand la file travaille. */
    @Composable
    @NonSkippableComposable
    private fun EtatIA() {
        val prete = ReglagesIA.prete(c)
        val f = ReglagesIA.fournisseur(c)
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (prete) {
                Icon(Icons.Rounded.CheckCircle, null, tint = Couleurs.Vert, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                when {
                    prete -> "Prête · ${ReglagesIA.nomMoteur(c)}"
                    f == Fournisseur.LOCAL -> "Pas encore prête : installe ${ReglagesIA.modele(c).nom} ci-dessous"
                    else -> "Pas encore prête : enregistre ta clé ${f.nom} ci-dessous"
                },
                fontSize = 12.5.sp, lineHeight = 16.sp, color = if (prete) Couleurs.Vert else Couleurs.Accent,
            )
        }
        IA.courant?.let { e ->
            val n = IA.taille()
            Text(
                "Calcul en cours… ${e.tache.libelle} · ${e.etape}  ·  " + if (n > 1) "$n tâches" else "1 tâche",
                fontSize = 12.sp, lineHeight = 16.sp, color = Couleurs.Attenue, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    @Composable
    @NonSkippableComposable
    private fun LigneValeur(nom: String, valeur: String) {
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(nom, fontSize = 13.sp, color = Couleurs.Clair, modifier = Modifier.weight(1f))
            Text(valeur, fontSize = 13.sp, fontFamily = Mono, color = Couleurs.Attenue)
        }
    }

    /** Mémoire et place disponibles : un modèle trop gros pour la RAM ralentit tout le téléphone. */
    @Composable
    @NonSkippableComposable
    private fun CeTelephone() {
        Carte(Modifier.padding(top = 10.dp, bottom = 10.dp)) {
            Titre("Ce téléphone")
            LigneValeur("RAM totale", Modeles.taille(Appareil.ramTotale(c)))
            LigneValeur("RAM libre", Modeles.taille(Appareil.ramLibre(c)))
            LigneValeur("Stockage libre", Modeles.taille(Appareil.stockageLibre(c)))
            Separateur(Modifier.padding(top = 8.dp, bottom = 2.dp))
            LigneValeur("Modèles d'IA", Modeles.taille(ModelesIA.octetsInstalles(c)))
            LigneValeur("Diarisation et transcription", Modeles.taille(Modeles.octetsInstalles(c)))
        }
    }

    /** Plusieurs Go : on ne télécharge jamais sans le bouton, et le choix seul n'installe rien. */
    private fun installerIA(m: ModeleIA) {
        // installer un modèle, c'est aussi le choisir : c'est ce qu'on attend en appuyant sur le bouton
        Reseau.confirmerTelechargement(this, m.nom, m.octets) {
            ReglagesIA.choisirModele(this, m)
            ModelesIA.telecharger(this, m)
            annoncer("Téléchargement de ${m.nom} lancé : il continue même écran éteint, suivi dans les notifications.")
            signaler()
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    @NonSkippableComposable
    private fun CarteModeleIA(m: ModeleIA) {
        // lecture du compteur : la carte se redessine après un choix ou la fin d'un téléchargement
        rafraichi.version
        val choisi = ReglagesIA.modele(c).id == m.id
        val installe = ModelesIA.installe(c, m)
        val enCours = ModelesIA.enTelechargement(c, m)
        val conseille = Appareil.modeleConseille(c).id == m.id
        // marge de 500 Mo : un téléphone plein ne doit pas l'être à cause d'un modèle
        val libre = Appareil.stockageLibre(c)
        val manquePlace = !installe && !enCours && libre < m.octets + 500_000_000L
        val supprimer: () -> Unit = {
            confirmer(m.nom, "Supprimer ce modèle (${Modeles.taille(m.octets)}) ? Il faudra le retélécharger pour s'en servir.", "Supprimer") {
                ModelesIA.supprimer(c, m)
            }
        }
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (choisi) Couleurs.Surface2 else Couleurs.Surface,
            border = BorderStroke(1.dp, if (choisi) Couleurs.Accent else Couleurs.Bord),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .combinedClickable(
                        onClick = {
                            ReglagesIA.choisirModele(c, m)
                            signaler()
                        },
                        onLongClick = { if (installe) supprimer() },
                    )
                    .padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Radio(choisi)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f).animateContentSize()) {
                    Text(m.nom, fontSize = 14.5.sp, color = Couleurs.Texte, fontWeight = if (choisi) FontWeight.SemiBold else FontWeight.Normal)
                    if (conseille) {
                        Text(
                            "Recommandé pour ce téléphone", fontSize = 11.sp, color = Couleurs.Accent,
                            modifier = Modifier.padding(top = 4.dp).border(1.dp, Couleurs.Accent, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    Text(m.detail, fontSize = 12.sp, lineHeight = 16.sp, color = Couleurs.Attenue, modifier = Modifier.padding(top = 4.dp))
                    Text(Modeles.taille(m.octets), fontSize = 11.5.sp, fontFamily = Mono, color = Couleurs.Discret, modifier = Modifier.padding(top = 4.dp))
                    val mesure = ReglagesIA.mesure(c, m)
                    Text(
                        if (mesure != null) "lecture %.0f · écriture %.1f jetons/s ici".format(Locale.FRANCE, mesure.first, mesure.second)
                        else "vitesse pas encore mesurée sur ce téléphone",
                        fontSize = 11.5.sp, fontFamily = Mono, color = Couleurs.Discret, modifier = Modifier.padding(top = 2.dp),
                    )
                    when {
                        installe -> Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = Couleurs.Vert, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Installé", fontSize = 12.5.sp, color = Couleurs.Vert)
                        }
                        enCours -> Column(Modifier.padding(top = 8.dp)) {
                            Progression(
                                { ModelesIA.progression(c, m) }, { ModelesIA.enTelechargement(c, m) }, petit = true,
                            )
                            // relu avec la barre : dit pourquoi rien n'avance (réseau, file d'attente du système)
                            val tic = rememberRafraichisseur(1000)
                            tic.version
                            ModelesIA.attente(c, m)?.let {
                                Text(it, fontSize = 11.5.sp, color = Couleurs.Attenue, modifier = Modifier.padding(top = 4.dp))
                            }
                            TextButton(onClick = {
                                ModelesIA.annuler(c, m)
                                signaler()
                            }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                                Text("Annuler le téléchargement", fontSize = 12.5.sp, color = Couleurs.Discret)
                            }
                        }
                        else -> {
                            OutlinedButton(
                                onClick = { installerIA(m) },
                                enabled = !manquePlace,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, if (manquePlace) Couleurs.Bord2 else Couleurs.Accent),
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                modifier = Modifier.padding(top = 10.dp).height(40.dp),
                            ) {
                                val teinte = if (manquePlace) Couleurs.Discret else Couleurs.Accent
                                Icon(Icons.Rounded.Download, null, tint = teinte, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Installer (${Modeles.taille(m.octets)})", fontSize = 13.sp, color = teinte)
                            }
                            if (manquePlace) {
                                Text(
                                    "Place insuffisante : il faut ${Modeles.taille(m.octets + 500_000_000L)} libres, il en reste ${Modeles.taille(libre)}.",
                                    fontSize = 11.5.sp, lineHeight = 15.sp, color = Couleurs.Rouge, modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                            ModelesIA.erreur(c, m)?.let {
                                Text("Dernier essai échoué : $it", fontSize = 11.5.sp, color = Couleurs.Rouge, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
                if (installe) {
                    IconButton(onClick = supprimer) {
                        Icon(Icons.Rounded.DeleteOutline, "Supprimer", tint = Couleurs.Discret, modifier = Modifier.size(20.dp))
                    }
                } else {
                    Spacer(Modifier.width(8.dp))
                }
            }
        }
    }

    /**
     * Clé et modèle d'un fournisseur en ligne. La clé tapée ne vit que dans le champ, masquée,
     * jusqu'à l'enregistrement ; ensuite seul son aperçu (début…fin) est montré.
     */
    @Composable
    @NonSkippableComposable
    private fun CleDistante(f: Fournisseur) {
        var saisie by remember(f) { mutableStateOf("") }
        // champ vide = modèle par défaut, affiché en indication plutôt qu'en texte à effacer
        var modele by remember(f) { mutableStateOf(ReglagesIA.modeleDistant(c, f).takeIf { it != f.modeleParDefaut } ?: "") }
        val apercu = remember(f, rafraichi.version) { Cles.apercu(c, f) }
        val enregistrer: () -> Unit = {
            if (saisie.isNotBlank()) {
                val ok = runCatching { Cles.ecrire(c, f, saisie) }.isSuccess
                annoncer(if (ok) "Clé ${f.nom} enregistrée" else "Impossible d'enregistrer la clé")
                if (ok) saisie = ""
                signaler()
            }
        }
        Carte(Modifier.padding(top = 10.dp)) {
            Titre("Clé d'API ${f.nom}")
            Text(
                if (apercu != null) "Clé enregistrée : $apercu" else "Aucune clé enregistrée",
                fontSize = 12.5.sp, fontFamily = if (apercu != null) Mono else null,
                color = if (apercu != null) Couleurs.Vert else Couleurs.Attenue, modifier = Modifier.padding(top = 4.dp),
            )
            OutlinedTextField(
                value = saisie,
                onValueChange = { saisie = it },
                placeholder = { Text(if (apercu != null) "Coller une nouvelle clé" else "Colle ta clé ici") },
                leadingIcon = { Icon(Icons.Rounded.Key, null) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(autoCorrect = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { enregistrer() }),
                shape = MaterialTheme.shapes.small,
                colors = champCouleurs(),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = enregistrer,
                    enabled = saisie.isNotBlank(),
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Couleurs.Accent, contentColor = Couleurs.Fond,
                        disabledContainerColor = Couleurs.AccentSombre, disabledContentColor = Couleurs.Discret,
                    ),
                    modifier = Modifier.weight(1f).height(44.dp),
                ) { Text("Enregistrer", fontWeight = FontWeight.SemiBold) }
                OutlinedButton(
                    onClick = {
                        if (apercu == null) saisie = ""
                        else confirmer(null, "Effacer la clé ${f.nom} de ce téléphone ?", "Effacer") { Cles.ecrire(c, f, null) }
                    },
                    enabled = apercu != null || saisie.isNotEmpty(),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, Couleurs.Bord2),
                    modifier = Modifier.weight(1f).height(44.dp),
                ) { Text("Effacer", color = if (apercu != null || saisie.isNotEmpty()) Couleurs.Rouge else Couleurs.Discret) }
            }

            Titre("Modèle", Modifier.padding(top = 16.dp))
            OutlinedTextField(
                value = modele,
                onValueChange = {
                    modele = it
                    ReglagesIA.changerModeleDistant(c, f, it)
                },
                placeholder = { Text(f.modeleParDefaut, fontFamily = Mono) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = Mono),
                keyboardOptions = KeyboardOptions(autoCorrect = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                shape = MaterialTheme.shapes.small,
                colors = champCouleurs(),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Aide("Laisse vide pour ${f.modeleParDefaut}.", Modifier.padding(top = 6.dp))
        }
        Aide(
            "La transcription de l'épisode et tes remarques sont envoyées à ${f.nom} à chaque demande, " +
                "et facturées sur ta clé.",
            Modifier.padding(top = 8.dp), 12.5f,
        )
    }

    // ---------------------------------------------------------------- voix connues

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    @NonSkippableComposable
    private fun VoixMemorisees() {
        rafraichi.version
        Aide(
            "Quand tu nommes un locuteur, sa voix est mémorisée. Aux diarisations suivantes, elle est reconnue " +
                "d'office si la ressemblance dépasse 80 % pour un invité annoncé dans l'épisode, 85 % sinon. " +
                "Chaque voix est liée au modèle d'empreintes qui l'a apprise.",
            Modifier.padding(bottom = 12.dp), 12.5f,
        )
        val l = VoixConnues.toutes(c).sortedWith(compareByDescending<VoixConnue> { it.episodes }.thenBy { it.nom })
        if (l.isEmpty()) {
            Text("Aucune voix mémorisée pour l'instant.", fontSize = 13.sp, color = Couleurs.Attenue)
            return
        }
        Carte(rembourrage = 0.dp) {
            l.forEachIndexed { i, v ->
                if (i > 0) Separateur(Modifier.padding(horizontal = 16.dp))
                Row(
                    Modifier.fillMaxWidth()
                        .combinedClickable(onClick = {}, onLongClick = {
                            confirmer(v.nom, "Oublier cette voix ? Elle ne sera plus reconnue automatiquement ; les noms déjà donnés restent.", "Oublier") {
                                VoixConnues.oublier(c, v.nom)
                            }
                        })
                        .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.RecordVoiceOver, null, tint = Couleurs.Discret, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(v.nom, fontSize = 14.sp, color = Couleurs.Texte)
                        Text(Modeles.parId(v.emb).nom, fontSize = 11.5.sp, color = Couleurs.Discret)
                    }
                    Text(if (v.episodes > 1) "${v.episodes} épisodes" else "1 épisode", fontSize = 12.sp, fontFamily = Mono, color = Couleurs.Attenue)
                }
            }
        }
        Aide("Appui long sur une voix pour l'oublier.", Modifier.padding(start = 2.dp, top = 6.dp), 11.5f)
    }

    // ---------------------------------------------------------------- réglages avancés

    @Composable
    @NonSkippableComposable
    private fun Seuil() {
        // valeur tenue localement pendant le glissement ; la préférence suit à chaque cran
        var seuil by remember { mutableFloatStateOf(Reglages.seuil(c).coerceIn(0.50f, 0.95f)) }
        Carte(Modifier.padding(bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Titre("Seuil de regroupement des voix", Modifier.weight(1f))
                Text("%.2f".format(Locale.FRANCE, seuil), fontSize = 14.sp, fontFamily = Mono, color = Couleurs.Texte)
            }
            Slider(
                value = seuil,
                onValueChange = {
                    // crans de 0,01 comme l'ancienne barre : 45 intervalles entre 0,50 et 0,95
                    seuil = Math.round(it * 100) / 100f
                    Reglages.changerSeuil(c, seuil)
                },
                valueRange = 0.50f..0.95f,
                steps = 44,
                colors = SliderDefaults.colors(
                    thumbColor = Couleurs.Accent, activeTrackColor = Couleurs.Accent, inactiveTrackColor = Couleurs.Bord2,
                    activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
                ),
            )
            Aide(
                "Plus bas : davantage de voix distinctes. Plus haut : les voix proches sont fusionnées. " +
                    "0,80 a donné le meilleur accord " + (if (Edition.publique) "lors des essais." else "sur le serveur."),
            )
            TextButton(
                onClick = {
                    seuil = 0.80f
                    Reglages.changerSeuil(c, 0.80f)
                },
                contentPadding = PaddingValues(horizontal = 0.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) { Text("Revenir à 0,80", fontSize = 12.5.sp, color = Couleurs.Accent) }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun Coeurs() {
        rafraichi.version
        Carte(Modifier.padding(bottom = 10.dp)) {
            Titre("Cœurs de calcul")
            val options = listOf(2, 4, 6, 8)
            Choix(options.map { it.toString() }, options.indexOf(Reglages.coeurs(c)), { i ->
                Reglages.changerCoeurs(c, options[i])
                signaler()
            }, mono = true)
            Aide(
                "Le processeur du téléphone en compte huit. Plus de cœurs va plus vite mais chauffe davantage : " +
                    "c'est l'un des réglages à comparer dans les mesures.",
                Modifier.padding(top = 4.dp),
            )
        }
    }

    // ---------------------------------------------------------------- mesures

    @Composable
    @NonSkippableComposable
    private fun Mesures() {
        rafraichi.version
        val liste = Diarisation.mesures(c)
        if (liste.isEmpty()) {
            Aide(
                "Aucune mesure pour l'instant. Lance une diarisation depuis une partie : " +
                    "chaque étape chronométrée s'inscrira ici.",
                taille = 12.5f,
            )
            return
        }
        val quand = remember { SimpleDateFormat("d MMM HH:mm", Locale.FRANCE) }
        for (m in liste.take(30)) {
            val audio = m.optDouble("duree_audio_s")
            val diar = m.optDouble("diarisation_s")
            val vitesse = if (diar > 0) audio / diar else 0.0
            val bat = m.optInt("batterie_debut") - m.optInt("batterie_fin")
            Carte(Modifier.padding(bottom = 8.dp)) {
                Text(
                    "${quand.format(Date(m.optLong("date")))}  ·  partie ${m.optInt("partie")}  ·  ${m.optString("profil")}",
                    fontSize = 11.5.sp, color = Couleurs.Discret,
                )
                Text(
                    m.optString("titre"), fontSize = 13.5.sp, color = Couleurs.Texte, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp, bottom = 6.dp),
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(Store.court((diar * 1000).toInt()), fontSize = 20.sp, fontFamily = Mono, color = Couleurs.Texte)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "%.1f× le temps réel".format(Locale.FRANCE, vitesse), fontSize = 13.sp, fontFamily = Mono,
                        color = if (vitesse >= 1) Couleurs.Vert else Couleurs.Accent, modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                Text(
                    "audio ${Store.court((audio * 1000).toInt())}  ·  décodage ${Store.court((m.optDouble("decodage_s") * 1000).toInt())}" +
                        "  ·  batterie ${if (bat > 0) "−$bat %" else "stable"}",
                    fontSize = 11.5.sp, fontFamily = Mono, color = Couleurs.Attenue, modifier = Modifier.padding(top = 4.dp),
                )
                Aide(
                    "${m.optInt("voix")} voix  ·  ${m.optInt("pubs")} publicité(s)  ·  " +
                        "${Modeles.parId(m.optString("seg")).nom} + ${Modeles.parId(m.optString("emb")).nom}  ·  " +
                        "seuil ${"%.2f".format(Locale.FRANCE, m.optDouble("seuil"))}  ·  ${m.optInt("coeurs")} cœurs",
                    Modifier.padding(top = 3.dp), 11.5f,
                )
            }
        }
        TextButton(onClick = {
            confirmer(null, "Effacer tout l'historique des mesures ? Les diarisations déjà faites sont conservées.", "Effacer") {
                Diarisation.effacerMesures(c)
            }
        }, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Icon(Icons.Rounded.DeleteOutline, null, tint = Couleurs.Rouge, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Effacer les mesures", fontSize = 13.sp, color = Couleurs.Rouge)
        }
    }

    // ---------------------------------------------------------------- économie d'énergie

    /**
     * Une diarisation dure des dizaines de minutes : bridée par l'économie d'énergie, l'application
     * est coupée écran éteint. L'état est relu au retour des écrans système (onResume signale).
     */
    @Composable
    @NonSkippableComposable
    private fun EconomieEnergie() {
        rafraichi.version
        val libre = Batterie.exemptee(c)
        Carte {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (libre) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber, null,
                    tint = if (libre) Couleurs.Vert else Couleurs.Accent, modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (libre) "PodNotes peut calculer écran éteint" else "Le téléphone peut interrompre les calculs longs",
                    fontSize = 13.5.sp, lineHeight = 18.sp, color = if (libre) Couleurs.Vert else Couleurs.Accent,
                )
            }
            Aide(
                "Diarisation, transcription et IA tournent plusieurs minutes. Sans autorisation, Android " +
                    "peut les arrêter quand l'écran s'éteint.",
                Modifier.padding(top = 6.dp),
            )
            if (!libre) {
                Button(
                    onClick = { Batterie.demanderExemption(c) },
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.buttonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(44.dp),
                ) { Text("Autoriser le fonctionnement en arrière-plan") }
            }
            if (Batterie.estXiaomi()) {
                Separateur(Modifier.padding(top = 14.dp, bottom = 10.dp))
                Titre("Sur Xiaomi, deux réglages de plus")
                BoutonSysteme("Économiseur de batterie de l'appli") { Batterie.ouvrirFicheAppli(c) }
                Aide("Dans la fiche de l'application : Économiseur de batterie › choisir Pas de restrictions.", Modifier.padding(top = 4.dp))
                BoutonSysteme("Démarrage automatique") {
                    if (!Batterie.ouvrirDemarrageAuto(c)) {
                        Toast.makeText(c, "Écran introuvable sur ce téléphone : cherche « Démarrage automatique » dans Sécurité", Toast.LENGTH_LONG).show()
                    }
                }
                Aide("Activer PodNotes, pour que les calculs reprennent après une coupure.", Modifier.padding(top = 4.dp))
            }
            // ce qu'Android a noté des derniers arrêts : dit si c'est l'économie d'énergie, la mémoire ou un plantage
            val arrets = Reprise.historique(c)
            if (arrets.isNotEmpty()) {
                Separateur(Modifier.padding(top = 14.dp, bottom = 10.dp))
                Titre("Derniers arrêts de PodNotes")
                arrets.forEach { Text(it, fontSize = 11.5.sp, lineHeight = 15.sp, color = Couleurs.Attenue, modifier = Modifier.padding(top = 4.dp)) }
                TextButton(onClick = {
                    val cp = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cp.setPrimaryClip(android.content.ClipData.newPlainText("PodNotes", "PodNotes ${BuildConfig.VERSION_NAME} · derniers arrêts\n" + arrets.joinToString("\n")))
                    Toast.makeText(c, "Liste copiée : colle-la dans ton message", Toast.LENGTH_SHORT).show()
                }) { Text("Copier la liste", color = Couleurs.Accent) }
            }
        }
    }

    @Composable
    @NonSkippableComposable
    private fun BoutonSysteme(texte: String, action: () -> Unit) {
        OutlinedButton(
            onClick = action,
            shape = MaterialTheme.shapes.small,
            border = BorderStroke(1.dp, Couleurs.Accent),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Couleurs.Accent),
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(44.dp),
        ) { Text(texte) }
    }

    // ---------------------------------------------------------------- application

    /** Version installée et recherche manuelle d'une mise à jour, sans attendre les 6 heures. */
    @Composable
    @NonSkippableComposable
    private fun Application() {
        rafraichi.version
        val trouvee = majTrouvee ?: MiseAJour.disponible(c)
        Carte {
            LigneValeur("Version installée", BuildConfig.VERSION_NAME)
            OutlinedButton(
                onClick = {
                    majEnCours = true
                    Thread {
                        val v = runCatching { MiseAJour.verifier(c, forcer = true) }.getOrNull()
                        runOnUiThread {
                            majTrouvee = v
                            majVerifiee = true
                            majEnCours = false
                        }
                    }.start()
                },
                enabled = !majEnCours,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, if (majEnCours) Couleurs.Bord2 else Couleurs.Accent),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Couleurs.Accent),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(44.dp),
            ) {
                if (majEnCours) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Couleurs.Accent)
                    Spacer(Modifier.width(10.dp))
                }
                Text("Rechercher une mise à jour")
            }
            when {
                trouvee != null -> {
                    Text(
                        "Version ${trouvee.nom} disponible" + (if (trouvee.octets > 0) " · ${Modeles.taille(trouvee.octets)}" else ""),
                        fontSize = 13.5.sp, color = Couleurs.Accent, modifier = Modifier.padding(top = 12.dp),
                    )
                    Button(
                        onClick = { MiseAJour.telecharger(c, trouvee) },
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(44.dp),
                    ) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Télécharger")
                    }
                    Aide(
                        "Le téléchargement s'ouvre dans le navigateur ; ouvre ensuite le fichier pour l'installer par-dessus : tes données sont conservées.",
                        Modifier.padding(top = 6.dp),
                    )
                }
                majVerifiee && !majEnCours -> Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = Couleurs.Vert, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("À jour", fontSize = 13.5.sp, color = Couleurs.Vert)
                }
            }
        }
    }

    // ---------------------------------------------------------------- stockage

    /** Taille de chaque modèle installé, puis le total. */
    /**
     * Le dossier « podnotes » du NAS, commun au PC et au serveur. Tant que l'adresse est vide, PodNotes
     * fonctionne comme avant : MP3 pris dans le flux RSS, calcul sur le téléphone, rien n'est envoyé.
     */
    @Composable
    @NonSkippableComposable
    private fun DossierPartage() {
        var adresse by remember { mutableStateOf(Partage.adresse(c)) }
        var cle by remember { mutableStateOf(Partage.cle(c)) }
        var essai by remember { mutableStateOf<String?>(null) }
        var enCours by remember { mutableStateOf(false) }
        // la clé est chiffrée (1.8) : enregistrée au bouton « Vérifier » et en quittant l'écran, pas à chaque touche
        androidx.compose.runtime.DisposableEffect(Unit) {
            onDispose { if (adresse != Partage.adresse(c) || cle != Partage.cle(c)) Partage.changer(c, adresse, cle) }
        }
        Carte {
            Titre("Adresse du serveur")
            OutlinedTextField(
                value = adresse,
                onValueChange = {
                    adresse = it.trim()
                    essai = null
                },
                placeholder = { Text("https://mon-serveur.exemple") },
                leadingIcon = { Icon(Icons.Rounded.Cloud, null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                shape = MaterialTheme.shapes.small,
                colors = champCouleurs(),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
            Titre("Clé d'accès", Modifier.padding(top = 12.dp))
            OutlinedTextField(
                value = cle,
                onValueChange = {
                    cle = it.trim()
                    essai = null
                },
                placeholder = { Text("la clé d'écriture du dossier") },
                leadingIcon = { Icon(Icons.Rounded.Key, null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrect = false, imeAction = ImeAction.Done),
                shape = MaterialTheme.shapes.small,
                colors = champCouleurs(),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = {
                        Partage.changer(c, adresse, cle)
                        enCours = true
                        essai = null
                        Thread {
                            // la vérification sert aussi de synchronisation : les voix nommées ici montent,
                            // celles du PC et du serveur descendent
                            val r = runCatching {
                                Partage.synchroniserVoix(c)
                                Partage.verifier(c)
                            }
                            runOnUiThread {
                                essai = r.getOrElse { "Échec : ${it.message ?: it.javaClass.simpleName}" }
                                enCours = false
                                signaler()
                            }
                        }.start()
                    },
                    enabled = adresse.isNotBlank() && cle.isNotBlank() && !enCours,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Couleurs.Bord2),
                ) {
                    Text(if (enCours) "Vérification…" else "Vérifier", fontSize = 13.sp, color = Couleurs.Texte)
                }
                essai?.let {
                    Spacer(Modifier.width(12.dp))
                    Text(it, fontSize = 12.sp, lineHeight = 15.sp, color = if (it.startsWith("Échec")) Couleurs.Rouge else Couleurs.Accent)
                }
            }
        }
        if (Partage.actif(c)) {
            CarteInterrupteur(
                "Déposer mes calculs",
                if (Edition.publique) "Les voix, le texte et les noms calculés ici repartent dans le dossier partagé, pour tes autres machines."
                else "Les voix, le texte et les noms calculés ici repartent sur le NAS pour le PC et le serveur.",
                Partage.deposer(c), Modifier.padding(top = 8.dp),
            ) { Partage.changerDepot(c, it) }
            if (Partage.deposer(c)) {
                CarteInterrupteur(
                    "Envoyer aussi les MP3", "Seulement en Wi-Fi, et seulement si le dossier partagé n'a pas déjà l'épisode.",
                    Partage.deposerMp3(c), Modifier.padding(top = 8.dp),
                ) { Partage.changerDepotMp3(c, it) }
            }
        }
        Aide(
            if (Edition.publique) "Facultatif, pour qui a son propre serveur (NAS, PC toujours allumé) : voir le mode d'emploi sur GitHub. " +
                "Vide : chaque épisode est pris dans son flux RSS et calculé ici, rien n'est envoyé. Renseigné : un calcul déjà fait " +
                "sur une autre machine est récupéré au lieu d'être refait, et ce qui est calculé ici y est déposé."
            else "Vide : PodNotes fonctionne comme avant, chaque épisode est pris dans son flux RSS et calculé ici. " +
                "Renseigné : l'épisode vient du NAS quand il y est, un calcul déjà fait sur le PC ou le serveur est " +
                "récupéré au lieu d'être refait, et ce qui est calculé ici y est déposé. Hors de la maison, il faut Tailscale.",
            Modifier.padding(top = 10.dp),
        )
    }

    /**
     * L'état du téléphone part chaque jour sur le serveur (abonnements, personnes suivies, historique, remarques,
     * IA, noms des voix, réglages) : de quoi tout retrouver après une réinitialisation. Jamais de clé ni de MP3.
     */
    @Composable
    @NonSkippableComposable
    private fun SauvegardeTelephone() {
        var etat by remember { mutableStateOf<String?>(null) }
        var enCours by remember { mutableStateOf(false) }
        var confirmer by remember { mutableStateOf<String?>(null) }
        val derniere = Sauvegarde.derniere(c)
        Carte {
            Titre("Sauvegarde sur le serveur")
            Aide(
                if (derniere > 0) "Dernière : " + java.text.SimpleDateFormat("EEEE d MMMM 'à' HH:mm", Locale.FRANCE).format(java.util.Date(derniere))
                else "Pas encore faite : elle part d'elle-même une fois par jour.",
                Modifier.padding(top = 4.dp),
            )
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        enCours = true
                        Thread {
                            val r = runCatching { Sauvegarde.envoyer(c) }
                            runOnUiThread {
                                enCours = false
                                etat = r.fold({ "Sauvegardé (${Modeles.taille(it.toLong())})" }, { "Échec : ${it.message}" })
                                signaler()
                            }
                        }.start()
                    },
                    enabled = !enCours, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, Couleurs.Bord2),
                ) { Text("Sauvegarder maintenant", fontSize = 13.sp, color = Couleurs.Texte) }
                OutlinedButton(
                    onClick = {
                        enCours = true
                        Thread {
                            val r = runCatching { Sauvegarde.apercu(c) }
                            runOnUiThread {
                                enCours = false
                                r.onSuccess { confirmer = it }
                                r.onFailure { etat = "Aucune sauvegarde lisible sur le serveur (${it.message})" }
                            }
                        }.start()
                    },
                    enabled = !enCours, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, Couleurs.Bord2),
                ) { Text("Restaurer…", fontSize = 13.sp, color = Couleurs.Texte) }
            }
            etat?.let { Text(it, fontSize = 12.sp, color = if (it.startsWith("Échec") || it.startsWith("Aucune")) Couleurs.Rouge else Couleurs.Accent, modifier = Modifier.padding(top = 8.dp)) }
        }
        Aide(
            "Part : abonnements, personnes suivies, épisodes terminés et positions, remarques, réponses et articles de l'IA, " +
                "noms et mémoire des voix, réglages. Ne part jamais : les clés d'API, la clé du dossier partagé, les MP3 et les modèles.",
            Modifier.padding(top = 8.dp),
        )
        confirmer?.let { quoi ->
            AlertDialog(
                onDismissRequest = { confirmer = null },
                containerColor = Couleurs.Surface2,
                title = { Text("Restaurer cette sauvegarde ?") },
                text = { Text("$quoi.\n\nL'état du téléphone est remplacé par celui de la sauvegarde, puis PodNotes redémarre.", color = Couleurs.Clair) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmer = null
                        enCours = true
                        Thread {
                            val r = runCatching { Sauvegarde.restaurer(c) }
                            runOnUiThread {
                                enCours = false
                                r.onSuccess {
                                    // tout relire depuis le début : relance propre de l'application
                                    val i = packageManager.getLaunchIntentForPackage(packageName)
                                    i?.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    startActivity(i)
                                    Runtime.getRuntime().exit(0)
                                }
                                r.onFailure { etat = "Échec : ${it.message}" }
                            }
                        }.start()
                    }) { Text("Restaurer", color = Couleurs.Accent) }
                },
                dismissButton = { TextButton(onClick = { confirmer = null }) { Text("Annuler") } },
            )
        }
    }

    /** Proposer de supprimer les MP3 terminés depuis longtemps ; jamais sans confirmation. */
    @Composable
    @NonSkippableComposable
    private fun NettoyageMp3() {
        rafraichi.version
        val delais = listOf(0, 30, 60, 90)
        val actuel = Nettoyage.delai(c)
        Carte(Modifier.padding(top = 12.dp)) {
            Titre("MP3 des épisodes terminés")
            Aide("Proposer de les supprimer après :", Modifier.padding(top = 4.dp))
            Choix(
                listOf("Jamais", "30 jours", "60 jours", "90 jours"), delais.indexOf(actuel).coerceAtLeast(0),
                { i ->
                    Nettoyage.changerDelai(c, delais[i])
                    signaler()
                },
            )
            val l = remember(actuel) { Nettoyage.candidats(c) }
            if (l.isNotEmpty()) {
                val total = l.sumOf { it.octets }
                OutlinedButton(
                    onClick = {
                        val libere = Nettoyage.supprimer(c, l)
                        android.widget.Toast.makeText(c, "${Modeles.taille(libere)} libérés", android.widget.Toast.LENGTH_SHORT).show()
                        signaler()
                    },
                    shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, Couleurs.Bord2), modifier = Modifier.padding(top = 10.dp),
                ) { Text("Supprimer maintenant ${l.size} MP3 (${Modeles.taille(total)})", fontSize = 13.sp, color = Couleurs.Texte) }
            }
        }
        Aide(
            "Remarques, voix, transcription et productions de l'IA restent. Pour réécouter, l'épisode se retélécharge, depuis le serveur de préférence.",
            Modifier.padding(top = 8.dp),
        )
    }

    @Composable
    @NonSkippableComposable
    private fun Stockage() {
        rafraichi.version
        val lignes = mutableListOf<Pair<String, Long>>()
        Modeles.TOUS.filter { Modeles.installe(c, it) }.forEach { lignes.add(Pair(it.nom, Modeles.fichier(c, it).length())) }
        Modeles.ASR.forEach { m ->
            val o = m.fichiers.sumOf { java.io.File(Modeles.dossierAsr(c, m), it).length() }
            val suffixe = if (Modeles.asrInstalle(c, m)) "" else " (incomplet)"
            if (o > 0) lignes.add(Pair(m.nom + suffixe, o))
        }
        ModelesIA.TOUS.filter { ModelesIA.installe(c, it) }.forEach { lignes.add(Pair(it.nom, ModelesIA.fichier(c, it).length())) }
        Carte {
            if (lignes.isEmpty()) Text("Aucun modèle installé.", fontSize = 13.5.sp, color = Couleurs.Attenue)
            lignes.sortedByDescending { it.second }.forEach { (nom, o) ->
                Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(nom, fontSize = 13.5.sp, color = Couleurs.Clair, modifier = Modifier.weight(1f))
                    Text(Modeles.taille(o), fontSize = 13.sp, fontFamily = Mono, color = Couleurs.Attenue)
                }
            }
            if (lignes.isNotEmpty()) {
                Separateur(Modifier.padding(vertical = 6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Total", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Couleurs.Texte, modifier = Modifier.weight(1f))
                    Text(Modeles.taille(Modeles.octetsInstalles(c) + ModelesIA.octetsInstalles(c)), fontSize = 14.sp, fontFamily = Mono, fontWeight = FontWeight.SemiBold, color = Couleurs.Texte)
                }
            }
        }
        Aide(
            "Rangés hors de l'application : ils restent en place quand tu installes une nouvelle version. " +
                "Appui long sur un modèle installé (profil Personnalisé, Transcription ou Intelligence artificielle) pour le supprimer.",
            Modifier.padding(top = 8.dp),
        )
    }
}
