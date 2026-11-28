package org.agnelli.podnotes

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.k2fsa.sherpa.onnx.FastClusteringConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarization
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarizationConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationPyannoteModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SegmentLoc(val debutMs: Int, val finMs: Int, val loc: Int)
data class Voix(val loc: Int, val tempsS: Float, val nb: Int, val minutes: Int, val recurrente: Boolean)
data class Pub(val debutMs: Int, val finMs: Int, val nbVoix: Int)

class Resultat(
    val guid: String,
    val date: Long,
    val profil: String,
    val seg: String,
    val emb: String,
    val seuil: Float,
    val coeurs: Int,
    val dureeAudioS: Float,
    val decodageS: Float,
    val chargementS: Float,
    val diarisationS: Float,
    val batterieDebut: Int,
    val batterieFin: Int,
    val segments: List<SegmentLoc>,
    val voix: List<Voix>,
    val pubs: List<Pub>,
    /** Empreinte vocale moyenne de chaque voix récurrente, pour la mémoire des voix. */
    val empreintes: Map<Int, FloatArray> = emptyMap(),
    /** Conférence (vidéos de la mémoire) : pas de publicité, une voix compte dès une minute de parole. */
    val conference: Boolean = false,
) {
    val recurrentes get() = voix.filter { it.recurrente }.sortedByDescending { it.tempsS }

    /** Combien de fois plus vite que le temps réel, pour l'étape de diarisation seule. */
    val vitesse: Float get() = if (diarisationS > 0) dureeAudioS / diarisationS else 0f

    /** Couleur stable par voix : la plus bavarde prend la première teinte. */
    fun couleurs(): Map<Int, Int> {
        val m = HashMap<Int, Int>()
        recurrentes.forEachIndexed { i, v -> m[v.loc] = C.LOCUTEURS[i % C.LOCUTEURS.size] }
        return m
    }

    /** Nom attribué par l'auditeur, sinon « Locuteur n » dans l'ordre du temps de parole. */
    fun libelle(loc: Int, noms: Map<Int, String>): String {
        noms[loc]?.let { return it }
        val i = recurrentes.indexOfFirst { it.loc == loc }
        return if (i >= 0) "Locuteur ${i + 1}" else "Autre voix"
    }

    /** Dans le JSON destiné à l'IA : le nom attribué, sinon LOCUTEUR_n. */
    fun idExport(loc: Int, noms: Map<Int, String>): String {
        noms[loc]?.let { return it }
        val i = recurrentes.indexOfFirst { it.loc == loc }
        return if (i >= 0) "LOCUTEUR_${i + 1}" else "AUTRE_VOIX"
    }

    /**
     * Qui parlait à cet instant ? Le tour de parole qui le couvre ; à défaut
     * (silence, respiration), la dernière voix entendue dans les 5 secondes.
     */
    fun locA(ms: Int): Int? {
        val rec = recurrentes.map { it.loc }.toSet()
        segments.filter { it.loc in rec && ms >= it.debutMs && ms <= it.finMs }
            .maxByOrNull { it.finMs - it.debutMs }?.let { return it.loc }
        return segments.filter { it.loc in rec && it.finMs <= ms && ms - it.finMs <= 5_000 }
            .maxByOrNull { it.finMs }?.loc
    }
}

/** Nom d'un locuteur ; auto : reconnu par la mémoire des voix, avec sa ressemblance. */
data class NomLoc(val nom: String, val auto: Boolean, val score: Float)

/**
 * Noms donnés aux locuteurs anonymes, par épisode. Les numéros de locuteurs
 * changent à chaque diarisation : les noms sont effacés au recalcul, puis
 * la mémoire des voix retrouve ceux qu'elle connaît.
 */
object Noms {
    private const val F = "noms_locuteurs"

