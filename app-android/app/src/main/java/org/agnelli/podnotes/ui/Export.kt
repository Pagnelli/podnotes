package org.agnelli.podnotes.ui

import android.app.Activity
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.agnelli.podnotes.Episode
import org.agnelli.podnotes.Exports
import org.agnelli.podnotes.Partie
import org.agnelli.podnotes.Sources

/**
 * Choix de ce qu'on exporte : transcription, résumé, remarques, article — un, plusieurs ou tous.
 * Tout ce qui existe est coché d'office ; les fichiers partent aussi dans Téléchargements/PodNotes.
 */
@Composable
fun DialogueExport(e: Episode, surFermer: () -> Unit) {
    val c = LocalContext.current
    val dispo = remember(e.guid) { Exports.disponibles(c, e) }
    val choix = remember(e.guid) { mutableStateListOf<Partie>().apply { addAll(dispo) } }
    AlertDialog(
        onDismissRequest = surFermer,
        containerColor = Couleurs.Surface2,
        title = { Text("Exporter") },
        text = {
            Column {
                if (dispo.isEmpty()) {
                    TexteDiscret("Rien à exporter pour l'instant : ni remarque, ni transcription, ni résumé.", taille = 13.5.sp, couleur = Couleurs.Attenue)
                }
                Partie.entries.forEach { p ->
                    val present = p in dispo
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = present) { if (p in choix) choix.remove(p) else choix.add(p) }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = p in choix, enabled = present,
                            onCheckedChange = { if (it) choix.add(p) else choix.remove(p) },
                            colors = CheckboxDefaults.colors(checkedColor = Couleurs.Accent, checkmarkColor = Couleurs.Fond),
                        )
                        Column {
                            Text(p.nom, color = if (present) Couleurs.Texte else Couleurs.Discret)
                            if (!present) TexteDiscret("pas encore disponible", taille = 11.sp)
                        }
                    }
                }
                if (Partie.TRANSCRIPTION in choix && Partie.NOTES in choix) {
                    TexteDiscret(
                        "Transcription et remarques cochées ensemble : un seul fichier, remarques insérées à leur place.",
                        modifier = Modifier.padding(top = 8.dp), taille = 11.5.sp,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = choix.isNotEmpty(), onClick = {
                val a = c as Activity
                val fichiers = Exports.fichiers(c, Sources.parId(e.source), e, choix.toSet())
                val copies = Exports.partager(a, fichiers)
                if (copies > 0) Toast.makeText(c, "Copie dans Téléchargements/PodNotes", Toast.LENGTH_SHORT).show()
                surFermer()
            }) { Text("Exporter", color = if (choix.isNotEmpty()) Couleurs.Accent else Couleurs.Discret) }
        },
        dismissButton = { TextButton(onClick = surFermer) { Text("Annuler") } },
    )
}
