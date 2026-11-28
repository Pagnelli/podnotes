package org.agnelli.podnotes

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer

/**
 * API ouverte de Radio France (GraphQL, clé dans l'en-tête x-token, injectée à la compilation depuis le serveur).
 *
 * Constats du 23/09/2026 : aucune émission n'expose de flux RSS, d'où une source d'un type à part, lue par
 * l'API ; chaque épisode donne les personnes avec leur rôle (invité, animateur…), précieux pour nommer les
 * voix ; l'API refuse une fenêtre de plus de 7 jours. Le catalogue des podcasts actifs est préparé chaque
 * nuit par le serveur (radiofrance/catalogue.json, 3 minutes de requêtes) ; sans serveur, le téléphone ne
 * dresse que la liste d'une chaîne à la fois.
 */
object RadioFrance {
    private const val ADRESSE = "https://openapi.radiofrance.fr/v1/graphql"
    const val TYPE = "radiofrance"

    data class Chaine(val code: String, val nom: String)

    val CHAINES = listOf(
        Chaine("FRANCEINTER", "France Inter"), Chaine("FRANCECULTURE", "France Culture"),
        Chaine("FRANCEINFO", "franceinfo"), Chaine("FRANCEMUSIQUE", "France Musique"),
        Chaine("MOUV", "Mouv'"), Chaine("FIP", "FIP"), Chaine("FRANCEBLEU", "ici"),
    )

    /** Une émission active : au moins un épisode en podcast ces 7 derniers jours. */
    data class Emission(
        val titre: String, val url: String, val chaine: String, val chaineNom: String,
        val description: String, val themes: List<String>, val episodes: Int, val dernier: Long,
    )

    /** Clé saisie par l'auditeur dans Réglages › Émissions (édition publique), chiffrée dans le coffre Android. */
    @Volatile private var cleAuditeur: String = ""

    fun chargerCle(c: Context) {
        cleAuditeur = runCatching { Cles.lire(c, "radiofrance") }.getOrNull().orEmpty()
    }

    fun changerCle(c: Context, v: String) {
        Cles.ecrire(c, "radiofrance", v)
        cleAuditeur = v.trim()
    }

    fun cleSaisie(): Boolean = cleAuditeur.isNotBlank()

    private fun cle(): String = BuildConfig.RADIO_FRANCE.ifBlank { cleAuditeur }

    fun disponible() = cle().isNotBlank()

