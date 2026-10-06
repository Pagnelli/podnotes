package org.agnelli.podnotes.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import org.agnelli.podnotes.Icones
import org.agnelli.podnotes.Source

/** Installe un écran Compose dans le thème PodNotes. */
fun ComponentActivity.ecran(contenu: @Composable () -> Unit) {
    setContent {
        PodNotesTheme {
            Surface(color = Couleurs.Fond, modifier = Modifier.fillMaxWidth()) { contenu() }
        }
    }
}

/**
 * Les données de l'application vivent dans des objets ordinaires (Player, Diarisation…),
 * pas dans des états Compose : ce compteur force la relecture. Il avance à chaque signal
 * reçu et, si `periodeMs` > 0, à intervalle régulier.
 */
class Rafraichisseur {
    var version by mutableIntStateOf(0)
        private set

    fun signaler() {
        version++
    }
}

@Composable
fun rememberRafraichisseur(periodeMs: Long = 0): Rafraichisseur {
    val r = remember { Rafraichisseur() }
    if (periodeMs > 0) {
        LaunchedEffect(periodeMs) {
            while (true) {
                delay(periodeMs)
                r.signaler()
            }
        }
    }
    return r
}

/** Abonne un écouteur le temps que l'écran est affiché. */
@Composable
fun <T> Abonnement(abonner: (T) -> Unit, desabonner: (T) -> Unit, ecouteur: T) {
    DisposableEffect(Unit) {
        abonner(ecouteur)
        onDispose { desabonner(ecouteur) }
    }
}

// ---------------------------------------------------------------- en-têtes

@Composable
fun BarreHaut(
    titre: String,
    sousTitre: String? = null,
    retour: (() -> Unit)? = null,
    gauche: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(start = if (retour != null) 4.dp else 20.dp, end = 10.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (retour != null) {
            IconButton(onClick = retour) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour", tint = Couleurs.Attenue)
            }
        }
        if (gauche != null) {
            gauche()
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                titre,
                style = if (retour == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (sousTitre != null) Text(sousTitre, style = MaterialTheme.typography.bodySmall, color = Couleurs.Attenue, maxLines = 1)
        }
        actions()
    }
}

/** Petit titre de rubrique en capitales espacées. */
@Composable
fun Rubrique(texte: String, modifier: Modifier = Modifier, couleur: Color = Couleurs.Discret) {
    Text(texte.uppercase(), style = MaterialTheme.typography.labelSmall, color = couleur, modifier = modifier)
}

// ---------------------------------------------------------------- images et repères

@Composable
fun LogoEmission(source: Source, taille: Dp, modifier: Modifier = Modifier) {
    val c = LocalContext.current
    val bm = remember(source.id) { Icones.image(c, source) }
    val forme = RoundedCornerShape(taille * 0.22f)
    if (bm != null) {
        Image(
            bm.asImageBitmap(), contentDescription = source.nom, contentScale = ContentScale.Crop,
            modifier = modifier.size(taille).clip(forme),
        )
    } else {
        Box(modifier.size(taille).clip(forme).background(Couleurs.Surface2), contentAlignment = Alignment.Center) {
            Text(
                source.nom.take(1), color = Couleurs.Accent, fontWeight = FontWeight.SemiBold,
                fontSize = (taille.value * 0.4f).sp,
            )
        }
    }
}

/** Petit badge « vidéo à retrouver sur YouTube » : rectangle rouge arrondi, triangle de lecture blanc. */
@Composable
fun IconeYoutube(modifier: Modifier = Modifier, hauteur: Dp = 14.dp, actif: Boolean = true) {
    Box(
        modifier.size(hauteur * 1.42f, hauteur).clip(RoundedCornerShape(hauteur * 0.28f))
            .background(if (actif) Couleurs.Youtube else Couleurs.Bord2),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.PlayArrow, contentDescription = "YouTube",
            tint = if (actif) Color.White else Couleurs.Discret, modifier = Modifier.size(hauteur * 0.85f),
        )
    }
}

