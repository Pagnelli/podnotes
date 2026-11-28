package org.agnelli.podnotes

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Dossier partagé « podnotes » du NAS : les mêmes épisodes, transcriptions et voix que sur le PC
 * et sur le serveur (voir docs/specification-dossier-partage.md).
 *
 * Tant que l'adresse est vide, PodNotes fonctionne comme avant : MP3 pris dans le flux RSS, calcul
 * sur le téléphone, rien n'est envoyé. Dès qu'elle est remplie, pour chaque épisode :
 *  - le MP3 vient du NAS quand il y est (c'est LE fichier de référence : les publicités insérées à
 *    la volée décalent les horodatages d'un téléchargement à l'autre) ;
 *  - un calcul déjà fait ailleurs est récupéré au lieu d'être refait ;
 *  - un calcul fait ici est déposé, avec le MP3 s'il manque, et les voix apprises.
 *
 * Un épisode est retrouvé par son code : les 10 premiers caractères hexadécimaux du SHA-1 de son
 * GUID RSS, le même partout.
 */
object Partage {
    private const val P = "partage"
    private const val FRAICHEUR = 10 * 60_000L

    private fun p(c: Context) = c.getSharedPreferences(P, Context.MODE_PRIVATE)

    fun adresse(c: Context): String = p(c).getString("adresse", "")!!.trim().trimEnd('/')
    @Volatile private var cleLue: String? = null

    /**
     * Clé d'accès chiffrée dans le coffre Android (1.8), comme les clés d'API ; une clé laissée en clair par
     * une version précédente y est rangée à la première lecture, puis effacée des réglages — seulement
     * après relecture réussie : un coffre en panne ne fait jamais perdre la clé.
     */
    fun cle(c: Context): String {
        cleLue?.let { return it }
        val ancienne = p(c).getString("cle", "")!!.trim()
        if (ancienne.isNotEmpty()) {
            runCatching { Cles.ecrire(c, "partage", ancienne) }
            if (Cles.lire(c, "partage") == ancienne) p(c).edit().remove("cle").apply()
            return ancienne.also { cleLue = it }
        }
        return (Cles.lire(c, "partage") ?: "").also { cleLue = it }
    }

    fun actif(c: Context) = adresse(c).isNotBlank() && cle(c).isNotBlank()

    /** Déposer sur le NAS les calculs faits ici (et les voix apprises). */
    fun deposer(c: Context) = p(c).getBoolean("deposer", true)

    /** Envoyer aussi les MP3 que le NAS n'a pas — en Wi-Fi seulement, ils pèsent des dizaines de Mo. */
    fun deposerMp3(c: Context) = p(c).getBoolean("deposerMp3", !Edition.publique)

    fun changer(c: Context, adresse: String, cle: String) {
        val v = cle.trim()
        val chiffree = runCatching { Cles.ecrire(c, "partage", v) }.isSuccess && (v.isEmpty() || Cles.lire(c, "partage") == v)
        // coffre en panne : la clé reste dans les réglages, comme avant la 1.8
        p(c).edit().putString("adresse", adresse.trim().trimEnd('/'))
            .apply { if (chiffree) remove("cle") else putString("cle", v) }.apply()
        cleLue = v
        index = null
    }

    fun changerDepot(c: Context, v: Boolean) = p(c).edit().putBoolean("deposer", v).apply()
    fun changerDepotMp3(c: Context, v: Boolean) = p(c).edit().putBoolean("deposerMp3", v).apply()

