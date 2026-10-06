package org.agnelli.podnotes

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Une remarque de l'auditeur, horodatée dans la référence du fichier audio.
 * decalageMs : recul choisi à la validation (on réagit souvent après le passage).
 * audio : enregistrement WAV d'une note vocale ; etat : transcription en cours ou échouée.
 */
data class Note(
    val id: Long,
    var tMs: Int,
    val type: String,
    var texte: String,
    val creeLe: Long,
    var decalageMs: Int = 0,
    var audio: String? = null,
    var etat: String? = null,
    /** Réponse de l'IA à cette remarque, et son état : "attente", "calcul" ou "erreur:…". */
    var reponse: String? = null,
    var reponseEtat: String? = null,
    /** Séquence à retrouver sur YouTube pour en récupérer la vidéo (case cochée à la prise de note). */
    var youtube: Boolean = false,
)

object Store {
    private const val POSITIONS = "positions"

    const val CONSIGNE =
        "Prends connaissance de ce fichier JSON. Il contient les remarques horodatées d'un auditeur " +
            "sur une émission de podcast. Puis prends connaissance du fichier de même nom en .txt, qui " +
            "représente la transcription diarisée de l'émission. Reconnais tous les intervenants à l'aide " +
            "du champ emission.invites (nom et fonction), de emission.animateur et du résumé " +
            "emission.resume_rss. Récupère l'horodatage correct : les horodatages des notes et de la " +
            "transcription sont exprimés dans la même référence, la position dans le fichier audio " +
            "d'origine, publicités incluses. Remets dans son contexte chaque question ou intervention de " +
            "l'auditeur en fonction de l'endroit où elle se situe dans le texte, puis fais tes réponses à " +
            "l'auditeur en citant qui a dit quoi et à quel moment. Si le fichier .txt n'est pas joint, " +
            "dis-le clairement et appuie-toi uniquement sur le résumé et la liste des invités."

    fun hms(ms: Int): String {
        val s = ms / 1000
        return "%02d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60)
    }

    /** mm:ss, ou h:mm:ss au-delà d'une heure. */
    fun court(ms: Int): String {
        val s = maxOf(0, ms) / 1000
        return if (s >= 3600) hms(ms) else "%02d:%02d".format(s / 60, s % 60)
    }

    fun slug(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .replace(Regex("[^A-Za-z0-9]+"), "-")
        .trim('-').take(90).trim('-')

    fun jourIso(d: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.FRANCE).format(Date(d))

    /** AAAA-MM-JJ-Les-Experts-Titre-de-l-emission : commun au .json et au .txt. */
    fun nomDeBase(src: Source, e: Episode) = "${jourIso(e.date)}-${slug(src.nom)}-${slug(e.titre)}"

    fun nomSur(guid: String) = guid.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80)

    // ---- audio -------------------------------------------------------------

    fun dossierAudio(c: Context): File =
        (c.getExternalFilesDir("audio") ?: File(c.filesDir, "audio")).apply { mkdirs() }

    fun fichierAudio(c: Context, src: Source, e: Episode) = File(dossierAudio(c), nomDeBase(src, e) + ".mp3")

    fun estTelecharge(c: Context, src: Source, e: Episode) = fichierAudio(c, src, e).length() > 0

    fun position(c: Context, guid: String) = c.getSharedPreferences(POSITIONS, Context.MODE_PRIVATE).getInt(guid, 0)

    fun sauverPosition(c: Context, guid: String, ms: Int) {
        c.getSharedPreferences(POSITIONS, Context.MODE_PRIVATE).edit().putInt(guid, ms).apply()
    }

    // ---- flux en cache (démarrage hors ligne) --------------------------------

    private fun fichierFlux(c: Context, src: Source) = File(c.filesDir, "flux-${src.id}.json")
    fun sauverFlux(c: Context, src: Source, json: String) = fichierFlux(c, src).writeText(json)
    fun flux(c: Context, src: Source): String? = fichierFlux(c, src).takeIf { it.exists() }?.readText()
    fun dateFlux(c: Context, src: Source): Long = fichierFlux(c, src).lastModified()

    // ---- notes ---------------------------------------------------------------

    private fun fichierNotes(c: Context, guid: String) =
        File(File(c.filesDir, "notes").apply { mkdirs() }, nomSur(guid) + ".json")