    fun details(c: Context, guid: String): Map<Int, NomLoc> {
        val s = c.getSharedPreferences(F, Context.MODE_PRIVATE).getString(guid, null) ?: return emptyMap()
        return try {
            val o = JSONObject(s)
            o.keys().asSequence().associate { k ->
                val v = o.get(k)
                k.toInt() to if (v is JSONObject) {
                    NomLoc(v.getString("nom"), v.optBoolean("auto"), v.optDouble("score", 0.0).toFloat())
                } else {
                    NomLoc(v.toString(), false, 0f)   // format de la 0.3
                }
            }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun lire(c: Context, guid: String): Map<Int, String> = details(c, guid).mapValues { it.value.nom }

    fun ecrire(c: Context, guid: String, loc: Int, nom: String?, auto: Boolean = false, score: Float = 0f) {
        val m = details(c, guid).toMutableMap()
        if (nom.isNullOrBlank()) m.remove(loc) else m[loc] = NomLoc(nom, auto, score)
        val o = JSONObject()
        m.forEach { (k, v) -> o.put(k.toString(), JSONObject().put("nom", v.nom).put("auto", v.auto).put("score", v.score.toDouble())) }
        c.getSharedPreferences(F, Context.MODE_PRIVATE).edit().putString(guid, o.toString()).apply()
        if (!nom.isNullOrBlank()) Propositions.retirer(c, guid, loc)
        // tout changement part vers le serveur (annuaire des voix), comme les remarques
        EnvoiNoms.signaler(c, guid)
    }

    fun effacer(c: Context, guid: String) {
        c.getSharedPreferences(F, Context.MODE_PRIVATE).edit().remove(guid).apply()
        EnvoiNoms.signaler(c, guid)
    }
}

/**
 * Post-traitement validé sur les données réelles du serveur.
 * Les publicités sont insérées dynamiquement : aucune durée fixe ne marche.
 * Le critère est la DISPERSION — dans combien de minutes distinctes une voix
 * se fait entendre. Un invité couvre une large part de l'émission, les
 * comédiens d'une pub deux ou trois minutes (ouverture et clôture comprises).
 */
object Analyse {
    /**
     * conference : vidéos de la mémoire (débats, conférences) — chaque orateur parle d'un bloc puis s'en va ; il
     * suffit alors d'une minute de parole pour compter (même règle que podnotes.py, 07/10/2026).
     */
    fun voix(segs: List<SegmentLoc>, dureeMs: Int, conference: Boolean = false): List<Voix> {
        val nbMinutes = maxOf(1, dureeMs / 60_000)
        val temps = HashMap<Int, Float>()
        val nb = HashMap<Int, Int>()
        val minutes = HashMap<Int, HashSet<Int>>()
        for (s in segs) {
            temps[s.loc] = (temps[s.loc] ?: 0f) + (s.finMs - s.debutMs) / 1000f
            nb[s.loc] = (nb[s.loc] ?: 0) + 1
            val ens = minutes.getOrPut(s.loc) { HashSet() }
            var x = s.debutMs
            while (x < s.finMs) {
                ens.add(minOf(nbMinutes - 1, x / 60_000))
                x += 1000
            }
        }
        // Seuils proportionnels à la durée : un billet de 4 minutes ne peut pas offrir
        // six minutes de présence à son unique voix (bug du Billet politique en 0.3.5).
        val minMinutes = minOf(nbMinutes, Math.ceil(nbMinutes * 0.3).toInt().coerceIn(2, 6))
        val minTemps = minOf(30f, dureeMs / 1000f * 0.1f)
        return temps.keys.map { loc ->
            val t = temps[loc] ?: 0f
            val m = minutes[loc]?.size ?: 0
            Voix(loc, t, nb[loc] ?: 0, m,
                recurrente = if (conference) t >= 60f else t >= minTemps && m >= minMinutes && m.toFloat() / nbMinutes >= 0.15f)
        }.sortedByDescending { it.tempsS }
    }

    /**
     * Une plage de voix inconnues n'est une publicité qu'en ouverture ou en clôture de l'émission,
     * ou si elle dure plus de 45 s. Au milieu et plus courte, c'est un extrait sonore : on le
     * transcrit (test du 13/09 : 19 s de Louis Aliot dans le Billet politique prises pour une pub).
     */
    fun pubs(segs: List<SegmentLoc>, voix: List<Voix>, dureeMs: Int = Int.MAX_VALUE): List<Pub> {
        val rec = voix.filter { it.recurrente }.map { it.loc }.toSet()
        val out = mutableListOf<Pub>()
        var debut = -1
        var fin = -1
        val ens = HashSet<Int>()
        fun clore() {
            val duree = fin - debut
            val auxBords = debut <= 120_000 || (dureeMs != Int.MAX_VALUE && fin >= dureeMs - 120_000)
            if (debut >= 0 && duree >= 15_000 && (auxBords || duree >= 45_000)) out.add(Pub(debut, fin, ens.size))
            debut = -1
            fin = -1
            ens.clear()
        }
        for (s in segs.sortedBy { it.debutMs }) {
            if (s.loc !in rec) {
                if (debut >= 0 && s.debutMs - fin <= 5_000) {
                    fin = maxOf(fin, s.finMs)
                } else {
                    clore()
                    debut = s.debutMs
                    fin = s.finMs
                }
                ens.add(s.loc)
            } else if (debut >= 0 && s.debutMs > fin) {
                clore()
            }
        }
        clore()
        return out
    }
}

object Diarisation {
    class Etat(
        val guid: String,
        val profil: String,
        val texteSeul: Boolean = false,
        /** Durée annoncée par le flux, pour estimer le temps restant avant même le décodage. */
        val dureeAudioS: Float = 0f,
        val avecTexte: Boolean = true,
        /** Pour l'afficher depuis l'écran d'un autre épisode. */
        val titre: String = "",
    ) {
        @Volatile var debutEtape = SystemClock.elapsedRealtime()
        @Volatile var etape = "Préparation"
            set(v) {
                field = v
                debutEtape = SystemClock.elapsedRealtime()
            }
        @Volatile var progres = 0f
        val debut = SystemClock.elapsedRealtime()
        @Volatile var erreur: String? = null
        @Volatile var fini = false
        /** Bouton Stop : la transcription s'arrête entre deux morceaux, la diarisation à la fin de son étape. */
        @Volatile var arret = false
    }

    /** Calcul arrêté à la demande de l'auditeur : ce n'est pas une panne. */
    class Arrete : Exception("arrêté à ta demande")

    fun arreter() {
        courant?.let { if (!it.fini) it.arret = true }
    }

    @Volatile var courant: Etat? = null

    /**
     * Temps restant estimé, en secondes : l'étape en cours d'après sa propre vitesse
     * (dès 5 %), les suivantes d'après les mesures faites sur ce téléphone, sinon des valeurs prudentes.
     */
    fun resteS(c: Context, e: Etat): Int? {
        val d = e.dureeAudioS
        if (d <= 0f) return null
        val (seg, emb) = Reglages.modeles(c)
        val vitesseDiar = vitesseMesuree(c, seg.id, emb.id)?.first ?: 3f
        val rtfTexte = mesures(c).mapNotNull { m ->
            val t = m.optDouble("transcription_s", Double.NaN)
            val a = m.optDouble("duree_audio_s")
            if (t.isNaN() || a <= 0) null else (t / a).toFloat()
        }.takeIf { it.isNotEmpty() }?.average()?.toFloat() ?: 1.2f
        val estimations = linkedMapOf(
            "Décodage du MP3" to d * 0.02f + 2f,
            "Chargement des modèles" to 3f,
            "Diarisation" to d / vitesseDiar,
            "Empreintes vocales" to d * 0.02f + 5f,
            "Transcription" to d * rtfTexte,
        )
        val plan = when {
            e.texteSeul -> listOf("Décodage du MP3", "Transcription")
            e.avecTexte -> estimations.keys.toList()
            else -> estimations.keys.filter { it != "Transcription" }
        }
        val i = plan.indexOf(e.etape)
        val ecoule = (SystemClock.elapsedRealtime() - e.debutEtape) / 1000f
        val actuelle = when {
            i < 0 -> plan.sumOf { estimations.getValue(it).toDouble() }.toFloat()
            e.progres >= 0.05f -> ecoule * (1 - e.progres) / e.progres
            else -> maxOf(estimations.getValue(e.etape) - ecoule, 1f)
        }
        val suivantes = if (i < 0) 0f else plan.drop(i + 1).sumOf { estimations.getValue(it).toDouble() }.toFloat()
        return (actuelle + suivantes).toInt()
    }

    /** Avancement global de 0 à 1 : temps déjà passé rapporté au temps total estimé. */
    fun avancement(c: Context, e: Etat): Float? {
        val reste = resteS(c, e) ?: return null
        val ecoule = (SystemClock.elapsedRealtime() - e.debut) / 1000f
        return (ecoule / (ecoule + reste)).coerceIn(0f, 1f)
    }

    /** « Les Experts · partie 2 · 42 % · environ 6 min restantes », pour l'écran d'un autre épisode. */
    fun resumeAilleurs(c: Context): String? {
        val e = courant ?: return null
        if (!enCours()) return null
        val quoi = if (e.texteSeul) "Transcription" else "Diarisation"
        val pct = avancement(c, e)?.let { " · ${(it * 100).toInt()} %" } ?: " · ${e.etape.lowercase()} ${(e.progres * 100).toInt()} %"
        val reste = texteReste(c, e)?.let { " · $it" } ?: ""
        return "$quoi en cours ailleurs" + (if (e.titre.isNotBlank()) " · ${e.titre}" else "") + pct + reste
    }

    /** « environ 6 min restantes », ou null tant que la durée est inconnue. */
    fun texteReste(c: Context, e: Etat): String? = resteS(c, e)?.let { s ->
        when {
            s < 60 -> "moins d'une minute"
            s < 3600 -> "environ ${maxOf(1, (s + 30) / 60)} min restantes"
            else -> "environ ${s / 3600} h ${"%02d".format(s / 60 % 60)} restantes"
        }
    }

    fun enCours() = courant?.let { !it.fini && it.erreur == null } == true
    fun enCoursPour(guid: String) = enCours() && courant?.guid == guid

    private fun dossier(c: Context) = File(c.filesDir, "diarisation").apply { mkdirs() }
    private fun fichier(c: Context, guid: String) = File(dossier(c), Store.nomSur(guid) + ".json")

    fun existe(c: Context, guid: String) = fichier(c, guid).exists()

    fun versJson(r: Resultat): JSONObject {
        val segs = JSONArray()
        r.segments.forEach { segs.put(JSONArray().put(r.debutS(it.debutMs)).put(r.debutS(it.finMs)).put(it.loc)) }
        val voix = JSONArray()
        r.voix.forEach {
            voix.put(
                JSONObject().put("loc", it.loc).put("temps_s", it.tempsS.toDouble()).put("nb", it.nb)
                    .put("minutes", it.minutes).put("recurrente", it.recurrente)
            )
        }
        val pubs = JSONArray()
        r.pubs.forEach { pubs.put(JSONObject().put("debut_ms", it.debutMs).put("fin_ms", it.finMs).put("nb_voix", it.nbVoix)) }
        val empreintes = JSONObject()
        r.empreintes.forEach { (loc, v) ->
            val a = JSONArray()
            v.forEach { a.put(it.toDouble()) }
            empreintes.put(loc.toString(), a)
        }
        return JSONObject()
            .put("guid", r.guid).put("date", r.date).put("profil", r.profil)
            .put("seg", r.seg).put("emb", r.emb).put("seuil", r.seuil.toDouble()).put("coeurs", r.coeurs)
            .put("duree_audio_s", r.dureeAudioS.toDouble()).put("decodage_s", r.decodageS.toDouble())
            .put("chargement_s", r.chargementS.toDouble()).put("diarisation_s", r.diarisationS.toDouble())
            .put("batterie_debut", r.batterieDebut).put("batterie_fin", r.batterieFin)
            .put("segments", segs).put("voix", voix).put("pubs", pubs).put("empreintes", empreintes)
            .put("conference", r.conference)
    }

    private fun Resultat.debutS(ms: Int): Double = ms / 1000.0

    fun sauver(c: Context, r: Resultat) {
        val f = fichier(c, r.guid)
        val tmp = File(f.path + ".tmp")
        tmp.writeText(versJson(r).toString())
        tmp.renameTo(f)
    }

    fun charger(c: Context, guid: String): Resultat? {
        val f = fichier(c, guid)
        if (!f.exists()) return null
        return try {
            val o = JSONObject(f.readText())
            val sa = o.getJSONArray("segments")
            val segs = (0 until sa.length()).map { i ->
                val s = sa.getJSONArray(i)
                SegmentLoc((s.getDouble(0) * 1000).toInt(), (s.getDouble(1) * 1000).toInt(), s.getInt(2))
            }
            // voix et publicités recalculées à la lecture : une correction de l'analyse
            // profite aux diarisations déjà faites, sans relancer le calcul
            val dureeMs = (o.getDouble("duree_audio_s") * 1000).toInt()
            val conference = o.optBoolean("conference")
            val voix = Analyse.voix(segs, dureeMs, conference)
            val pubs = if (conference) emptyList() else Analyse.pubs(segs, voix, dureeMs)
            val empreintes = HashMap<Int, FloatArray>()
            o.optJSONObject("empreintes")?.let { e ->
                e.keys().forEach { k ->
                    val a = e.getJSONArray(k)
                    empreintes[k.toInt()] = FloatArray(a.length()) { a.getDouble(it).toFloat() }
                }
            }
            Resultat(
                o.getString("guid"), o.getLong("date"), o.optString("profil"), o.getString("seg"), o.getString("emb"),
                o.getDouble("seuil").toFloat(), o.getInt("coeurs"), o.getDouble("duree_audio_s").toFloat(),
                o.getDouble("decodage_s").toFloat(), o.getDouble("chargement_s").toFloat(),
                o.getDouble("diarisation_s").toFloat(), o.getInt("batterie_debut"), o.getInt("batterie_fin"),
                segs, voix, pubs, empreintes, conference
            )
        } catch (e: Exception) {
            null
        }
    }

    /** Bloc inséré dans l'export destiné à l'IA : tours de parole et publicités, temps en secondes. */
    fun pourExport(r: Resultat, attribues: Map<Int, String> = emptyMap()): JSONObject {
        val noms = HashMap<Int, String>()
        r.recurrentes.forEach { v -> noms[v.loc] = r.idExport(v.loc, attribues) }
        val loc = JSONArray()
        r.recurrentes.forEachIndexed { i, v ->
            val o = JSONObject().put("id", "LOCUTEUR_${i + 1}").put("temps_parole_sec", Math.round(v.tempsS))
                .put("nb_interventions", v.nb).put("minutes_de_presence", v.minutes)
            attribues[v.loc]?.let { o.put("nom_attribue_par_l_auditeur", it) }
            loc.put(o)
        }
        val tours = JSONArray()
        for (s in r.segments.sortedBy { it.debutMs }) {
            val nom = noms[s.loc] ?: continue
            tours.put(
                JSONObject().put("debut_sec", s.debutMs / 1000.0).put("fin_sec", s.finMs / 1000.0)
                    .put("debut_hms", Store.hms(s.debutMs)).put("locuteur", nom)
            )
        }
        val pubs = JSONArray()
        r.pubs.forEach {
            pubs.put(
                JSONObject().put("debut_sec", it.debutMs / 1000.0).put("fin_sec", it.finMs / 1000.0)
                    .put("debut_hms", Store.hms(it.debutMs)).put("fin_hms", Store.hms(it.finMs))
            )
        }
        return JSONObject()
            .put("note", "Diarisation calculée sur le téléphone. Les locuteurs sont anonymes : " +
                "identifie-les à l'aide des invités et du contexte. Les voix de publicité sont écartées.")
            .put("modeles", JSONObject().put("segmentation", Modeles.parId(r.seg).nom)
                .put("empreintes", Modeles.parId(r.emb).nom).put("seuil", r.seuil.toDouble()))
            .put("locuteurs", loc)
            .put("publicites", pubs)
            .put("tours_de_parole", tours)
    }

    // ---- historique des mesures ----------------------------------------------

    private fun fichierMesures(c: Context) = File(c.filesDir, "mesures.json")

    fun mesures(c: Context): List<JSONObject> = try {
        val a = JSONArray(fichierMesures(c).readText())
        (0 until a.length()).map { a.getJSONObject(it) }.sortedByDescending { it.optLong("date") }
    } catch (e: Exception) {
        emptyList()
    }

    fun ajouterMesure(c: Context, e: Episode, r: Resultat, transcriptionS: Float? = null) {
        val a = try {
            JSONArray(fichierMesures(c).readText())
        } catch (ex: Exception) {
            JSONArray()
        }
        a.put(
            JSONObject()
                .put("date", r.date).put("guid", e.guid).put("titre", e.titre).put("partie", e.partie)
                .put("jour", Store.jourIso(e.date)).put("profil", r.profil).put("seg", r.seg).put("emb", r.emb)
                .put("seuil", r.seuil.toDouble()).put("coeurs", r.coeurs)
                .put("duree_audio_s", r.dureeAudioS.toDouble()).put("decodage_s", r.decodageS.toDouble())
                .put("chargement_s", r.chargementS.toDouble()).put("diarisation_s", r.diarisationS.toDouble())
                .put("batterie_debut", r.batterieDebut).put("batterie_fin", r.batterieFin)
                .put("voix", r.recurrentes.size).put("pubs", r.pubs.size)
                .put("transcription_s", transcriptionS?.toDouble() ?: JSONObject.NULL)
                .put("asr", if (transcriptionS != null) Reglages.asr(c) else JSONObject.NULL)
        )
        fichierMesures(c).writeText(a.toString())
    }

    fun effacerMesures(c: Context) {
        fichierMesures(c).delete()
    }

    /** Vitesse moyenne mesurée sur CE téléphone pour une paire de modèles, ou null. */
    fun vitesseMesuree(c: Context, seg: String, emb: String): Pair<Float, Int>? {
        val l = mesures(c).filter { it.optString("seg") == seg && it.optString("emb") == emb && it.optDouble("diarisation_s") > 0 }
        if (l.isEmpty()) return null
        val v = l.map { (it.optDouble("duree_audio_s") / it.optDouble("diarisation_s")).toFloat() }.average().toFloat()
        return Pair(v, l.size)
    }
}

/**
 * La diarisation dure plusieurs minutes : service au premier plan et verrou de
 * veille partiel, sinon HyperOS coupe le calcul dès que l'écran s'éteint.
 */
class DiarisationService : Service() {
    companion object {
        const val GUID = "guid"
        private const val CANAL = "diarisation"
        private const val ID = 8
        private const val ID_FIN = 9

        const val TEXTE_SEUL = "texte_seul"

        fun lancer(c: Context, guid: String) {
            ContextCompat.startForegroundService(c, Intent(c, DiarisationService::class.java).putExtra(GUID, guid))
        }

        fun transcrire(c: Context, guid: String) {
            ContextCompat.startForegroundService(
                c, Intent(c, DiarisationService::class.java).putExtra(GUID, guid).putExtra(TEXTE_SEUL, true)
            )
        }
    }

    private var derniere = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CANAL, "Diarisation", NotificationManager.IMPORTANCE_LOW))
        premierPlan(notification("Préparation…", 0, null))
        val guid = intent?.getStringExtra(GUID)
        if (Diarisation.enCours()) return START_NOT_STICKY
        val e = guid?.let { trouver(it) }
        if (e == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val texteSeul = intent.getBooleanExtra(TEXTE_SEUL, false)
        val src = Sources.parId(e.source)
        val titre = src.nom + (if (src.parties && e.partie > 0) " · partie ${e.partie}" else " · " + e.titre.take(40))
        val etat = Diarisation.Etat(
            e.guid, if (texteSeul) "transcription" else Reglages.nomProfil(this), texteSeul,
            dureeAudioS = e.dureeSec.toFloat(), avecTexte = Reglages.transcrire(this), titre = titre,
        )
        Diarisation.courant = etat
        Reprise.commencer(this, etat)
        Thread { if (texteSeul) travaillerTexte(e, etat) else travailler(e, etat) }.start()
        return START_NOT_STICKY
    }

