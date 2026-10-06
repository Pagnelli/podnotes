package org.agnelli.podnotes

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Un morceau de texte : au plus 15 secondes d'une même intervention, avec son locuteur. */
data class Phrase(val debutMs: Int, val finMs: Int, val loc: Int, val texte: String)

class Transcription(
    val guid: String,
    val date: Long,
    val modele: String,
    val calculS: Float,
    val phrases: List<Phrase>,
)

object Transcriptions {
    private fun fichier(c: Context, guid: String) =
        File(File(c.filesDir, "transcription").apply { mkdirs() }, Store.nomSur(guid) + ".json")

    fun existe(c: Context, guid: String) = fichier(c, guid).exists()

    fun supprimer(c: Context, guid: String) {
        fichier(c, guid).delete()
    }

    fun sauver(c: Context, t: Transcription) {
        val a = JSONArray()
        t.phrases.forEach { a.put(JSONArray().put(it.debutMs).put(it.finMs).put(it.loc).put(it.texte)) }
        val o = JSONObject().put("guid", t.guid).put("date", t.date).put("modele", t.modele)
            .put("calcul_s", t.calculS.toDouble()).put("phrases", a)
        val f = fichier(c, t.guid)
        val tmp = File(f.path + ".tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(f)
    }

    fun charger(c: Context, guid: String): Transcription? {
        val f = fichier(c, guid)
        if (!f.exists()) return null
        return try {
            val o = JSONObject(f.readText())
            val a = o.getJSONArray("phrases")
            Transcription(
                o.getString("guid"), o.getLong("date"), o.optString("modele"), o.optDouble("calcul_s").toFloat(),
                (0 until a.length()).map { i ->
                    val p = a.getJSONArray(i)
                    Phrase(p.getInt(0), p.getInt(1), p.getInt(2), p.getString(3))
                }
            )
        } catch (e: Exception) {
            null
        }
    }

    // ---- calcul -----------------------------------------------------------------

    private class Tour(val debutMs: Int, var finMs: Int, val loc: Int)

    /** Silences et musique : Whisper invente parfois ces formules. */
    private val HALLUCINATIONS = Regex(
        "^(sous-titr|merci d'avoir regardé|abonnez-vous|amara\\.org|\\.+$|…$)", RegexOption.IGNORE_CASE
    )

    /**
     * Tours de parole à transcrire : segments successifs d'une même voix réunis,
     * publicités sautées, chevauchements rognés (sinon un passage serait transcrit deux fois),
     * voix brèves rattachées à la voix qui précède.
     */
    private fun tours(r: Resultat): List<Tour> {
        val rec = r.recurrentes.map { it.loc }.toSet()
        val out = mutableListOf<Tour>()
        for (s in r.segments.sortedBy { it.debutMs }) {
            if (r.pubs.any { s.debutMs < it.finMs && s.finMs > it.debutMs }) continue
            val precedent = out.lastOrNull()
            val debut = if (precedent != null) maxOf(s.debutMs, precedent.finMs) else s.debutMs
            if (s.finMs - debut < 300) continue
            // voix inconnue : brève, c'est un chevauchement rattaché à la voix qui précède ;
            // longue (extrait sonore, reportage), elle garde sa propre étiquette
            val loc = if (s.loc in rec || s.finMs - debut >= 3000) s.loc else precedent?.loc ?: s.loc
            if (precedent != null && precedent.loc == loc && debut - precedent.finMs <= 1500) {
                precedent.finMs = s.finMs
            } else {
                out.add(Tour(debut, s.finMs, loc))
            }
        }
        return out
    }

    /**
     * Whisper boucle parfois : « il répond, il répond, il répond… » seize fois (test du 13/09).
     * Toute suite de 1 à 8 mots répétée trois fois ou plus d'affilée est ramenée à une occurrence :
     * la dernière, qui porte la suite de la phrase (« la dette, la dette, la dette publique »).
     * Logique éprouvée sur six cas avant d'être portée ici.
     */
    fun sansBoucles(texte: String): String {
        val mots = texte.split(' ').filter { it.isNotEmpty() }.toMutableList()
        fun cle(m: String) = m.lowercase(Locale.FRANCE).trim(',', '.', ';', '!', '?', '…')
        var change = true
        while (change) {
            change = false
            loop@ for (n in 1..8) {
                var i = 0
                while (i + 3 * n <= mots.size) {
                    val motif = (0 until n).map { cle(mots[i + it]) }
                    var fin = i + n
                    var reps = 1
                    while (fin + n <= mots.size && (0 until n).all { cle(mots[fin + it]) == motif[it] }) {
                        fin += n
                        reps++
                    }
                    if (reps >= 3) {
                        // boucle coupée en fin de morceau : « il répond, il »
                        var reste = 0
                        while (fin + reste < mots.size && reste < n && cle(mots[fin + reste]) == motif[reste]) reste++
                        if (reste > 0 && fin + reste == mots.size) repeat(reste) { mots.removeAt(fin) }
                        repeat(fin - n - i) { mots.removeAt(i) }
                        change = true
                        break@loop
                    }
                    i++
                }
            }
        }
        return mots.joinToString(" ")
    }

    /** Appelée depuis le service de calcul ; progres(fraction) est appelée au fil de l'eau. */
    // ---- reprise d'une transcription interrompue -------------------------------------------

    private fun fichierPartiel(c: Context, guid: String) =
        File(File(c.filesDir, "transcription").apply { mkdirs() }, Store.nomSur(guid) + ".partiel.json")

    fun supprimerPartiel(c: Context, guid: String) = fichierPartiel(c, guid).delete()

    /** Morceaux déjà transcrits lors d'un calcul interrompu, s'ils portent sur la même diarisation et le même modèle. */
    fun partiel(c: Context, guid: String, cle: String? = null): Pair<Int, List<Phrase>>? = runCatching {
        val o = JSONObject(fichierPartiel(c, guid).readText())
        if (cle != null && o.optString("cle") != cle) return null
        val a = o.getJSONArray("phrases")
        Pair(o.getInt("faits"), (0 until a.length()).map { i ->
            val p = a.getJSONArray(i)
            Phrase(p.getInt(0), p.getInt(1), p.getInt(2), p.getString(3))
        })
    }.getOrNull()

    private fun sauverPartiel(c: Context, guid: String, cle: String, faits: Int, phrases: List<Phrase>) {
        val a = JSONArray()
        phrases.forEach { a.put(JSONArray().put(it.debutMs).put(it.finMs).put(it.loc).put(it.texte)) }
        val f = fichierPartiel(c, guid)
        val tmp = File(f.path + ".tmp")
        tmp.writeText(JSONObject().put("cle", cle).put("faits", faits).put("phrases", a).toString())
        tmp.renameTo(f)
    }

    /**
     * Transcription morceau par morceau. Chaque morceau terminé est enregistré : si le téléphone
     * coupe l'application, le calcul suivant repart du morceau où il s'était arrêté. Un morceau
     * qui échoue est sauté plutôt que d'arrêter tout l'épisode.
     */
    fun calculer(
        c: Context, m: ModeleAsr, coeurs: Int, pcm: FloatArray, r: Resultat, guid: String,
        arret: () -> Boolean = { false }, progres: (Float) -> Unit,
    ): List<Phrase> {
        val cad = Audio.CADENCE
        val morceaux = mutableListOf<Pair<Tour, Pair<Int, Int>>>()
        for (t in tours(r)) {
            val a = (t.debutMs.toLong() * cad / 1000).toInt().coerceIn(0, pcm.size)
            val b = (t.finMs.toLong() * cad / 1000).toInt().coerceIn(a, pcm.size)
            NotesVocales.bornes(pcm, a, b).forEach { morceaux.add(Pair(t, it)) }
        }
        val cle = "${r.date}:${m.id}:${morceaux.size}"
        val reprise = partiel(c, guid, cle)
        val depuis = (reprise?.first ?: 0).coerceIn(0, morceaux.size)
        val phrases = (reprise?.second ?: emptyList()).toMutableList()
        val total = morceaux.sumOf { (it.second.second - it.second.first).toLong() }.coerceAtLeast(1L)
        var fait = morceaux.take(depuis).sumOf { (it.second.second - it.second.first).toLong() }
        if (depuis >= morceaux.size) return phrases
        val rec = Transcripteur.creer(c, m, coeurs)
        var derniereSauvegarde = 0L
        try {
            for (i in depuis until morceaux.size) {
                // Stop : on garde ce qui est fait (le partiel), la reprise repartira d'ici
                if (arret()) {
                    sauverPartiel(c, guid, cle, i, phrases)
                    break
                }
                val (tour, borne) = morceaux[i]
                val (a, b) = borne
                fait += (b - a)
                if (b - a >= cad / 2) {
                    val texte = runCatching {
                        val flux = rec.createStream()
                        try {
                            flux.acceptWaveform(NotesVocales.pourWhisper(pcm, a, b), cad)
                            rec.decode(flux)
                            sansBoucles(rec.getResult(flux).text.replace(Regex("\\s+"), " ").trim())
                        } finally {
                            flux.release()
                        }
                    }.getOrDefault("")
                    if (texte.isNotEmpty() && !HALLUCINATIONS.containsMatchIn(texte)) {
                        phrases.add(Phrase((a.toLong() * 1000 / cad).toInt(), (b.toLong() * 1000 / cad).toInt(), tour.loc, texte))
                    }
                }
                // enregistrement au plus toutes les 10 s : peu d'écritures, au pire 10 s de travail perdu
                val maintenant = android.os.SystemClock.elapsedRealtime()
                if (maintenant - derniereSauvegarde > 10_000 || i == morceaux.size - 1) {
                    sauverPartiel(c, guid, cle, i + 1, phrases)
                    derniereSauvegarde = maintenant
                }
                progres(fait.toFloat() / total)
            }
        } finally {
            rec.release()
        }
        return phrases
    }

    // ---- export pour l'IA -------------------------------------------------------------

    fun donneur(c: Context): String = Reglages.donneurOrdre(c)

    /** « Remarque de Camille », ou « Remarque du donneur d'ordre » si aucun nom n'est réglé. */
    fun etiquetteRemarque(c: Context): String {
        val n = donneur(c)
        return if (n.isBlank()) "Remarque du donneur d'ordre" else "Remarque de $n"
    }

    /**
     * Un seul fichier pour l'IA : consigne, émission, intervenants, puis la transcription
     * horodatée (à chaque changement de voix, et au moins toutes les 30 secondes) avec les
     * remarques insérées à l'endroit exact où elles ont été faites.
     */
    fun texteExport(c: Context, src: Source, e: Episode, r: Resultat, t: Transcription, notes: List<Note>): String {
        val noms = Noms.details(c, e.guid)
        val qui = etiquetteRemarque(c)
        val quiMaj = qui.uppercase(Locale.FRANCE)
        val personne = donneur(c).ifBlank { "le donneur d'ordre" }
        val L = StringBuilder()
        fun ligne(s: String = "") = L.append(s).append('\n')

        ligne("=== INSTRUCTION POUR L'IA ===")
        ligne(
            "Ce fichier contient la transcription d'une émission de podcast, découpée par intervenant, " +
                "avec les remarques de $personne insérées à l'endroit exact où elles ont été faites " +
                "(lignes « $quiMaj »). Reconnais les intervenants à l'aide de la liste des invités et du contexte : " +
                "les noms suivis de (nommé par $personne) sont sûrs, ceux suivis de (voix reconnue) sont très probables, " +
                "les LOCUTEUR_n restent à identifier. Pour chaque remarque, remets-la dans le contexte du passage " +
                "qui la précède, puis réponds à $personne en citant qui a dit quoi et à quel moment. Les horodatages " +
                "sont la position dans le fichier audio d'origine, publicités incluses."
        )
        ligne()
        ligne("=== ÉMISSION ===")
        ligne("Podcast : ${src.nom} (${src.diffuseur})")
        ligne("Titre : ${e.titre}")
        ligne("Date : ${Store.jourIso(e.date)} · durée ${Store.hms((r.dureeAudioS * 1000).toInt())}")
        if (!e.animateur.isNullOrBlank()) ligne("Animateur : ${e.animateur}")
        if (e.invites.isNotEmpty()) {
            ligne("Invités :")
            e.invites.forEach { i ->
                val fonction = if (i.fonction.isNotBlank()) ", ${i.fonction}" else ""
                ligne("  - ${i.nom}$fonction")
            }
        }
        if (e.resume.isNotBlank()) ligne("Résumé : ${e.resume}")
        ligne()
        ligne("=== INTERVENANTS ===")
        val total = r.recurrentes.sumOf { it.tempsS.toDouble() }.coerceAtLeast(1.0)
        r.recurrentes.forEachIndexed { i, v ->
            val d = noms[v.loc]
            val etiquette = when {
                d == null -> "LOCUTEUR_${i + 1} (à identifier)"
                d.auto -> "${d.nom} (voix reconnue, ${(d.score * 100).toInt()} %)"
                else -> "${d.nom} (nommé par $personne)"
            }
            ligne("  - $etiquette : ${(100 * v.tempsS / total).toInt()} % du temps de parole")
        }
        ligne()
        ligne("=== TRANSCRIPTION ===")

        fun nom(loc: Int): String {
            noms[loc]?.let { return it.nom }
            val i = r.recurrentes.indexOfFirst { it.loc == loc }
            return if (i >= 0) "LOCUTEUR_${i + 1}" else "AUTRE_VOIX"
        }

        // fil unique : phrases, remarques et publicités, dans l'ordre du temps
        data class Evt(val t: Int, val ordre: Int, val ecrire: () -> Unit)
        val evts = mutableListOf<Evt>()
        var dernierLoc = Int.MIN_VALUE
        var dernierHoro = -1_000_000
        t.phrases.sortedBy { it.debutMs }.forEach { p ->
            evts.add(Evt(p.debutMs, 1) {
                if (p.loc != dernierLoc) {
                    ligne()
                    ligne("[${Store.hms(p.debutMs)}] ${nom(p.loc)}")
                    dernierLoc = p.loc
                    dernierHoro = p.debutMs
                } else if (p.debutMs - dernierHoro >= 30_000) {
                    ligne("[${Store.hms(p.debutMs)}]")
                    dernierHoro = p.debutMs
                }
                ligne(p.texte)
            })
        }
        r.pubs.forEach { pub ->
            evts.add(Evt(pub.debutMs, 0) {
                ligne()
                ligne("[${Store.hms(pub.debutMs)} → ${Store.hms(pub.finMs)}] PUBLICITÉ (non transcrite)")
                dernierLoc = Int.MIN_VALUE
            })
        }
        notes.forEach { n ->
            evts.add(Evt(n.tMs, 2) {
                ligne()
                val genre = if (n.type == "vocal") "note vocale" else "note écrite"
                val recul = if (n.decalageMs > 0) ", prise ${n.decalageMs / 1000} s plus tard" else ""
                val yt = if (n.youtube) " [séquence à retrouver sur YouTube]" else ""
                ligne(">>> [${Store.hms(n.tMs)}] $quiMaj ($genre$recul)$yt : ${n.texte.ifBlank { "(transcription en attente)" }}")
                ligne()
                dernierLoc = Int.MIN_VALUE
            })
        }
        evts.sortedWith(compareBy({ it.t }, { it.ordre })).forEach { it.ecrire() }

        ligne()
        ligne("=== FIN ===")
        val quand = SimpleDateFormat("d MMMM yyyy à HH:mm", Locale.FRANCE).format(Date())
        ligne("Exporté par PodNotes ${BuildConfig.VERSION_NAME} le $quand · transcription ${Modeles.asrParId(t.modele).nom} · diarisation ${Modeles.parId(r.seg).nom} + ${Modeles.parId(r.emb).nom}")
        return L.toString()
    }
}