    fun requete(texte: String, variables: JSONObject = JSONObject()): JSONObject {
        if (!disponible()) throw IOException("clé Radio France absente de cette version")
        val corps = JSONObject().put("query", texte).put("variables", variables).toString().toByteArray()
        val cx = URL(ADRESSE).openConnection() as HttpURLConnection
        cx.connectTimeout = 15_000
        cx.readTimeout = 60_000
        cx.requestMethod = "POST"
        cx.doOutput = true
        cx.setRequestProperty("x-token", cle())
        cx.setRequestProperty("Content-Type", "application/json")
        cx.setRequestProperty("User-Agent", "PodNotes/${BuildConfig.VERSION_NAME} (Android)")
        try {
            cx.outputStream.use { it.write(corps) }
            if (cx.responseCode != 200) throw IOException("Radio France : HTTP ${cx.responseCode}")
            val o = JSONObject(cx.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
            if (!o.has("data") || o.isNull("data")) throw IOException("Radio France : ${o.optJSONArray("errors")?.toString()?.take(200)}")
            return o.getJSONObject("data")
        } finally {
            cx.disconnect()
        }
    }

    // ---- épisodes d'une émission --------------------------------------------------

    private const val CHAMPS = """
        id title standFirst url published_date
        podcastEpisode { url duration }
        show { title url }
        personalitiesConnection { edges { relation node { name } } }
    """

    /** Les derniers épisodes d'une émission Radio France, au format d'un flux lu. */
    fun episodes(src: Source, nombre: Int = 30): FluxLu {
        val d = requete(
            "query(\$u: String!, \$n: Int) { diffusionsOfShowByUrl(url: \$u, first: \$n) { edges { node { $CHAMPS } } } }",
            JSONObject().put("u", src.flux).put("n", nombre),
        )
        val bords = d.optJSONObject("diffusionsOfShowByUrl")?.optJSONArray("edges") ?: JSONArray()
        val out = mutableListOf<Episode>()
        var nomEmission: String? = null
        for (i in 0 until bords.length()) {
            val n = bords.getJSONObject(i).getJSONObject("node")
            nomEmission = nomEmission ?: n.optJSONObject("show")?.optString("title")
            vers(n, src.id)?.let { out.add(it) }
        }
        return FluxLu(out.sortedByDescending { it.date }, null, nomEmission, null)
    }

    /** Une diffusion devenue épisode ; le GUID est le même que celui du serveur (radiofrance:<id>). */
    fun vers(n: JSONObject, source: String): Episode? {
        val mp3 = n.optJSONObject("podcastEpisode")?.optString("url")?.takeIf { it.startsWith("http") } ?: return null
        val pers = personnes(n)
        return Episode(
            guid = "radiofrance:" + n.getString("id"),
            source = source,
            titre = n.optString("title").trim(),
            titreBrut = n.optString("title").trim(),
            date = n.optString("published_date").toLongOrNull()?.times(1000) ?: 0L,
            url = mp3,
            dureeSec = n.optJSONObject("podcastEpisode")?.optInt("duration") ?: 0,
            animateur = pers.firstOrNull { it.first == "staff" }?.second,
            invites = pers.filter { it.first == "guest" }.map { Invite(it.second, "") },
            resume = n.optString("standFirst").trim(),
            partie = 0,
        )
    }

    /** (rôle, nom) : guest = invité, staff = à l'antenne, author, producer, tag = personne citée. */
    fun personnes(n: JSONObject): List<Pair<String, String>> {
        val a = n.optJSONObject("personalitiesConnection")?.optJSONArray("edges") ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val e = a.optJSONObject(i) ?: return@mapNotNull null
            val nom = e.optJSONObject("node")?.optString("name")?.trim().orEmpty()
            if (nom.isBlank()) null else Pair(e.optString("relation"), nom)
        }
    }

    // ---- catalogue des podcasts actifs ---------------------------------------------

    private fun cache(c: Context) = File(c.filesDir, "radiofrance-catalogue.json")

    @Volatile private var memoire: List<Emission>? = null

    /** Catalogue préparé par le serveur (moins de 36 heures), sinon la dernière copie connue. */
    @Synchronized
    fun catalogue(c: Context): List<Emission> {
        memoire?.let { return it }
        val f = cache(c)
        val frais = f.exists() && System.currentTimeMillis() - f.lastModified() < 36 * 3_600_000L
        if (!frais && Partage.actif(c)) {
            runCatching { Partage.lireFichier(c, "radiofrance", "catalogue.json") }.getOrNull()?.let { f.writeText(it) }
        }
        val l = runCatching { lire(JSONObject(f.readText())) }.getOrElse { emptyList() }
        if (l.isNotEmpty()) memoire = l
        return l
    }

    private fun lire(o: JSONObject): List<Emission> {
        val a = o.optJSONArray("emissions") ?: return emptyList()
        return (0 until a.length()).map { i ->
            val e = a.getJSONObject(i)
            val th = e.optJSONArray("themes")
            Emission(
                e.getString("titre"), e.getString("url"), e.optString("chaine"), e.optString("chaine_nom"),
                e.optString("description"), (0 until (th?.length() ?: 0)).map { th!!.getString(it) },
                e.optInt("episodes"), e.optLong("dernier") * 1000,
            )
        }
    }

