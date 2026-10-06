package org.agnelli.podnotes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.agnelli.podnotes.Consignes
import org.agnelli.podnotes.LectureVocale
import org.agnelli.podnotes.Store

/**
 * Markdown simple (## titres, - puces, **gras**) avec horodatages [12:34] soulignés et cliquables :
 * `surHorodatage` reçoit la position en millisecondes. Sélectionnable par appui long, pour copier
 * (demande du 22/09/2026) : un toucher bref garde son rôle sur les horodatages.
 */
@Composable
fun TexteMarkdown(
    texte: String,
    surHorodatage: (Int) -> Unit,
    modifier: Modifier = Modifier,
    lignesMax: Int = Int.MAX_VALUE,
    taille: Float = 13.5f,
) {
    val annote = remember(texte) { markdownAnnote(texte) }
    androidx.compose.foundation.text.selection.SelectionContainer(modifier) {
        ClickableText(
            text = annote,
            maxLines = lignesMax,
            style = TextStyle(color = Couleurs.Clair, fontSize = taille.sp, lineHeight = (taille * 1.4f).sp),
            onClick = { i ->
                annote.getStringAnnotations("horo", i, i).firstOrNull()?.let { surHorodatage(it.item.toInt() * 1000) }
            },
        )
    }
}

private fun markdownAnnote(md: String): AnnotatedString = buildAnnotatedString {
    val lignes = md.lines()
    lignes.forEachIndexed { n, brut ->
        val l = brut.trimEnd()
        when {
            l.startsWith("#") -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Couleurs.Texte, fontSize = 14.5.sp)) {
                enLigne(l.trimStart('#').trim())
            }
            l.trimStart().startsWith("- ") || l.trimStart().startsWith("* ") -> {
                append("•  ")
                enLigne(l.trimStart().drop(2))
            }
            else -> enLigne(l)
        }
        if (n < lignes.size - 1) append('\n')
    }
}

private fun AnnotatedString.Builder.enLigne(s: String) {
    val motif = Regex("\\*\\*(.+?)\\*\\*|\\[(\\d{1,2}:\\d{2}(?::\\d{2})?)]")
    var i = 0
    for (m in motif.findAll(s)) {
        append(s.substring(i, m.range.first))
        val gras = m.groups[1]
        if (gras != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Couleurs.Texte)) { append(gras.value) }
        } else {
            val h = m.groupValues[2]
            pushStringAnnotation("horo", Consignes.secondes(h).toString())
            withStyle(SpanStyle(color = Couleurs.Accent, fontFamily = FontFamily.Monospace, textDecoration = TextDecoration.Underline)) {
                append(h)
            }
            pop()
        }
        i = m.range.last + 1
    }
    append(s.substring(i))
}

/**
 * Petit lecteur du résumé lu à voix haute : lecture/pause, curseur déplaçable, −30 −15 +15 +30 s.
 * La position est gardée par épisode : on reprend là où on s'était arrêté.
 */
@Composable
fun LecteurResume(guid: String, texte: String, modifier: Modifier = Modifier) {
    val c = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val f: () -> Unit = { version++ }
        LectureVocale.ecouter(f)
        onDispose { LectureVocale.oublier(f) }
    }
    version
    val actif = LectureVocale.guid == guid && LectureVocale.enLecture
    val total = remember(texte) { texte.length / 14f }
    val position = LectureVocale.fraction(c, guid, texte)
    var glisse by remember { mutableStateOf<Float?>(null) }
    var dernier by remember { mutableFloatStateOf(0f) }
    dernier = glisse ?: position

    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledIconButton(
                onClick = { if (actif) LectureVocale.pause() else LectureVocale.lire(c, guid, texte) },
                modifier = Modifier.size(40.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Couleurs.Accent, contentColor = Couleurs.Fond),
            ) { Icon(if (actif) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (actif) "Pause" else "Écouter le résumé") }
            Slider(
                value = dernier,
                onValueChange = { glisse = it },
                onValueChangeFinished = {
                    glisse?.let { LectureVocale.allerA(c, guid, texte, it) }
                    glisse = null
                },
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                colors = SliderDefaults.colors(thumbColor = Couleurs.Accent, activeTrackColor = Couleurs.Accent, inactiveTrackColor = Couleurs.Bord2),
            )
            Text(
                "${Store.court((dernier * total * 1000).toInt())} / ${Store.court((total * 1000).toInt())}",
                fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Couleurs.Attenue,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(-30, -15, 15, 30).forEach { s ->
                TextButton(onClick = { LectureVocale.sauter(c, guid, texte, s) }) {
                    Text(if (s < 0) "−${-s} s" else "+$s s", fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, color = Couleurs.Clair)
                }
            }
        }
    }
}