    private fun trouver(guid: String): Episode? = Catalogue.trouver(this, guid)

    private fun premierPlan(n: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(ID, n)
        }
    }

    private fun travailler(e: Episode, etat: Diarisation.Etat) {
        val verrou = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "podnotes:diarisation")
        verrou.acquire(3 * 3_600_000L)
        val bm = getSystemService(BatteryManager::class.java)
        val nm = getSystemService(NotificationManager::class.java)
        try {
            val (seg, emb) = Reglages.modeles(this)
            val src = Sources.parId(e.source)
            val audio = Store.fichierAudio(this, src, e)

            // Déjà calculé sur le PC ou le serveur ? On le récupère au lieu de refaire une heure de calcul.
            // Le MP3 du NAS passe en priorité (décision du 22/09/2026) : si le téléphone a une autre copie,
            // venue du flux RSS avec d'autres publicités, elle est remplacée, sinon les horodatages seraient faux.
            if (Partage.actif(this)) {
                etat.etape = "Recherche sur le serveur"
                signaler(etat)
                val entree = Partage.entree(this, e.guid)
                if (entree != null && entree.mp3 && entree.resultat) {
                    val remplace = runCatching {
                        if (entree.octets != audio.length()) {
                            etat.etape = "MP3 du serveur"
                            etat.progres = 0f
                            signaler(etat)
                        }
                        Partage.alignerSurNas(this, src, e) { p ->
                            etat.progres = p
                            signaler(etat)
                        }
                    }
                    val o = if (audio.length() == entree.octets) Partage.resultatDistant(this, e.guid) else null
                    if (o != null && Partage.importer(this, e, o)) {
                        etat.fini = true
                        Reprise.terminer(this)
                        val machine = o.optJSONObject("calcul")?.optString("machine") ?: "serveur"
                        val notes = Store.notes(this, e.guid).size
                        val avertissement = if ((remplace.getOrNull() ?: 0L) > 0L && notes > 0)
                            " · MP3 remplacé par celui du serveur : vos $notes remarque(s) peuvent être décalées de quelques secondes"
                        else ""
                        nm.notify(ID_FIN, notification("Récupéré du $machine : voix et texte prêts$avertissement", -1, e))
                        return
                    }
                }
            }
            if (audio.length() == 0L) throw IllegalStateException("épisode non téléchargé")
            // les modèles ne servent qu'à calculer ici : une récupération depuis le serveur s'en passe
            if (!Modeles.installe(this, seg) || !Modeles.installe(this, emb)) throw IllegalStateException("modèles non installés")
            val seuil = Reglages.seuil(this)
            val coeurs = Reglages.coeurs(this)
            val bat0 = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

            etat.etape = "Décodage du MP3"
            val t0 = SystemClock.elapsedRealtime()
            val pcm = Audio.decoder16k(audio) { p ->
                etat.progres = p
                signaler(etat)
            }
            val t1 = SystemClock.elapsedRealtime()

            etat.etape = "Chargement des modèles"
            etat.progres = 0f
            signaler(etat)
            val cfg = OfflineSpeakerDiarizationConfig(
                segmentation = OfflineSpeakerSegmentationModelConfig(
                    pyannote = OfflineSpeakerSegmentationPyannoteModelConfig(model = Modeles.fichier(this, seg).absolutePath),
                    numThreads = coeurs,
                ),
                embedding = SpeakerEmbeddingExtractorConfig(model = Modeles.fichier(this, emb).absolutePath, numThreads = coeurs),
                clustering = FastClusteringConfig(numClusters = -1, threshold = seuil),
                minDurationOn = 0.3f,
                minDurationOff = 0.5f,
            )
            val sd = OfflineSpeakerDiarization(null, cfg)
            val t2 = SystemClock.elapsedRealtime()

            etat.etape = "Diarisation"
            // Pas de rappel de progression depuis le moteur natif : depuis Kotlin 2 (1.0), ce rappel
            // faisait planter l'application juste après le décodage. La progression est estimée
            // d'après la vitesse déjà mesurée sur ce téléphone, bloquée à 95 % jusqu'à la fin réelle.
            val attendu = (pcm.size.toFloat() / Audio.CADENCE) / (Diarisation.vitesseMesuree(this, seg.id, emb.id)?.first ?: 3f)
            val debutDiar = SystemClock.elapsedRealtime()
            val suivi = Thread {
                try {
                    while (true) {
                        Thread.sleep(1_000)
                        val ecoule = (SystemClock.elapsedRealtime() - debutDiar) / 1000f
                        etat.progres = (ecoule / maxOf(attendu, 1f)).coerceIn(0f, 0.95f)
                        signaler(etat)
                    }
                } catch (fin: InterruptedException) {
                }
            }.apply { start() }
            val bruts = try {
                sd.process(pcm)
            } finally {
                suivi.interrupt()
                sd.release()
            }
            etat.progres = 1f
            if (etat.arret) throw Diarisation.Arrete()
            val t3 = SystemClock.elapsedRealtime()

            val dureeMs = (pcm.size * 1000L / Audio.CADENCE).toInt()
            val segs = bruts.map { SegmentLoc((it.start * 1000).toInt(), (it.end * 1000).toInt(), it.speaker) }
                .sortedBy { it.debutMs }
            val conference = Memoire.estConference(Sources.parId(e.source))
            val voix = Analyse.voix(segs, dureeMs, conference)
            val batterieFin = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

            // empreinte de chaque voix, pour la reconnaître dans d'autres épisodes
            etat.etape = "Empreintes vocales"
            etat.progres = 0f
            signaler(etat)
            val empreintes = try {
                VoixConnues.calculer(Modeles.fichier(this, emb), coeurs, pcm, segs, voix)
            } catch (ex: Throwable) {
                emptyMap()
            }

            val r = Resultat(
                guid = e.guid, date = System.currentTimeMillis(), profil = Reglages.nomProfil(this),
                seg = seg.id, emb = emb.id, seuil = seuil, coeurs = coeurs,
                dureeAudioS = dureeMs / 1000f,
                decodageS = (t1 - t0) / 1000f, chargementS = (t2 - t1) / 1000f, diarisationS = (t3 - t2) / 1000f,
                batterieDebut = bat0, batterieFin = batterieFin,
                segments = segs, voix = voix, pubs = if (conference) emptyList() else Analyse.pubs(segs, voix, dureeMs),
                empreintes = empreintes, conference = conference,
            )
            Diarisation.sauver(this, r)
            // la pub finale est peut-être connue désormais : le seuil « terminé » change
            Player.oublierFin()
            // l'ancienne transcription portait les anciens numéros de locuteurs
            Transcriptions.supprimer(this, e.guid)

            // les numéros de locuteurs ont changé : on repart de zéro, et la mémoire retrouve qui elle connaît
            Noms.effacer(this, e.guid)
            val annonces = (listOfNotNull(e.animateur) + e.invites.map { it.nom }).toSet()
            val reconnus = VoixConnues.reconnaitre(this, r, annonces)
            reconnus.forEach { (loc, p) -> Noms.ecrire(this, e.guid, loc, p.first, auto = true, score = p.second) }

            // puis, dans l'ordre, la transcription de chaque tour de parole
            val texteS = if (Reglages.transcrire(this)) transcrire(e, r, pcm, coeurs, etat) else null
            Diarisation.ajouterMesure(this, e, r, texteS)

            if (Partage.actif(this) && Partage.deposer(this)) {
                etat.etape = "Dépôt sur le serveur"
                signaler(etat)
                Partage.deposerEpisode(this, Sources.parId(e.source), e, r, Transcriptions.charger(this, e.guid))
            }

            etat.fini = true
            Reprise.terminer(this)
            val quiReconnu = if (reconnus.isEmpty()) "" else " · reconnu : " + reconnus.values.joinToString(", ") { it.first }
            val texte = if (texteS != null) " · texte ${Store.court((texteS * 1000).toInt())}" else ""
            nm.notify(
                ID_FIN,
                notification(
                    "${r.recurrentes.size} locuteurs · calcul ${Store.court((r.diarisationS * 1000).toInt())} · " +
                        "%.1f× le temps réel".format(r.vitesse) + texte + quiReconnu, -1, e
                )
            )
        } catch (ex: Throwable) {
            etat.erreur = ex.message ?: ex.javaClass.simpleName
            Reprise.terminer(this)
            nm.notify(ID_FIN, notification(if (ex is Diarisation.Arrete) "Calcul arrêté" else "Interrompue : ${etat.erreur}", -1, e))
        } finally {
            if (verrou.isHeld) verrou.release()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    /** Transcrit l'épisode d'après sa diarisation ; renvoie la durée du calcul, ou null si Whisper est absent. */
    private fun transcrire(e: Episode, r: Resultat, pcm: FloatArray, coeurs: Int, etat: Diarisation.Etat): Float? {
        val m = Modeles.asrParId(Reglages.asr(this))
        if (!Modeles.asrInstalle(this, m)) return null
        etat.etape = "Transcription"
        etat.progres = 0f
        signaler(etat)
        val t0 = SystemClock.elapsedRealtime()
        val phrases = Transcriptions.calculer(this, m, coeurs, pcm, r, e.guid, { etat.arret }) { p ->
            etat.progres = p
            signaler(etat)
        }
        // arrêté en route : le partiel reste pour une reprise, rien n'est enregistré comme terminé
        if (etat.arret) throw Diarisation.Arrete()
        val s = (SystemClock.elapsedRealtime() - t0) / 1000f
        Transcriptions.sauver(this, Transcription(e.guid, System.currentTimeMillis(), m.id, s, phrases))
        Transcriptions.supprimerPartiel(this, e.guid)
        return s
    }

    /** Transcription seule, pour un épisode déjà diarisé : rien n'est recalculé côté locuteurs. */
    private fun travaillerTexte(e: Episode, etat: Diarisation.Etat) {
        val verrou = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "podnotes:transcription")
        verrou.acquire(3 * 3_600_000L)
        val nm = getSystemService(NotificationManager::class.java)
        try {
            val r = Diarisation.charger(this, e.guid) ?: throw IllegalStateException("épisode non diarisé")
            val audio = Store.fichierAudio(this, Sources.parId(e.source), e)
            if (audio.length() == 0L) throw IllegalStateException("épisode non téléchargé")
            val m = Modeles.asrParId(Reglages.asr(this))
            if (!Modeles.asrInstalle(this, m)) throw IllegalStateException("${m.nom} non installé")
            etat.etape = "Décodage du MP3"
            val pcm = Audio.decoder16k(audio) { p ->
                etat.progres = p
                signaler(etat)
            }
            val s = transcrire(e, r, pcm, Reglages.coeurs(this), etat) ?: throw IllegalStateException("${m.nom} non installé")
            if (Partage.actif(this) && Partage.deposer(this)) {
                etat.etape = "Dépôt sur le serveur"
                signaler(etat)
                Partage.deposerEpisode(this, Sources.parId(e.source), e, r, Transcriptions.charger(this, e.guid))
            }
            etat.fini = true
            Reprise.terminer(this)
            nm.notify(ID_FIN, notification("Texte prêt · calcul ${Store.court((s * 1000).toInt())}", -1, e))
        } catch (ex: Throwable) {
            etat.erreur = ex.message ?: ex.javaClass.simpleName
            Reprise.terminer(this)
            nm.notify(ID_FIN, notification(if (ex is Diarisation.Arrete) "Transcription arrêtée" else "Interrompue : ${etat.erreur}", -1, e))
        } finally {
            if (verrou.isHeld) verrou.release()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun signaler(etat: Diarisation.Etat) {
        val maintenant = SystemClock.elapsedRealtime()
        if (maintenant - derniere < 1000) return
        derniere = maintenant
        Reprise.noter(this, etat)
        getSystemService(NotificationManager::class.java)
            .notify(
                ID,
                notification(
                    "${etat.etape} · ${(etat.progres * 100).toInt()} %" + (Diarisation.texteReste(this, etat)?.let { " · $it" } ?: ""),
                    ((Diarisation.avancement(this, etat) ?: etat.progres) * 100).toInt(), null
                )
            )
    }

    /** pct < 0 : notification de fin, sans barre, qui ouvre l'épisode. */
    private fun notification(texte: String, pct: Int, e: Episode?): Notification {
        val b = Notification.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(if (pct < 0) "Diarisation terminée" else "Diarisation en cours")
            .setContentText(texte)
            .setOnlyAlertOnce(true)
        if (pct >= 0) {
            b.setOngoing(true).setProgress(100, pct, pct == 0)
        } else if (e != null) {
            b.setAutoCancel(true).setContentIntent(
                PendingIntent.getActivity(
                    this, 3, Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.GUID, e.guid),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
        }
        return b.build()
    }
}