    fun wifi(c: Context): Boolean {
        val cm = c.getSystemService(ConnectivityManager::class.java) ?: return false
        val n = cm.activeNetwork ?: return false
        val cap = cm.getNetworkCapabilities(n) ?: return false
        return cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || cap.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    /** Le code d'un épisode : identique à celui du serveur et du PC. */
    fun code(guid: String): String =
        MessageDigest.getInstance("SHA-1").digest(guid.toByteArray()).joinToString("") { "%02x".format(it) }.take(10)

    // ---- accès HTTP ------------------------------------------------------------

    fun entetes(c: Context) = mapOf("X-API-Key" to cle(c))

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun url(c: Context, vararg morceaux: String) =
        adresse(c) + morceaux.joinToString("") { "/" + enc(it) }

    private fun ouvrir(c: Context, adresse: String, methode: String = "GET"): HttpURLConnection {
        val cx = URL(adresse).openConnection() as HttpURLConnection
        cx.connectTimeout = 15_000
        cx.readTimeout = 60_000
        cx.requestMethod = methode
        cx.setRequestProperty("User-Agent", "PodNotes/${BuildConfig.VERSION_NAME} (Android)")
        cx.setRequestProperty("X-API-Key", cle(c))
        return cx
    }

    private fun lire(c: Context, adresse: String): String {
        val cx = ouvrir(c, adresse)
        try {
            if (cx.responseCode != 200) throw IOException("HTTP ${cx.responseCode}")
            return cx.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            cx.disconnect()
        }
    }

    /** Dépose un fichier ; 409 = le serveur refuse d'écraser un MP3 existant, ce n'est pas une erreur. */
    private fun envoyer(c: Context, adresse: String, corps: ByteArray, type: String): Int {
        val cx = ouvrir(c, adresse, "PUT")
        cx.doOutput = true
        cx.setFixedLengthStreamingMode(corps.size.toLong())
        cx.setRequestProperty("Content-Type", type)
        try {
            cx.outputStream.use { it.write(corps) }
            val code = cx.responseCode
            if (code !in listOf(200, 201, 204, 409)) throw IOException("HTTP $code")
            return code
        } finally {
            cx.disconnect()
        }
    }

    private fun envoyerFichier(c: Context, adresse: String, f: File, type: String): Int {
        val cx = ouvrir(c, adresse, "PUT")
        cx.doOutput = true
        cx.setFixedLengthStreamingMode(f.length())
        cx.setRequestProperty("Content-Type", type)
        try {
            cx.outputStream.use { out -> f.inputStream().use { it.copyTo(out, 64 * 1024) } }
            val code = cx.responseCode
            if (code !in listOf(200, 201, 204, 409)) throw IOException("HTTP $code")
            return code
        } finally {
            cx.disconnect()
        }
    }

    // ---- index du dossier ------------------------------------------------------

    /**
     * Ce que le NAS a pour un épisode : son émission, son nom de base, les fichiers présents, et depuis quand
     * un calcul y tourne (`<nom>.calcul`, posé par le serveur ou le PC).
     */
    class Entree(
        val code: String, val emission: String, val base: String, val mp3: Boolean, val octets: Long, val resultat: Boolean,
        val calculDepuis: Long = 0L, val fiche: Boolean = false,
    ) {
        val enCalcul get() = calculDepuis > 0 && !resultat
        /** Fiche déposée (par le téléphone ou le serveur) mais pas encore de MP3 : le serveur va le chercher. */
        val enAttente get() = fiche && !mp3 && !resultat
    }

    @Volatile private var index: Map<String, Entree>? = null
    @Volatile private var quand = 0L

    private fun fichierIndex(c: Context) = File(c.filesDir, "partage-index.json")

    /** Index par code, rafraîchi au plus toutes les 10 minutes ; le dernier connu sert hors ligne. */
    @Synchronized
    fun index(c: Context, forcer: Boolean = false): Map<String, Entree> {
        if (!actif(c)) return emptyMap()
        val deja = index
        if (!forcer && deja != null && System.currentTimeMillis() - quand < FRAICHEUR) return deja
        val lu = runCatching { relever(c) }.getOrNull()
        if (lu != null) {
            index = lu
            quand = System.currentTimeMillis()
            runCatching { fichierIndex(c).writeText(versJson(lu)) }
            return lu
        }
        if (deja != null) return deja
        val cache = runCatching { depuisJson(fichierIndex(c).readText()) }.getOrNull() ?: emptyMap()
        index = cache
        return cache
    }

    private val HTTP_DATE = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US)

    private fun noms(c: Context, chemin: String): List<Pair<String, Long>> = listing(c, chemin).map { Pair(it.first, it.second) }