/** Petit rectangle de la couleur d'un locuteur : repère commun à la bande, la légende et les remarques. */
@Composable
fun Pastille(couleur: Color, modifier: Modifier = Modifier, largeur: Dp = 12.dp, hauteur: Dp = 16.dp) {
    Box(modifier.size(largeur, hauteur).clip(RoundedCornerShape(3.dp)).background(couleur))
}

@Composable
fun Badge(texte: String, fond: Color = Couleurs.Accent, encre: Color = Couleurs.Fond) {
    Box(
        Modifier.clip(CircleShape).background(fond).padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(texte, color = encre, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}

// ---------------------------------------------------------------- cartes

/** Carte de base : surface légèrement relevée, fin liseré. */
@Composable
fun Carte(
    modifier: Modifier = Modifier,
    mise: Boolean = false,
    surClic: (() -> Unit)? = null,
    rembourrage: Dp = 16.dp,
    contenu: @Composable ColumnScope.() -> Unit,
) {
    val forme = MaterialTheme.shapes.large
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = forme,
        color = if (mise) Couleurs.Surface2 else Couleurs.Surface,
        border = BorderStroke(if (mise) 1.5.dp else 1.dp, if (mise) Couleurs.Accent else Couleurs.Bord),
        onClick = surClic ?: {},
        enabled = surClic != null,
    ) {
        Column(Modifier.padding(rembourrage), content = contenu)
    }
}

/**
 * Tuile repliable : un toucher sur l'en-tête replie ou déplie, avec une animation de taille
 * et un chevron qui pivote. `resume` s'affiche sous le titre quand la tuile est repliée.
 */
@Composable
fun Tuile(
    titre: String,
    deplie: Boolean,
    surBascule: () -> Unit,
    modifier: Modifier = Modifier,
    resume: String? = null,
    icone: ImageVector? = null,
    actionEntete: (@Composable () -> Unit)? = null,
    contenu: @Composable ColumnScope.() -> Unit,
) {
    val angle by animateFloatAsState(if (deplie) 180f else 0f, label = "chevron")
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = Couleurs.Surface,
        border = BorderStroke(1.dp, Couleurs.Bord),
    ) {
        Column(Modifier.animateContentSize(spring(stiffness = 500f))) {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = surBascule).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icone != null) {
                    Icon(icone, null, tint = Couleurs.Accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(titre, style = MaterialTheme.typography.titleSmall)
                    if (!deplie && resume != null) {
                        Text(resume, style = MaterialTheme.typography.bodySmall, color = Couleurs.Attenue, modifier = Modifier.padding(top = 2.dp))
                    }
                }
                actionEntete?.invoke()
                Icon(
                    Icons.Rounded.ExpandMore, contentDescription = if (deplie) "Replier" else "Déplier",
                    tint = Couleurs.Accent, modifier = Modifier.size(26.dp).rotate(angle),
                )
            }
            if (deplie) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), content = contenu)
            }
        }
    }
}

/** État replié/déplié mémorisé dans les préférences « sections », comme en 0.4.1. */
class Repli(private val c: Context, private val cle: String, defaut: Boolean) {
    private val prefs = c.getSharedPreferences("sections", Context.MODE_PRIVATE)
    var deplie by mutableStateOf(prefs.getBoolean(cle, defaut))
        private set

    fun basculer() {
        deplie = !deplie
        prefs.edit().putBoolean(cle, deplie).apply()
    }
}

@Composable
fun rememberRepli(cle: String, defaut: Boolean): Repli {
    val c = LocalContext.current
    return remember(cle) { Repli(c, cle, defaut) }
}

// ---------------------------------------------------------------- choix

