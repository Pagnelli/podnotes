package org.agnelli.podnotes

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Personnes suivies (décision du 23/09/2026) : on s'abonne à une personne comme à une émission,
 * et PodNotes montre les épisodes où elle apparaît, toutes émissions confondues.
 *
 * Trois sources, du plus sûr au plus large :
 *  - Radio France, par l'API : les invités et animateurs sont nommés avec leur rôle ;
 *  - les émissions suivies (déjà en mémoire, sans réseau) : nom dans le titre, la présentation, les invités ;
 *  - le catalogue public des épisodes de podcasts, recherche par nom.
 * Le serveur fait la même recherche chaque matin (personnes/trouvailles.json) et prévient sur Discord ;
 * le téléphone la refait à la demande.
 */
object Personnes {
    data class Suivie(val nom: String, val depuis: String)

    data class Trouvaille(
        val personne: String, val role: String, val emission: String, val diffuseur: String,
        val titre: String, val date: Long, val urlMp3: String, val guid: String, val flux: String,
        val type: String, val resume: String, val dureeS: Int, val animateur: String?, val invites: List<String>,
        /** Quand PodNotes l'a vue pour la première fois : sert à la tuile « nouvelles apparitions ». */
        val vuLe: Long,
    )

    private fun fichierSuivies(c: Context) = File(c.filesDir, "personnes.json")
    private fun fichierTrouvailles(c: Context) = File(c.filesDir, "trouvailles.json")
    private fun prefs(c: Context) = c.getSharedPreferences("personnes", Context.MODE_PRIVATE)

    // ---- la liste des personnes suivies ----------------------------------------------

    fun suivies(c: Context): List<Suivie> = runCatching {
        val a = JSONArray(fichierSuivies(c).readText())
        (0 until a.length()).map { val o = a.getJSONObject(it); Suivie(o.getString("nom"), o.optString("depuis")) }
    }.getOrElse { emptyList() }