    /** (nom, taille, date de modification) des fichiers d'un dossier du serveur. */
    private fun listing(c: Context, chemin: String): List<Triple<String, Long, Long>> {
        val a = JSONArray(lire(c, chemin))
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val quand = runCatching { synchronized(HTTP_DATE) { HTTP_DATE.parse(o.optString("mtime"))?.time } }.getOrNull() ?: 0L
            Triple(o.getString("name"), o.optLong("size"), quand)
        }
    }

    private fun relever(c: Context): Map<String, Entree> {
        val out = HashMap<String, Entree>()
        for ((emission, _) in noms(c, url(c, "emissions") + "/")) {
            val fichiers = runCatching { listing(c, url(c, "emissions", emission) + "/") }.getOrNull() ?: continue
            val bases = HashMap<String, MutableList<Triple<String, Long, Long>>>()
            for (f in fichiers) {
                val nom = f.first
                val base = when {
                    nom.endsWith(".podnotes.json") -> nom.dropLast(".podnotes.json".length)
                    nom.endsWith(".episode.json") -> nom.dropLast(".episode.json".length)
                    nom.endsWith(".calcul") -> nom.dropLast(".calcul".length)
                    nom.endsWith(".mp3") -> nom.dropLast(4)
                    nom.endsWith(".txt") -> nom.dropLast(4)
                    else -> continue
                }
                bases.getOrPut(base) { mutableListOf() }.add(f)
            }
            for ((base, l) in bases) {
                val code = base.substringAfterLast(" · ", "")
                if (code.length != 10) continue
                val mp3 = l.firstOrNull { it.first.endsWith(".mp3") }
                out[code] = Entree(
                    code, emission, base, mp3 != null, mp3?.second ?: 0L,
                    l.any { it.first.endsWith(".podnotes.json") },
                    calculDepuis = l.firstOrNull { it.first.endsWith(".calcul") }?.third ?: 0L,
                    fiche = l.any { it.first.endsWith(".episode.json") },
                )
            }
        }
        return out
    }

    private fun versJson(m: Map<String, Entree>): String {
        val a = JSONArray()
        m.values.forEach {
            a.put(
                JSONObject().put("code", it.code).put("emission", it.emission).put("base", it.base)
                    .put("mp3", it.mp3).put("octets", it.octets).put("resultat", it.resultat)
                    .put("calcul", it.calculDepuis).put("fiche", it.fiche)
            )
        }
        return a.toString()
    }

    private fun depuisJson(s: String): Map<String, Entree> {
        val a = JSONArray(s)
        return (0 until a.length()).map { a.getJSONObject(it) }.associate { o ->
            o.getString("code") to Entree(
                o.getString("code"), o.getString("emission"), o.getString("base"),
                o.optBoolean("mp3"), o.optLong("octets"), o.optBoolean("resultat"),
                o.optLong("calcul"), o.optBoolean("fiche"),
            )
        }
    }

    fun entree(c: Context, guid: String): Entree? = index(c)[code(guid)]

    /** Les noms des fichiers d'un dossier du serveur (la mémoire s'y lit comme une émission). */
    fun fichiers(c: Context, vararg chemin: String): List<String> = noms(c, url(c, *chemin) + "/").map { it.first }

    /** Adresse d'un fichier du serveur ; à télécharger avec entetes() (clé d'accès). */
    fun urlFichier(c: Context, vararg chemin: String): String = url(c, *chemin)

    /** Le MP3 du NAS, avec ses en-têtes, ou null : on retombe alors sur l'adresse du flux RSS. */
    fun urlAudio(c: Context, guid: String): String? =
        entree(c, guid)?.takeIf { it.mp3 }?.let { url(c, "emissions", it.emission, it.base + ".mp3") }

    // ---- nom d'un épisode, comme sur le NAS -------------------------------------

    /** Même règle que le script du serveur : deux-points en tiret, 90 caractères, pas de caractère interdit. */
    private fun titreCourt(t: String): String {
        var s = t.replace(":", " - ").replace("/", "-").replace("\"", "'")
        s = s.replace(Regex("[\\\\*?<>|]"), "")
        s = s.replace(Regex("\\s*-\\s*(-\\s*)+"), " - ").replace(Regex("\\s+"), " ").trim(' ', '.', '-', ',', ';')
        if (s.length > 90) s = s.take(90).substringBeforeLast(' ')
        return s.trim(' ', '.', '-', ',', ';').ifBlank { "sans titre" }
    }

    fun nomDeBase(src: Source, e: Episode): String {
        val repere = if (src.parties && e.partie > 0) "Partie ${e.partie}" else null
        return listOfNotNull(Store.jourIso(e.date), repere, titreCourt(e.titre), code(e.guid)).joinToString(" · ")
    }

    // ---- récupérer un calcul fait ailleurs ---------------------------------------

    /**
     * Le serveur a déjà calculé cet épisode sur SON MP3 : la copie du téléphone (venue du flux RSS, avec
     * d'autres publicités) est remplacée par celle du NAS, sinon ses horodatages ne s'appliqueraient pas.
     * Décision du 22/09/2026 : dès qu'il porte une transcription, le MP3 du NAS passe en priorité
     * (cas de la partie 2 des Experts du 21/09, calculée sur le serveur mais recalculée sur le téléphone).
     * Renvoie la taille du fichier remplacé (0 s'il n'y en avait pas), ou null si rien n'était à faire.
     */
    fun alignerSurNas(c: Context, src: Source, e: Episode, progres: (Float) -> Unit = {}): Long? {
        val entree = entree(c, e.guid)?.takeIf { it.mp3 && it.resultat } ?: return null
        val local = Store.fichierAudio(c, src, e)
        if (local.length() == entree.octets) return null
        val ancien = local.length()
        val tmp = File(local.path + ".nas")
        val cx = ouvrir(c, url(c, "emissions", entree.emission, entree.base + ".mp3"))
        try {
            if (cx.responseCode != 200) throw IOException("HTTP ${cx.responseCode}")
            cx.inputStream.use { ins ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var recu = 0L
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        recu += n
                        if (entree.octets > 0) progres(recu.toFloat() / entree.octets)
                    }
                }
            }
        } catch (ex: Exception) {
            tmp.delete()
            throw ex
        } finally {
            cx.disconnect()
        }
        if (tmp.length() != entree.octets) {
            tmp.delete()
            throw IOException("MP3 du serveur incomplet")
        }
        // un lecteur ouvert sur l'ancienne copie la garde jusqu'à ce qu'on le recharge : le remplacement est sans risque
        if (!tmp.renameTo(local)) {
            tmp.delete()
            throw IOException("remplacement du MP3 impossible")
        }
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (Player.episode?.guid == e.guid) {
                val jouait = Player.enLecture
                Player.liberer()
                Player.charger(c, e, local, lecture = jouait)
            }
        }
        return ancien
    }

    fun resultatDistant(c: Context, guid: String): JSONObject? {
        val e = entree(c, guid)?.takeIf { it.resultat } ?: return null
        return runCatching { JSONObject(lire(c, url(c, "emissions", e.emission, e.base + ".podnotes.json"))) }.getOrNull()
    }

    /**
     * Range un résultat du NAS dans les fichiers de l'application : mêmes tours de parole, mêmes
     * numéros de locuteurs, mêmes noms. Les horodatages ne valent que pour le MP3 du NAS.
     */
    fun importer(c: Context, e: Episode, o: JSONObject): Boolean = runCatching {
        val d = o.getJSONObject("diarisation")
        val sa = d.getJSONArray("segments")
        val segs = (0 until sa.length()).map { i ->
            val s = sa.getJSONArray(i)
            SegmentLoc(s.getInt(0), s.getInt(1), s.getInt(2))
        }.sortedBy { it.debutMs }
        val dureeMs = o.getJSONObject("audio").getInt("duree_ms")
        // calcul « conférence » du serveur (vidéos de la mémoire) : pas de publicité, voix comptées dès une minute
        val conference = o.getJSONObject("calcul").optString("profil") == "conference" || Memoire.estConference(Sources.parId(e.source))
        val voix = Analyse.voix(segs, dureeMs, conference)
        val empreintes = HashMap<Int, FloatArray>()
        val va = d.getJSONArray("voix")
        for (i in 0 until va.length()) {
            val v = va.getJSONObject(i)
            val emp = v.optJSONArray("empreinte") ?: continue
            empreintes[v.getInt("loc")] = FloatArray(emp.length()) { emp.getDouble(it).toFloat() }
        }
        val calcul = o.getJSONObject("calcul")
        val r = Resultat(
            guid = e.guid, date = System.currentTimeMillis(), profil = "serveur ${calcul.optString("machine")}",
            seg = calcul.optString("segmentation", "seg-pyannote"), emb = calcul.optString("empreintes", "emb-titanet-s"),
            seuil = calcul.optDouble("seuil", 0.80).toFloat(), coeurs = calcul.optInt("coeurs"),
            dureeAudioS = dureeMs / 1000f, decodageS = 0f, chargementS = 0f,
            diarisationS = calcul.optJSONObject("duree_s")?.optDouble("diarisation", 0.0)?.toFloat() ?: 0f,
            batterieDebut = 0, batterieFin = 0,
            segments = segs, voix = voix, pubs = if (conference) emptyList() else Analyse.pubs(segs, voix, dureeMs),
            empreintes = empreintes, conference = conference,
        )
        Diarisation.sauver(c, r)
        Noms.effacer(c, e.guid)
        o.optJSONObject("noms")?.let { n ->
            n.keys().forEach { k ->
                val x = n.getJSONObject(k)
                Noms.ecrire(c, e.guid, k.toInt(), x.getString("nom"), auto = x.optString("origine") == "memoire", score = x.optDouble("ressemblance", 1.0).toFloat())
            }
        }
        val pa = o.getJSONObject("transcription").optJSONArray("phrases")
        if (pa != null && pa.length() > 0) {
            val phrases = (0 until pa.length()).map { i ->
                val p = pa.getJSONArray(i)
                Phrase(p.getInt(0), p.getInt(1), p.getInt(2), p.getString(3))
            }
            Transcriptions.sauver(
                c, Transcription(e.guid, System.currentTimeMillis(), o.getJSONObject("transcription").optString("modele", "asr-whisper-turbo"), 0f, phrases)
            )
        }
        Player.oublierFin()
        true
    }.getOrElse { false }

    // ---- déposer ce qui a été calculé ici ----------------------------------------

    /** Le résultat au format podnotes/1, tel que le PC et le serveur l'écrivent. */
    private fun versPartage(c: Context, src: Source, e: Episode, r: Resultat, t: Transcription?, audio: File): JSONObject {
        val ep = JSONObject().put("guid", e.guid).put("code", code(e.guid))
            .put("emission", src.nom).put("emission_id", src.id).put("flux", src.flux)
            .put("titre", e.titre).put("titre_rss", e.titreBrut).put("date", Store.jourIso(e.date))
            .put("partie", e.partie).put("repere", if (src.parties && e.partie > 0) "Partie ${e.partie}" else JSONObject.NULL)
            .put("duree_rss_s", e.dureeSec).put("resume_rss", e.resume).put("url_mp3", e.url)
            .put("fichier", nomDeBase(src, e) + ".mp3")
        e.animateur?.let { ep.put("animateur", it) }
        if (e.invites.isNotEmpty()) {
            val inv = JSONArray()
            e.invites.forEach { inv.put(JSONObject().put("nom", it.nom).put("fonction", it.fonction)) }
            ep.put("invites", inv)
        }
        val segs = JSONArray()
        r.segments.forEach { segs.put(JSONArray().put(it.debutMs).put(it.finMs).put(it.loc)) }
        val voix = JSONArray()
        r.voix.forEach { v ->
            val o = JSONObject().put("loc", v.loc).put("temps_s", v.tempsS.toDouble()).put("nb", v.nb)
                .put("minutes", v.minutes).put("recurrente", v.recurrente)
            r.empreintes[v.loc]?.let { emp ->
                val a = JSONArray()
                emp.forEach { a.put(Math.round(it * 1_000_000f) / 1_000_000.0) }
                o.put("empreinte", a)
            }
            voix.put(o)
        }
        val pubs = JSONArray()
        r.pubs.forEach { pubs.put(JSONArray().put(it.debutMs).put(it.finMs).put(it.nbVoix)) }
        val noms = JSONObject()
        Noms.details(c, e.guid).forEach { (loc, n) ->
            noms.put(loc.toString(), JSONObject().put("nom", n.nom).put("origine", if (n.auto) "memoire" else "auditeur").put("ressemblance", n.score.toDouble()))
        }
        val phrases = JSONArray()
        t?.phrases?.forEach { phrases.put(JSONArray().put(it.debutMs).put(it.finMs).put(it.loc).put(it.texte)) }
        return JSONObject()
            .put("format", "podnotes/1")
            .put("episode", ep)
            .put("audio", JSONObject().put("fichier", nomDeBase(src, e) + ".mp3").put("octets", audio.length()).put("duree_ms", (r.dureeAudioS * 1000).toInt()))
            .put(
                "calcul", JSONObject().put("machine", "telephone").put("outil", "PodNotes ${BuildConfig.VERSION_NAME}")
                    .put("date", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.FRANCE).format(java.util.Date()))
                    .put("segmentation", r.seg).put("empreintes", r.emb).put("seuil", r.seuil.toDouble()).put("coeurs", r.coeurs)
                    .put("transcription", t?.modele ?: JSONObject.NULL)
                    .put("duree_s", JSONObject().put("diarisation", r.diarisationS.toDouble()).put("transcription", (t?.calculS ?: 0f).toDouble()))
            )
            .put("diarisation", JSONObject().put("segments", segs).put("voix", voix).put("pubs", pubs))
            .put("noms", noms)
            .put("transcription", JSONObject().put("modele", t?.modele ?: JSONObject.NULL).put("phrases", phrases))
    }

    /**
     * Dépose le calcul de cet épisode : le résultat, le texte lisible, les voix apprises, et le MP3
     * si le NAS ne l'a pas (en Wi-Fi). Silencieux : un dépôt raté ne doit jamais gêner l'écoute.
     */
    fun deposerEpisode(c: Context, src: Source, e: Episode, r: Resultat, t: Transcription?) {
        if (!actif(c) || !deposer(c)) return
        runCatching {
            val audio = Store.fichierAudio(c, src, e)
            val entree = entree(c, e.guid)
            val emission = entree?.emission ?: src.nom
            val base = entree?.base ?: nomDeBase(src, e)
            val o = versPartage(c, src, e, r, t, audio)
            envoyer(c, url(c, "emissions", emission, "$base.podnotes.json"), o.toString().toByteArray(), "application/json")
            if (t != null) {
                val txt = Transcriptions.texteExport(c, src, e, r, t, Store.notes(c, e.guid))
                envoyer(c, url(c, "emissions", emission, "$base.txt"), txt.toByteArray(), "text/plain; charset=utf-8")
            }
            if (entree?.mp3 != true && audio.length() > 0 && deposerMp3(c) && wifi(c)) {
                envoyer(c, url(c, "emissions", emission, "$base.episode.json"), o.getJSONObject("episode").put("format", "podnotes-episode/1").toString().toByteArray(), "application/json")
                envoyerFichier(c, url(c, "emissions", emission, "$base.mp3"), audio, "audio/mpeg")
            }
            deposerVoix(c)
            index(c, forcer = true)
        }
    }

    /**
     * Les voix vont dans les deux sens : celles nommées ici montent sur le NAS, celles du PC et du
     * serveur descendent. Appelée au démarrage de l'application et depuis les réglages.
     */
    fun synchroniserVoix(c: Context) {
        if (!actif(c)) return
        if (deposer(c)) deposerVoix(c)
        rafraichirVoix(c)
    }

    /** Les voix apprises sur le téléphone, pour que le PC et le serveur les reconnaissent aussi. */
    fun deposerVoix(c: Context) {
        if (!actif(c) || !deposer(c)) return
        runCatching {
            val a = JSONArray()
            VoixConnues.toutes(c).forEach { v ->
                val vec = JSONArray()
                v.vecteur.forEach { vec.put(Math.round(it * 1_000_000f) / 1_000_000.0) }
                a.put(JSONObject().put("nom", v.nom).put("emb", v.emb).put("vecteur", vec).put("episodes", v.episodes).put("maj", v.maj))
            }
            val o = JSONObject().put("format", "podnotes-voix/1").put("machine", "telephone").put("voix", a)
            envoyer(c, url(c, "voix", "telephone.json"), o.toString().toByteArray(), "application/json")
        }
    }

    /** Les voix apprises sur les autres machines, gardées en copie locale pour le mode hors ligne. */
    private fun fichierVoixPartagees(c: Context) = File(c.filesDir, "voix_partagees.json")

    fun rafraichirVoix(c: Context) {
        if (!actif(c)) return
        runCatching {
            val out = JSONArray()
            for ((nom, _) in noms(c, url(c, "voix") + "/")) {
                if (!nom.endsWith(".json") || nom == "telephone.json") continue
                val o = JSONObject(lire(c, url(c, "voix", nom)))
                val a = o.optJSONArray("voix") ?: continue
                for (i in 0 until a.length()) out.put(a.getJSONObject(i))
            }
            fichierVoixPartagees(c).writeText(out.toString())
        }
    }

    /** Voix venues du PC et du serveur, fusionnées par nom dans la mémoire des voix au moment de reconnaître. */
    fun voixPartagees(c: Context): List<VoixConnue> = runCatching {
        val a = JSONArray(fichierVoixPartagees(c).readText())
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val v = o.getJSONArray("vecteur")
            VoixConnue(o.getString("nom"), o.getString("emb"), FloatArray(v.length()) { v.getDouble(it).toFloat() }, o.optInt("episodes", 1), o.optLong("maj"))
        }
    }.getOrElse { emptyList() }

    // ---- demandes au serveur et fichiers du téléphone -----------------------------------

    /** Texte d'un fichier du dossier partagé, ou exception réseau. */
    fun lireFichier(c: Context, vararg chemin: String): String = lire(c, url(c, *chemin))

    /** Entrée de l'index relue sur le serveur maintenant, sans attendre les 10 minutes du cache. */
    fun entreeFraiche(c: Context, guid: String): Entree? = index(c, forcer = true)[code(guid)]

    /**
     * « Transcrire sur le serveur » : la fiche de l'épisode est déposée avec "demande" ; le serveur va chercher
     * le MP3 lui-même, le calcule avant tout le reste, et le téléphone récupère le résultat.
     */
    fun demanderCalcul(c: Context, src: Source, e: Episode) {
        // la mémoire est transcrite d'office par le serveur : surtout ne pas écraser sa fiche (adresse de la vidéo)
        if (src.type == Memoire.TYPE) return
        val deja = entree(c, e.guid)
        val base = deja?.base ?: nomDeBase(src, e)
        val emission = deja?.emission ?: src.nom
        val fiche = JSONObject()
            .put("format", "podnotes-episode/1").put("guid", e.guid).put("code", code(e.guid))
            .put("emission", src.nom).put("emission_id", src.id).put("flux", src.flux)
            .put("titre", e.titre).put("titre_rss", e.titreBrut).put("date", Store.jourIso(e.date))
            .put("partie", e.partie).put("repere", if (src.parties && e.partie > 0) "Partie ${e.partie}" else JSONObject.NULL)
            .put("duree_rss_s", e.dureeSec).put("resume_rss", e.resume).put("url_mp3", e.url)
            .put("fichier", "$base.mp3")
            .put("demande", "telephone")
            .put("demande_le", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.FRANCE).format(java.util.Date()))
        e.animateur?.let { fiche.put("animateur", it) }
        if (e.invites.isNotEmpty()) {
            val inv = JSONArray()
            e.invites.forEach { inv.put(JSONObject().put("nom", it.nom).put("fonction", it.fonction)) }
            fiche.put("invites", inv)
        }
        envoyer(c, url(c, "emissions", emission, "$base.episode.json"), fiche.toString().toByteArray(), "application/json")
        index(c, forcer = true)
    }

    /** Les abonnements du téléphone, avec la case « serveur », pour que le serveur télécharge et transcrive de lui-même. */
    fun publierAbonnements(c: Context) {
        if (!actif(c) || !deposer(c)) return
        runCatching {
            val a = JSONArray()
            (Sources.TOUTES + Sources.RETIREES).forEach { s ->
                val actif = Sources.TOUTES.any { it.id == s.id }
                val o = JSONObject().put("id", s.id).put("nom", s.nom).put("diffuseur", s.diffuseur).put("type", s.type)
                    .put("actif", actif)
                if (s.type == RadioFrance.TYPE) o.put("url", s.flux) else o.put("flux", s.flux)
                val coche = Sources.serveur(s.id)
                o.put("serveur", coche != null && actif)
                coche?.let { o.put("serveur_depuis", it) }
                if (s.parties) o.put("parties", true)
                s.exclure?.let { o.put("exclure", it.pattern) }
                s.prefixe?.let { o.put("prefixe", it.pattern) }
                a.put(o)
            }
            val o = JSONObject().put("format", "podnotes-abonnements/1").put("emissions", a)
            envoyer(c, url(c, "telephone", "abonnements.json"), o.toString().toByteArray(), "application/json")
        }
    }

    /** Les personnes suivies, pour la recherche de chaque matin sur le serveur. */
    fun publierPersonnes(c: Context) {
        if (!actif(c) || !deposer(c)) return
        runCatching {
            val a = JSONArray()
            Personnes.suivies(c).forEach { a.put(JSONObject().put("nom", it.nom).put("depuis", it.depuis)) }
            val o = JSONObject().put("format", "podnotes-personnes/1").put("personnes", a)
            envoyer(c, url(c, "telephone", "personnes.json"), o.toString().toByteArray(), "application/json")
        }
    }

    /** Sauvegarde de l'état du téléphone sur le serveur (sans clé ni MP3). */
    fun envoyerSauvegarde(c: Context, contenu: ByteArray) {
        envoyer(c, url(c, "telephone", "sauvegarde.json"), contenu, "application/json")
    }

    /** Les noms donnés aux voix d'un épisode, envoyés à chaque changement (voir EnvoiNoms). */
    fun envoyerNoms(c: Context, guid: String, contenu: ByteArray) {
        envoyer(c, url(c, "telephone", "noms", "${code(guid)}.json"), contenu, "application/json")
    }

    /** Les remarques d'un épisode, envoyées à chaque changement (voir EnvoiRemarques). */
    fun envoyerRemarques(c: Context, guid: String, contenu: ByteArray) {
        envoyer(c, url(c, "telephone", "remarques", "${code(guid)}.json"), contenu, "application/json")
    }

    /** Vérification depuis les réglages : ce que le dossier contient, ou l'erreur exacte. */
    fun verifier(c: Context): String {
        val m = relever(c)
        val avecTexte = m.values.count { it.resultat }
        val envoyees = VoixConnues.toutes(c).size
        val depot = if (!deposer(c)) "dépôt éteint" else if (envoyees == 0) "aucune voix à envoyer" else "$envoyees voix envoyée(s) d'ici"
        val autres = voixPartagees(c).size
        return "${m.size} épisode(s), dont $avecTexte déjà transcrit(s) · $depot · $autres voix venue(s) du PC ou du serveur"
    }
}

