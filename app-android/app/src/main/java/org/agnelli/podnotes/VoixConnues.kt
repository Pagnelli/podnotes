package org.agnelli.podnotes

import android.content.Context
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.sqrt

/**
 * Mémoire des voix : quand l'auditeur nomme un locuteur, son empreinte vocale est
 * gardée ; aux diarisations suivantes, une voix assez proche est nommée d'office.
 *
 * Seuils mesurés le 13 septembre 2026 sur trois intégrales des Experts (TitaNet small) :
 * la même animatrice d'un jour à l'autre ressemble à 0,90-0,94 ; deux personnes
 * différentes ne dépassent pas 0,66. On exige 0,80 pour un nom annoncé dans le flux
 * de l'épisode, 0,85 pour une voix venue d'ailleurs.
 */
data class VoixConnue(val nom: String, val emb: String, var vecteur: FloatArray, var episodes: Int, var maj: Long)

object VoixConnues {
    const val SEUIL_ANNONCE = 0.80f
    const val SEUIL_AUTRE = 0.85f

    private fun fichier(c: Context) = File(c.filesDir, "voix_connues.json")

    fun toutes(c: Context): MutableList<VoixConnue> = try {
        val a = JSONArray(fichier(c).readText())
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val v = o.getJSONArray("vecteur")
            VoixConnue(
                o.getString("nom"), o.getString("emb"),
                FloatArray(v.length()) { v.getDouble(it).toFloat() },
                o.optInt("episodes", 1), o.optLong("maj")
            )
        }.toMutableList()
    } catch (e: Exception) {
        mutableListOf()
    }

    private fun sauver(c: Context, l: List<VoixConnue>) {
        val a = JSONArray()
        l.forEach { v ->
            val vec = JSONArray()
            v.vecteur.forEach { vec.put(it.toDouble()) }
            a.put(JSONObject().put("nom", v.nom).put("emb", v.emb).put("vecteur", vec).put("episodes", v.episodes).put("maj", v.maj))
        }
        fichier(c).writeText(a.toString())
    }

    /** Ajoute une occurrence de la voix : l'empreinte gardée est la moyenne des épisodes nommés. */
    fun apprendre(c: Context, nom: String, emb: String, v: FloatArray) {
        val l = toutes(c)
        val neuf = normaliser(v)
        val deja = l.firstOrNull { it.nom == nom && it.emb == emb }
        if (deja == null) {
            l.add(VoixConnue(nom, emb, neuf, 1, System.currentTimeMillis()))
        } else {
            val n = deja.episodes
            deja.vecteur = normaliser(FloatArray(neuf.size) { i -> deja.vecteur.getOrElse(i) { 0f } * n + neuf[i] })
            deja.episodes = n + 1
            deja.maj = System.currentTimeMillis()
        }
        sauver(c, l)
    }

    fun oublier(c: Context, nom: String) = sauver(c, toutes(c).filter { it.nom != nom })

    /**
     * Pour chaque voix de la diarisation, le nom le plus ressemblant au-dessus du seuil.
     * Attribution un-à-un : un nom ne va qu'à une voix, la plus proche.
     */
    fun reconnaitre(c: Context, r: Resultat, annonces: Set<String>): Map<Int, Pair<String, Float>> {
        // voix apprises ici, plus celles venues du PC et du serveur par le dossier partagé
        val locales = toutes(c)
        val connues = locales.map { it.nom }.toSet()
        val bib = (locales + Partage.voixPartagees(c).filter { it.nom !in connues }).filter { it.emb == r.emb }
        if (bib.isEmpty() || r.empreintes.isEmpty()) return emptyMap()
        val paires = mutableListOf<Triple<Int, String, Float>>()
        for ((loc, v) in r.empreintes) {
            for (vc in bib) {
                val s = cosinus(v, vc.vecteur)
                if (s >= if (vc.nom in annonces) SEUIL_ANNONCE else SEUIL_AUTRE) paires.add(Triple(loc, vc.nom, s))
            }
        }
        val out = HashMap<Int, Pair<String, Float>>()
        val pris = HashSet<String>()
        for ((loc, nom, s) in paires.sortedByDescending { it.third }) {
            if (loc in out || nom in pris) continue
            out[loc] = Pair(nom, s)
            pris.add(nom)
        }
        return out
    }

    fun cosinus(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size) return 0f
        var s = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            s += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        return if (na > 0 && nb > 0) (s / (sqrt(na) * sqrt(nb))).toFloat() else 0f
    }

    fun normaliser(v: FloatArray): FloatArray {
        var n = 0.0
        v.forEach { n += it * it }
        val r = sqrt(n).toFloat()
        return if (r > 0f) FloatArray(v.size) { v[it] / r } else v
    }

    /**
     * Empreinte de chaque voix récurrente, calculée comme lors du calibrage : ses tours
     * les plus longs (au moins 2 s, 12 s au plus chacun), jusqu'à 60 s cumulées.
     */
    fun calculer(modele: File, coeurs: Int, pcm: FloatArray, segs: List<SegmentLoc>, voix: List<Voix>): Map<Int, FloatArray> {
        val ex = SpeakerEmbeddingExtractor(null, SpeakerEmbeddingExtractorConfig(model = modele.absolutePath, numThreads = coeurs))
        val out = HashMap<Int, FloatArray>()
        try {
            for (v in voix.filter { it.recurrente }) {
                val tours = segs.filter { it.loc == v.loc && it.finMs - it.debutMs >= 2000 }
                    .sortedByDescending { it.finMs - it.debutMs }
                var cumul = 0
                var somme: FloatArray? = null
                for (t in tours) {
                    if (cumul >= 60_000) break
                    val fin = minOf(t.finMs, t.debutMs + 12_000)
                    val a = (t.debutMs.toLong() * Audio.CADENCE / 1000).toInt().coerceIn(0, pcm.size)
                    val b = (fin.toLong() * Audio.CADENCE / 1000).toInt().coerceIn(a, pcm.size)
                    if (b - a < Audio.CADENCE) continue
                    val flux = ex.createStream()
                    try {
                        flux.acceptWaveform(pcm.copyOfRange(a, b), Audio.CADENCE)
                        flux.inputFinished()
                        if (ex.isReady(flux)) {
                            val e = normaliser(ex.compute(flux))
                            val s = somme ?: FloatArray(e.size)
                            for (i in e.indices) s[i] += e[i]
                            somme = s
                            cumul += fin - t.debutMs
                        }
                    } finally {
                        flux.release()
                    }
                }
                somme?.let { out[v.loc] = normaliser(it) }
            }
        } finally {
            ex.release()
        }
        return out
    }
}