    /** Émissions actives d'une chaîne : catalogue du serveur, à défaut une semaine d'épisodes lue ici (≈ 30 s). */
    fun parChaine(c: Context, ch: Chaine): List<Emission> {
        val l = catalogue(c).filter { it.chaine == ch.code }
        if (l.isNotEmpty() || !disponible()) return l
        val fin = System.currentTimeMillis() / 1000
        val vues = LinkedHashMap<String, Emission>()
        var apres: String? = null
        repeat(40) {
            val v = JSONObject().put("c", ch.code).put("a", fin - 7 * 86_400 + 60).put("b", fin).put("apres", apres ?: JSONObject.NULL)
            val d = requete(
                "query(\$c: StationsEnum!, \$a: Int, \$b: Int, \$apres: String) { diffusions(station: \$c, start: \$a, end: \$b, first: 100, after: \$apres) " +
                    "{ edges { cursor node { published_date podcastEpisode { url } show { title url standFirst } taxonomiesConnection { edges { node { type title } } } } } } }",
                v,
            )
            val bords = d.optJSONObject("diffusions")?.optJSONArray("edges") ?: JSONArray()
            for (i in 0 until bords.length()) {
                val n = bords.getJSONObject(i).getJSONObject("node")
                val s = n.optJSONObject("show") ?: continue
                if (n.optJSONObject("podcastEpisode")?.optString("url").isNullOrBlank()) continue
                val url = s.optString("url").ifBlank { continue }
                val themes = n.optJSONObject("taxonomiesConnection")?.optJSONArray("edges")?.let { t ->
                    (0 until t.length()).mapNotNull { k -> t.getJSONObject(k).optJSONObject("node")?.takeIf { it.optString("type") == "theme" }?.optString("title") }
                } ?: emptyList()
                val quand = n.optString("published_date").toLongOrNull()?.times(1000) ?: 0L
                val deja = vues[url]
                vues[url] = if (deja == null) {
                    Emission(s.optString("title").trim(), url, ch.code, ch.nom, s.optString("standFirst").trim().take(400), themes, 1, quand)
                } else {
                    deja.copy(themes = (deja.themes + themes).distinct(), episodes = deja.episodes + 1, dernier = maxOf(deja.dernier, quand))
                }
            }
            if (bords.length() < 100) return vues.values.sortedByDescending { it.episodes }
            apres = bords.getJSONObject(bords.length() - 1).getString("cursor")
        }
        return vues.values.sortedByDescending { it.episodes }
    }

    // ---- thématiques : celles de la recherche, alimentées aussi par Radio France ---

    /** Mots des thèmes Radio France rattachés à chaque thématique de la recherche (genre Apple). */
    private val CORRESPONDANCES = mapOf(
        1489 to listOf("info", "monde", "europe", "geopolitique", "etats-unis", "amerique", "proche et moyen-orient", "asie", "russie", "afrique", "international"),
        1321 to listOf("economie", "entreprises", "consommation", "energies", "emploi", "finance"),
        1324 to listOf("societe", "vie quotidienne", "idees", "philosophie"),
        1487 to listOf("histoire"),
        1533 to listOf("sciences", "environnement", "ecologie", "climat"),
        1318 to listOf("tech", "intelligence artificielle", "numerique"),
        1511 to listOf("politique"),
        1301 to listOf("arts", "livres", "litterature", "theatre"),
        1309 to listOf("cinema", "series", "television"),
        1310 to listOf("musique", "jazz", "chanson"),
        1545 to listOf("sport"),
        1307 to listOf("sante", "medecine"),
        1304 to listOf("education"),
        1483 to listOf("fiction"),
        1488 to listOf("faits divers", "justice", "police"),
        1303 to listOf("humour"),
        1314 to listOf("religion", "spiritualite", "christianisme", "islam", "judaisme"),
        1305 to listOf("enfants", "jeunesse"),
        1500 to listOf("voyage", "gastronomie", "cuisine", "jardin", "loisirs"),
    )

    fun simple(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase().replace('–', '-').replace('—', '-')

    fun parTheme(c: Context, genreId: Int?): List<Emission> {
        val mots = CORRESPONDANCES[genreId ?: return emptyList()] ?: return emptyList()
        return catalogue(c).filter { e -> e.themes.any { t -> val s = simple(t); mots.any { s.contains(it) } } }
    }

    fun rechercher(c: Context, terme: String): List<Emission> {
        val t = simple(terme.trim())
        if (t.length < 2) return emptyList()
        return catalogue(c).filter { simple(it.titre).contains(t) || simple(it.description).contains(t) }
    }
}