    private fun sauverSuivies(c: Context, l: List<Suivie>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("nom", it.nom).put("depuis", it.depuis)) }
        fichierSuivies(c).writeText(a.toString())
        Thread { Partage.publierPersonnes(c) }.start()
    }

    @Synchronized
    fun suivre(c: Context, nom: String) {
        val n = nom.trim().replace(Regex("\\s+"), " ")
        if (n.length < 3 || suivies(c).any { cle(it.nom) == cle(n) }) return
        val jour = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.FRANCE).format(java.util.Date())
        sauverSuivies(c, suivies(c) + Suivie(n, jour))
    }

    @Synchronized
    fun oublier(c: Context, nom: String) {
        sauverSuivies(c, suivies(c).filter { it.nom != nom })
        ecrireTrouvailles(c, trouvailles(c).filter { it.personne != nom })
    }

    /** Minuscules, sans accents ni tirets, entouré d'espaces : « Jean-Marc » = « jean marc ». */
    fun cle(s: String) = " " + RadioFrance.simple(s).replace(Regex("[^a-z0-9]+"), " ").trim() + " "

    // ---- les épisodes trouvés -------------------------------------------------------

    fun trouvailles(c: Context): List<Trouvaille> = runCatching { lire(JSONArray(fichierTrouvailles(c).readText())) }.getOrElse { emptyList() }

    fun de(c: Context, nom: String) = trouvailles(c).filter { it.personne == nom }.sortedByDescending { it.date }

    /** Apparitions arrivées depuis la dernière fois qu'on a regardé : la tuile temporaire de l'accueil. */
    fun nouvelles(c: Context): List<Trouvaille> {
        val vu = prefs(c).getLong("vu_jusqu_a", 0L)
        return trouvailles(c).filter { it.vuLe > vu }.sortedByDescending { it.date }
    }

    fun marquerVues(c: Context) {
        val max = trouvailles(c).maxOfOrNull { it.vuLe } ?: System.currentTimeMillis()
        prefs(c).edit().putLong("vu_jusqu_a", maxOf(max, prefs(c).getLong("vu_jusqu_a", 0L))).apply()
    }

    /**
     * Relit ce que le serveur a trouvé et refait la recherche sur le téléphone ; appel réseau, hors du fil principal.
     * `local` : aussi la recherche faite ici (plus lente), sinon seulement la liste du serveur.
     */
    @Synchronized
    fun rafraichir(c: Context, local: Boolean): Int {
        val personnes = suivies(c)
        if (personnes.isEmpty()) return 0
        val anciennes = trouvailles(c)
        val connues = anciennes.associateBy { it.personne to it.guid }.toMutableMap()
        // personne tout juste suivie : ses apparitions passées ne sont pas des nouveautés pour la tuile
        val nouveauxSuivis = personnes.map { it.nom }.filter { !prefs(c).getBoolean("cherche:$it", false) }.toSet()
        val maintenant = System.currentTimeMillis()
        val nouvelles = mutableListOf<Trouvaille>()
        fun ajouter(t: Trouvaille) {
            val k = t.personne to t.guid
            if (k in connues || connues.values.any { it.personne == t.personne && it.urlMp3 == t.urlMp3 }) return
            val v = t.copy(vuLe = if (t.personne in nouveauxSuivis) 0L else maintenant)
            connues[k] = v
            nouvelles.add(v)
        }
        if (Partage.actif(c)) {
            runCatching { lire(JSONObject(Partage.lireFichier(c, "personnes", "trouvailles.json")).optJSONArray("trouvailles") ?: JSONArray()) }
                .getOrNull()?.forEach { ajouter(it) }
        }
        // sans serveur, la recherche du téléphone remplace celle du matin : au plus toutes les 6 heures
        val auto = !Partage.actif(c) && maintenant - prefs(c).getLong("derniere_recherche", 0L) > 6 * 3_600_000L
        if (local || auto) {
            prefs(c).edit().putLong("derniere_recherche", maintenant).apply()
            val suivies = personnes.map { it.nom to cle(it.nom) }
            dansLesEmissions(c, suivies).forEach { ajouter(it) }
            runCatching { dansRadioFrance(suivies) }.getOrNull()?.forEach { ajouter(it) }
            suivies.forEach { (nom, k) -> runCatching { dansLeCatalogue(nom, k) }.getOrNull()?.forEach { ajouter(it) } }
        }
        val limite = maintenant - 60 * 86_400_000L
        ecrireTrouvailles(c, connues.values.filter { it.date >= limite && personnes.any { p -> p.nom == it.personne } })
        if (local || auto || Partage.actif(c)) {
            val ed = prefs(c).edit()
            nouveauxSuivis.forEach { ed.putBoolean("cherche:$it", true) }
            ed.apply()
        }
        return nouvelles.count { it.vuLe > 0 }
    }

    /** Les émissions déjà chargées sur le téléphone : aucun appel réseau. */
    private fun dansLesEmissions(c: Context, suivies: List<Pair<String, String>>): List<Trouvaille> {
        val depuis = System.currentTimeMillis() - 7 * 86_400_000L
        val out = mutableListOf<Trouvaille>()
        for (s in Sources.TOUTES) for (e in Catalogue.episodes(c, s)) {
            if (e.date < depuis) continue
            val dedans = cle(e.titre + " " + e.resume + " " + (e.animateur ?: "") + " " + e.invites.joinToString(" ") { it.nom })
            for ((nom, k) in suivies) {
                if (!dedans.contains(k)) continue
                val role = when {
                    e.invites.any { cle(it.nom) == k } -> "invité"
                    e.animateur?.let { cle(it) == k } == true -> "à l'antenne"
                    else -> "cité"
                }
                out.add(Trouvaille(nom, role, s.nom, s.diffuseur, e.titre, e.date, e.url, e.guid, s.flux, s.type, e.resume, e.dureeSec,
                    e.animateur, e.invites.map { it.nom }, 0L))
            }
        }
        return out
    }

    private val ROLES = mapOf("guest" to "invité", "staff" to "à l'antenne", "author" to "auteur", "producer" to "production", "tag" to "cité")

    /** Deux derniers jours de toutes les chaînes nationales de Radio France (le serveur en fait trois). */
    private fun dansRadioFrance(suivies: List<Pair<String, String>>): List<Trouvaille> {
        if (!RadioFrance.disponible()) return emptyList()
        val fin = System.currentTimeMillis() / 1000
        val out = mutableListOf<Trouvaille>()
        for (ch in RadioFrance.CHAINES.filter { it.code in setOf("FRANCEINTER", "FRANCECULTURE", "FRANCEINFO", "FRANCEMUSIQUE", "MOUV") }) {
            var apres: String? = null
            for (page in 0 until 20) {
                val v = JSONObject().put("c", ch.code).put("a", fin - 2 * 86_400).put("b", fin).put("apres", apres ?: JSONObject.NULL)
                val d = runCatching {
                    RadioFrance.requete(
                        "query(\$c: StationsEnum!, \$a: Int, \$b: Int, \$apres: String) { diffusions(station: \$c, start: \$a, end: \$b, first: 100, after: \$apres) " +
                            "{ edges { cursor node { id title standFirst url published_date podcastEpisode { url duration } show { title url } " +
                            "personalitiesConnection { edges { relation node { name } } } } } } }", v,
                    )
                }.getOrNull() ?: break
                val bords = d.optJSONObject("diffusions")?.optJSONArray("edges") ?: JSONArray()
                for (i in 0 until bords.length()) {
                    val n = bords.getJSONObject(i).getJSONObject("node")
                    val e = RadioFrance.vers(n, Sources.TROUVAILLES.id) ?: continue
                    val pers = RadioFrance.personnes(n)
                    val texte = cle(e.titre + " " + e.resume)
                    for ((nom, k) in suivies) {
                        val role = pers.firstOrNull { cle(it.second) == k }?.let { ROLES[it.first] ?: it.first }
                            ?: if (texte.contains(k)) "cité" else continue
                        val show = n.optJSONObject("show")
                        out.add(Trouvaille(nom, role, show?.optString("title") ?: ch.nom, ch.nom, e.titre, e.date, e.url, e.guid,
                            show?.optString("url") ?: "", RadioFrance.TYPE, e.resume, e.dureeSec, e.animateur, e.invites.map { it.nom }, 0L))
                    }
                }
                if (bords.length() < 100) break
                apres = bords.getJSONObject(bords.length() - 1).getString("cursor")
            }
        }
        return out
    }

    /** Recherche d'épisodes par nom dans le catalogue public ; on ne garde que ceux qui citent vraiment la personne. */
    private fun dansLeCatalogue(nom: String, k: String): List<Trouvaille> {
        val adresse = "https://itunes.apple.com/search?media=podcast&entity=podcastEpisode&country=FR&limit=50&term=" +
            URLEncoder.encode(nom, "UTF-8")
        val cx = URL(adresse).openConnection() as HttpURLConnection
        cx.connectTimeout = 15_000
        cx.readTimeout = 20_000
        cx.setRequestProperty("User-Agent", "PodNotes/${BuildConfig.VERSION_NAME} (Android)")
        val texte = try {
            cx.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            cx.disconnect()
        }
        val depuis = System.currentTimeMillis() - 7 * 86_400_000L
        val a = JSONObject(texte).optJSONArray("results") ?: return emptyList()
        val iso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        val out = mutableListOf<Trouvaille>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            val date = runCatching { iso.parse(o.optString("releaseDate"))?.time }.getOrNull() ?: continue
            val mp3 = o.optString("episodeUrl")
            val flux = o.optString("feedUrl")
            if (date < depuis || !mp3.startsWith("http") || !flux.startsWith("http")) continue
            val titre = o.optString("trackName")
            val resume = android.text.Html.fromHtml(o.optString("description"), android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim()
            if (!cle("$titre $resume").contains(k)) continue
            out.add(Trouvaille(nom, if (cle(titre).contains(k)) "invité" else "cité", o.optString("collectionName"), "",
                titre, date, mp3, o.optString("episodeGuid").ifBlank { mp3 }, flux, "rss", resume.take(600),
                (o.optLong("trackTimeMillis") / 1000).toInt(), null, emptyList(), 0L))
        }
        return out
    }

    // ---- ouvrir un épisode trouvé ---------------------------------------------------

    /**
     * L'épisode trouvé devient écoutable : celui d'une émission suivie est déjà connu ; sinon il rejoint la
     * source invisible « Personnes suivies », pour être écouté, annoté et transcrit comme les autres.
     */
    fun episode(c: Context, t: Trouvaille): Episode {
        Catalogue.trouver(c, t.guid)?.let { return it }
        val e = Episode(
            guid = t.guid, source = Sources.TROUVAILLES.id, titre = t.titre, titreBrut = t.titre, date = t.date, url = t.urlMp3,
            dureeSec = t.dureeS, animateur = t.animateur, invites = t.invites.map { Invite(it, "") },
            resume = listOf(t.emission, t.resume).filter { it.isNotBlank() }.joinToString(" — "), partie = 0,
        )
        synchronized(this) {
            val l = Catalogue.episodes(c, Sources.TROUVAILLES).filter { it.guid != e.guid } + e
            Store.sauverFlux(c, Sources.TROUVAILLES, Feed.versJson(l.sortedByDescending { it.date }))
        }
        return e
    }

    // ---- fichier ------------------------------------------------------------------

    private fun lire(a: JSONArray): List<Trouvaille> = (0 until a.length()).mapNotNull { i ->
        val o = a.optJSONObject(i) ?: return@mapNotNull null
        val date = o.optLong("date_ms").takeIf { it > 0 }
            ?: runCatching { java.time.OffsetDateTime.parse(o.optString("date")).toInstant().toEpochMilli() }.getOrNull() ?: 0L
        val vu = o.optLong("vu_le_ms").takeIf { it > 0 }
            ?: runCatching { java.time.OffsetDateTime.parse(o.optString("vu_le")).toInstant().toEpochMilli() }.getOrNull() ?: 0L
        val inv = o.optJSONArray("invites")
        Trouvaille(
            o.getString("personne"), o.optString("role"), o.optString("emission"), o.optString("diffuseur"),
            o.optString("titre"), date, o.optString("url_mp3"), o.getString("guid"), o.optString("flux"),
            o.optString("type", "rss"), o.optString("resume"), o.optInt("duree_s"),
            o.optString("animateur").ifBlank { null }.takeIf { !o.isNull("animateur") },
            (0 until (inv?.length() ?: 0)).mapNotNull { k -> inv!!.opt(k).let { x -> (x as? JSONObject)?.optString("nom") ?: x as? String } },
            vu,
        )
    }

    private fun ecrireTrouvailles(c: Context, l: List<Trouvaille>) {
        val a = JSONArray()
        l.sortedByDescending { it.date }.forEach { t ->
            a.put(
                JSONObject().put("personne", t.personne).put("role", t.role).put("emission", t.emission).put("diffuseur", t.diffuseur)
                    .put("titre", t.titre).put("date_ms", t.date).put("url_mp3", t.urlMp3).put("guid", t.guid).put("flux", t.flux)
                    .put("type", t.type).put("resume", t.resume).put("duree_s", t.dureeS).put("animateur", t.animateur ?: JSONObject.NULL)
                    .put("invites", JSONArray(t.invites)).put("vu_le_ms", t.vuLe)
            )
        }
        val f = fichierTrouvailles(c)
        val tmp = File(f.path + ".tmp")
        tmp.writeText(a.toString())
        tmp.renameTo(f)
    }
}