/** Rangée de choix exclusifs : l'option retenue est pleine, les autres cerclées. */
@Composable
fun Puces(options: List<String>, choisi: Int, surChoix: (Int) -> Unit, modifier: Modifier = Modifier, mono: Boolean = false) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { i, lib ->
            val actif = i == choisi
            Box(
                Modifier.weight(1f).height(42.dp).clip(MaterialTheme.shapes.small)
                    .background(if (actif) Couleurs.Accent else Color.Transparent)
                    .border(1.dp, if (actif) Couleurs.Accent else Couleurs.Bord2, MaterialTheme.shapes.small)
                    .clickable { surChoix(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    lib, color = if (actif) Couleurs.Fond else Couleurs.Clair,
                    fontWeight = if (actif) FontWeight.SemiBold else FontWeight.Normal,
                    fontFamily = if (mono) Mono else null, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun Separateur(modifier: Modifier = Modifier) = HorizontalDivider(modifier, thickness = 1.dp, color = Couleurs.Bord)

@Composable
fun TexteDiscret(texte: String, modifier: Modifier = Modifier, taille: TextUnit = 12.sp, couleur: Color = Couleurs.Discret) {
    Text(texte, modifier = modifier, fontSize = taille, color = couleur, lineHeight = taille * 1.3f)
}

// ---------------------------------------------------------------- glisser-déposer

/**
 * Colonne dont on réordonne les éléments : appui long, on glisse, les autres s'écartent
 * en douceur, et l'élément se pose là où on le lâche. `surDepot(depart, arrivee)`.
 */
@Composable
fun <T> ColonneReordonnable(
    elements: List<T>,
    cle: (T) -> Any,
    surDepot: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    espacement: Dp = 10.dp,
    contenu: @Composable (T, Boolean) -> Unit,
) {
    var glisse by remember { mutableIntStateOf(-1) }
    var decalage by remember { mutableFloatStateOf(0f) }
    var cible by remember { mutableIntStateOf(-1) }
    val hauteurs = remember { mutableStateMapOf<Int, Int>() }
    val haptique = LocalHapticFeedback.current
    val espPx = with(LocalDensity.current) { espacement.toPx() }

    fun calculerCible(): Int {
        if (glisse < 0) return -1
        val h = { k: Int -> (hauteurs[k] ?: 0) + espPx }
        var haut = 0f
        for (k in 0 until glisse) haut += h(k)
        val centre = haut + (hauteurs[glisse] ?: 0) / 2f + decalage
        var acc = 0f
        for (k in elements.indices) {
            val fin = acc + h(k)
            if (centre < fin) return k
            acc = fin
        }
        return elements.size - 1
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(espacement)) {
        elements.forEachIndexed { i, e ->
            key(cle(e)) {
                val pas = (hauteurs[glisse] ?: 0) + espPx
                val vise = when {
                    glisse < 0 || i == glisse -> 0f
                    glisse < cible && i in (glisse + 1)..cible -> -pas
                    glisse > cible && i in cible until glisse -> pas
                    else -> 0f
                }
                val ecart by animateFloatAsState(vise, spring(stiffness = 600f), label = "ecart")
                val enGlisse = i == glisse
                val echelle by animateFloatAsState(if (enGlisse) 1.03f else 1f, label = "echelle")
                Box(
                    Modifier
                        .onSizeChanged { hauteurs[i] = it.height }
                        .zIndex(if (enGlisse) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (enGlisse) decalage else ecart
                            scaleX = echelle
                            scaleY = echelle
                            shadowElevation = if (enGlisse) 24f else 0f
                        }
                        .pointerInput(elements.size, i) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    glisse = i
                                    cible = i
                                    decalage = 0f
                                    haptique.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                onDrag = { change, d ->
                                    change.consume()
                                    decalage += d.y
                                    val t = calculerCible()
                                    if (t != cible) {
                                        cible = t
                                        haptique.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onDragEnd = {
                                    val depart = glisse
                                    val arrivee = cible
                                    glisse = -1
                                    cible = -1
                                    decalage = 0f
                                    if (depart >= 0 && arrivee >= 0 && depart != arrivee) surDepot(depart, arrivee)
                                },
                                onDragCancel = {
                                    glisse = -1
                                    cible = -1
                                    decalage = 0f
                                },
                            )
                        },
                ) {
                    contenu(e, enGlisse)
                }
            }
        }
    }
}
