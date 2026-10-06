package org.agnelli.podnotes

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ce que l'on peut exporter pour un épisode, séparément ou ensemble. */
enum class Partie(val id: String, val nom: String) {
    TRANSCRIPTION("transcription", "La transcription"),
    RESUME("resume", "Le résumé"),
    NOTES("notes", "Mes remarques"),
    ARTICLE("article", "L'article"),
    CONVERSATION("conversation", "La conversation avec l'IA"),
}

object Exports {
    /** Parties disponibles pour cet épisode : on ne propose pas ce qui n'existe pas. */
    fun disponibles(c: Context, e: Episode): List<Partie> = buildList {
        if (Transcriptions.existe(c, e.guid) && Diarisation.existe(c, e.guid)) add(Partie.TRANSCRIPTION)
        if (Productions.resume(c, e.guid) != null) add(Partie.RESUME)
        if (Store.notes(c, e.guid).isNotEmpty()) add(Partie.NOTES)
        if (Productions.dernierArticle(c, e.guid) != null) add(Partie.ARTICLE)
        if (Productions.conversation(c, e.guid).any { it.reponse != null }) add(Partie.CONVERSATION)
    }

    /**
     * Fichiers à partager. Transcription et remarques cochées ensemble : un seul fichier, remarques
     * insérées à leur place (format pensé pour Claude). Remarques seules : leur propre fichier, réponses de l'IA comprises.
     */
    fun fichiers(c: Context, src: Source, e: Episode, choix: Set<Partie>): List<File> {
        val dir = File(c.cacheDir, "export").apply { mkdirs() }
        val base = Store.nomDeBase(src, e)
        val notes = Store.notes(c, e.guid)
        val out = mutableListOf<File>()
        val r = Diarisation.charger(c, e.guid)
        val t = Transcriptions.charger(c, e.guid)
        if (Partie.TRANSCRIPTION in choix && r != null && t != null) {
            val avecNotes = if (Partie.NOTES in choix) notes else emptyList()
            out.add(File(dir, "$base.txt").apply { writeText(Transcriptions.texteExport(c, src, e, r, t, avecNotes)) })
        }
        if (Partie.NOTES in choix && (Partie.TRANSCRIPTION !in choix || r == null || t == null) && notes.isNotEmpty()) {
            out.add(File(dir, "$base - remarques.txt").apply { writeText(texteNotes(c, src, e, notes, r)) })
        }
        if (Partie.RESUME in choix) {
            Productions.resume(c, e.guid)?.let { res ->
                val quand = SimpleDateFormat("d MMMM yyyy", Locale.FRANCE).format(Date(res.date))
                out.add(
                    File(dir, "$base - résumé.md").apply {
                        writeText("# Résumé · ${e.titre}\n\n${src.nom} · ${Store.jourIso(e.date)}\n\n${res.texte}\n\n---\nRésumé généré le $quand par ${res.moteur} (PodNotes ${BuildConfig.VERSION_NAME}).\n")
                    }
                )
            }
        }
        if (Partie.ARTICLE in choix) {
            TypeArticle.entries.forEach { type ->
                Productions.article(c, e.guid, type)?.let { f -> out.add(f.copyTo(File(dir, "$base - ${type.nom}.html"), overwrite = true)) }
            }
        }
        if (Partie.CONVERSATION in choix) {
            val echanges = Productions.conversation(c, e.guid).filter { it.reponse != null }
            if (echanges.isNotEmpty()) {
                val qui = Reglages.donneurOrdre(c).ifBlank { "Donneur d'ordre" }
                val fmt = SimpleDateFormat("d MMMM yyyy à HH:mm", Locale.FRANCE)
                // format lisible par un autre modèle d'IA : qui demande, qui répond, dans l'ordre
                val texte = buildString {
                    append("# Conversation avec l'IA · ${e.titre}\n\n${src.nom} · ${Store.jourIso(e.date)}\n")
                    append("Réponses produites par PodNotes à partir de la transcription entière de l'émission et des remarques de $qui.\n")
                    echanges.forEach { x ->
                        append("\n## $qui (${fmt.format(Date(x.date))})\n\n${x.question}\n\n## IA\n\n${x.reponse}\n")
                    }
                    append("\n---\nExporté par PodNotes ${BuildConfig.VERSION_NAME}\n")
                }
                out.add(File(dir, "$base - conversation IA.md").apply { writeText(texte) })
            }
        }
        return out
    }

    private fun texteNotes(c: Context, src: Source, e: Episode, notes: List<Note>, r: Resultat?): String {
        val noms = Noms.lire(c, e.guid)
        val qui = Transcriptions.etiquetteRemarque(c)
        val b = StringBuilder()
        b.append("REMARQUES · ${src.nom} · ${e.titre} (${Store.jourIso(e.date)})\n")
        for (n in notes.sortedBy { it.tMs }) {
            b.append("\n[${Store.hms(n.tMs)}] $qui")
            r?.locA(n.tMs)?.let { b.append(" (pendant ${r.libelle(it, noms)})") }
            b.append(" :\n${n.texte.ifBlank { "(transcription en attente)" }}\n")
            n.reponse?.let { b.append("\nRéponse de l'IA :\n$it\n") }
        }
        b.append("\n---\nExporté par PodNotes ${BuildConfig.VERSION_NAME}\n")
        return b.toString()
    }

    /** Copie chaque fichier dans Téléchargements/PodNotes et ouvre le partage Android. */
    fun partager(a: Activity, fichiers: List<File>): Int {
        if (fichiers.isEmpty()) return 0
        val copies = fichiers.count { Store.copierDansTelechargements(a, it) }
        val uris = ArrayList<Uri>(fichiers.map { FileProvider.getUriForFile(a, BuildConfig.APPLICATION_ID + ".files", it) })
        val envoi = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).setType(type(fichiers[0])).putExtra(Intent.EXTRA_STREAM, uris[0]).putExtra(Intent.EXTRA_SUBJECT, fichiers[0].name)
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        envoi.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        a.startActivity(Intent.createChooser(envoi, "Exporter ${fichiers.size} fichier" + if (fichiers.size > 1) "s" else ""))
        return copies
    }

    fun type(f: File) = when {
        f.name.endsWith(".html") -> "text/html"
        f.name.endsWith(".md") -> "text/markdown"
        f.name.endsWith(".json") -> "application/json"
        else -> "text/plain"
    }
}