/**
 * Épisodes dont le calcul a été demandé au serveur depuis ce téléphone : leur résultat est récupéré dès qu'il
 * apparaît sur le serveur (à l'ouverture de l'application et de l'épisode), avec une notification.
 */
object Demandes {
    private fun p(c: Context) = c.getSharedPreferences("demandes", Context.MODE_PRIVATE)

    fun noter(c: Context, guid: String) = p(c).edit().putLong(guid, System.currentTimeMillis()).apply()
    fun depuis(c: Context, guid: String): Long = p(c).getLong(guid, 0L)
    fun oublier(c: Context, guid: String) = p(c).edit().remove(guid).apply()
    fun liste(c: Context): Set<String> = p(c).all.keys

    /** Un résultat arrivé ? On le récupère (un à la fois : le service ne fait qu'un calcul à la fois). Réseau. */
    fun verifier(c: Context): Boolean {
        if (!Partage.actif(c) || Diarisation.enCours() || liste(c).isEmpty()) return false
        val idx = Partage.index(c, forcer = true)
        for (guid in liste(c)) {
            if (Diarisation.existe(c, guid)) {
                oublier(c, guid)
                continue
            }
            // une demande restée sans suite plus de 3 jours est abandonnée : le bouton reviendra
            if (System.currentTimeMillis() - depuis(c, guid) > 3 * 86_400_000L) {
                oublier(c, guid)
                continue
            }
            if (idx[Partage.code(guid)]?.resultat == true && Catalogue.trouver(c, guid) != null) {
                oublier(c, guid)
                DiarisationService.lancer(c, guid)
                return true
            }
        }
        return false
    }
}