    fun notes(c: Context, guid: String): MutableList<Note> {
        val f = fichierNotes(c, guid)
        if (!f.exists()) return mutableListOf()
        return try {
            val a = JSONArray(f.readText())
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                Note(
                    o.getLong("id"), o.getInt("t_ms"), o.getString("type"), o.getString("texte"), o.optLong("cree_le"),
                    decalageMs = o.optInt("decalage_ms"),
                    audio = if (o.isNull("audio")) null else o.optString("audio").ifEmpty { null },
                    etat = if (o.isNull("etat")) null else o.optString("etat").ifEmpty { null },
                    reponse = if (o.isNull("reponse")) null else o.optString("reponse").ifEmpty { null },
                    reponseEtat = if (o.isNull("reponse_etat")) null else o.optString("reponse_etat").ifEmpty { null },
                    youtube = o.optBoolean("youtube"),
                )
            }.sortedBy { it.tMs }.toMutableList()
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    /** Le format du fichier des remarques, repris tel quel dans l'envoi au serveur. */
    fun notesJson(l: List<Note>): JSONArray {
        val a = JSONArray()
        l.sortedBy { it.tMs }.forEach { n ->
            a.put(
                JSONObject().put("id", n.id).put("t_ms", n.tMs).put("type", n.type)
                    .put("texte", n.texte).put("cree_le", n.creeLe).put("decalage_ms", n.decalageMs)
                    .put("audio", n.audio ?: JSONObject.NULL).put("etat", n.etat ?: JSONObject.NULL)
                    .put("reponse", n.reponse ?: JSONObject.NULL).put("reponse_etat", n.reponseEtat ?: JSONObject.NULL)
                    .put("youtube", n.youtube)
            )
        }
        return a
    }

    /** Tout changement de remarque passe par ici : il part aussi vers le serveur. */
    fun sauverNotes(c: Context, guid: String, l: List<Note>) {
        val f = fichierNotes(c, guid)
        val tmp = File(f.path + ".tmp")
        tmp.writeText(notesJson(l).toString())
        tmp.renameTo(f)
        EnvoiRemarques.signaler(c, guid)
    }

    // ---- export pour l'IA ----------------------------------------------------

    fun exportJson(
        src: Source,
        e: Episode,
        notes: List<Note>,
        diarisation: JSONObject? = null,
        locuteurPendant: ((Int) -> String?)? = null,
    ): String {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.FRANCE)
        val base = nomDeBase(src, e)
        val invites = JSONArray()
        e.invites.forEach { invites.put(JSONObject().put("nom", it.nom).put("fonction", it.fonction)) }
        val emission = JSONObject()
            .put("podcast", src.nom)
            .put("diffuseur", src.diffuseur)
            .put("titre", e.titre)
            .put("titre_rss", e.titreBrut)
            .put("partie", e.partie)
            .put("date", jourIso(e.date))
            .put("duree_sec", e.dureeSec)
            .put("duree_hms", hms(e.dureeSec * 1000))
            .put("animateur", e.animateur ?: JSONObject.NULL)
            .put("invites", invites)
            .put("resume_rss", e.resume)
            .put("url_audio", e.url)
            .put("fichier_transcription", "$base.txt")
            .put("transcription_jointe", false)
        val liste = JSONArray()
        notes.sortedBy { it.tMs }.forEachIndexed { i, n ->
            val o = JSONObject()
                .put("id", i + 1)
                .put("t_sec", n.tMs / 1000)
                .put("t_hms", hms(n.tMs))
                .put("type", n.type)
                .put("texte", n.texte)
            if (n.decalageMs > 0) {
                o.put("recul_sec", n.decalageMs / 1000)
                    .put("note_prise_a_hms", hms(n.tMs + n.decalageMs))
            }
            if (n.youtube) o.put("a_retrouver_sur_youtube", true)
            val qui = locuteurPendant?.invoke(n.tMs)
            if (qui != null) o.put("locuteur_pendant", qui)
            liste.put(o.put("cree_le", iso.format(Date(n.creeLe))))
        }
        val racine = JSONObject()
            .put("instruction_ia", CONSIGNE)
            .put("emission", emission)
            .put(
                "application",
                JSONObject().put("nom", "PodNotes").put("version", BuildConfig.VERSION_NAME).put("exporte_le", iso.format(Date()))
            )
            .put("notes", liste)
        if (diarisation != null) racine.put("diarisation", diarisation)
        return racine.toString(2).replace("\\/", "/")
    }

    /**
     * Un seul fichier pour l'IA. Avec transcription : le .txt (texte, intervenants et remarques
     * insérées à leur place). Sans transcription : le .json des remarques, comme avant.
     */
    fun ecrireExport(c: Context, src: Source, e: Episode, notes: List<Note>): File {
        val dir = File(c.cacheDir, "export").apply { mkdirs() }
        val r = Diarisation.charger(c, e.guid)
        val t = Transcriptions.charger(c, e.guid)
        if (r != null && t != null) {
            return File(dir, nomDeBase(src, e) + ".txt").apply { writeText(Transcriptions.texteExport(c, src, e, r, t, notes)) }
        }
        val noms = Noms.lire(c, e.guid)
        val diar = r?.let { Diarisation.pourExport(it, noms) }
        val pendant: ((Int) -> String?)? = r?.let { res -> { t: Int -> res.locA(t)?.let { res.idExport(it, noms) } } }
        return File(dir, nomDeBase(src, e) + ".json").apply { writeText(exportJson(src, e, notes, diar, pendant)) }
    }

    /** Copie visible depuis n'importe quel gestionnaire de fichiers : Téléchargements/PodNotes. */
    fun copierDansTelechargements(c: Context, f: File): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val cr = c.contentResolver
        val coll = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val rel = "Download/PodNotes/"
        try {
            cr.query(
                coll, arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?",
                arrayOf(f.name, rel), null
            )?.use { cur ->
                while (cur.moveToNext()) cr.delete(ContentUris.withAppendedId(coll, cur.getLong(0)), null, null)
            }
        } catch (e: Exception) {
            // une ancienne copie impossible à remplacer : on en écrira une nouvelle à côté
        }
        return try {
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
                put(MediaStore.MediaColumns.MIME_TYPE, Exports.type(f))
                put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
            }
            val uri = cr.insert(coll, v) ?: return false
            cr.openOutputStream(uri)?.use { it.write(f.readBytes()) }
            true
        } catch (e: Exception) {
            false
        }
    }
}
