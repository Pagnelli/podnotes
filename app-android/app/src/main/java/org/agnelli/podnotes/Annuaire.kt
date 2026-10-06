package org.agnelli.podnotes

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Une émission trouvée dans un annuaire, avant qu'on l'ajoute. */
data class Trouvee(
    val id: Long,
    val nom: String,
    val auteur: String,
    /** Adresse du flux RSS de l'éditeur : c'est lui qui porte les MP3. */
    val flux: String,
    val image: String?,
    val genre: String?,
    val episodes: Int,
    val provenance: String = "Apple",
    /** "rss", ou "radiofrance" : émission lue par l'API Radio France (flux = adresse de l'émission). */
    val type: String = "rss",
)

data class Thematique(val nom: String, val genreId: Int?)

data class Diffuseur(val nom: String, val auteurs: List<String>, val tele: Boolean = false)

/**
 * Annuaire Apple Podcasts, interrogé sans compte ni clé. Apple n'héberge pas les épisodes :
 * il renvoie l'adresse du flux de l'éditeur, que PodNotes lit comme n'importe quel flux.
 * Les contenus réservés aux abonnés Apple n'ont pas de flux public : ils sont écartés.
 */
object Annuaire {
    val THEMATIQUES = listOf(
        Thematique("Top France", null),
        Thematique("Actualités", 1489),
        Thematique("Économie", 1321),
        Thematique("Société et culture", 1324),
        Thematique("Histoire", 1487),
        Thematique("Sciences", 1533),
        Thematique("Technologies", 1318),
        Thematique("Politique", 1511),
        Thematique("Arts", 1301),
        Thematique("Télé et cinéma", 1309),
        Thematique("Musique", 1310),
        Thematique("Sport", 1545),
        Thematique("Santé", 1307),
        Thematique("Éducation", 1304),
        Thematique("Fiction", 1483),
        Thematique("Faits divers", 1488),
        Thematique("Comédie", 1303),
        Thematique("Religion", 1314),
        Thematique("Enfants", 1305),
        Thematique("Loisirs", 1500),
    )

    /**
     * Les noms d'éditeur tels qu'Apple les affiche. Les chaînes de Radio France ont leur propre rubrique
     * (catalogue de l'API) dès que la clé est présente ; sinon elles restent trouvables ici.
     */
    val DIFFUSEURS get() = listOfNotNull(
        Diffuseur("France Télévisions", listOf("France Télévisions"), tele = true),
        Diffuseur("France Inter", listOf("France Inter")).takeIf { !RadioFrance.disponible() },
        Diffuseur("France Culture", listOf("France Culture")).takeIf { !RadioFrance.disponible() },
        Diffuseur("franceinfo", listOf("franceinfo")).takeIf { !RadioFrance.disponible() },
        Diffuseur("ARTE", listOf("ARTE Radio", "ARTE"), tele = true),
        Diffuseur("RFI · France 24", listOf("RFI", "France 24")),
        Diffuseur("BFM", listOf("BFM Business", "BFMTV")),
        Diffuseur("RMC", listOf("RMC")),
        Diffuseur("Europe 1", listOf("Europe 1")),
        Diffuseur("RTL", listOf("RTL")),
        Diffuseur("Public Sénat · LCP", listOf("Public Sénat", "LCP"), tele = true),
        Diffuseur("France Musique", listOf("France Musique")).takeIf { !RadioFrance.disponible() },
    )

    /** Une émission du catalogue Radio France présentée comme les autres, sans provenance affichée. */
    fun depuisRadioFrance(e: RadioFrance.Emission) = Trouvee(
        id = e.url.hashCode().toLong(), nom = e.titre, auteur = e.chaineNom, flux = e.url, image = null,
        genre = e.themes.take(2).joinToString(" · ").ifBlank { null }, episodes = 0, provenance = "", type = RadioFrance.TYPE,
    )

    /** Radio France d'abord (catalogue du jour, émissions actives), puis Apple, sans doublon de nom. */
    fun fusionner(rf: List<Trouvee>, autres: List<Trouvee>): List<Trouvee> {
        val vus = rf.map { RadioFrance.simple(it.nom).trim() }.toHashSet()
        return rf + autres.filter { RadioFrance.simple(it.nom).trim() !in vus }
    }

    fun rechercher(terme: String): List<Trouvee> {
        val t = terme.trim()
        if (t.isEmpty()) return emptyList()
        return resultats(lire("https://itunes.apple.com/search?media=podcast&entity=podcast&country=FR&limit=60&term=" + enc(t)))
    }

    /** Toutes les émissions d'un diffuseur : recherche par éditeur, puis filtre sur le nom exact. */
    fun diffuseur(d: Diffuseur): List<Trouvee> {
        val vus = HashSet<Long>()
        val out = mutableListOf<Trouvee>()
        for (a in d.auteurs) {
            val l = resultats(
                lire("https://itunes.apple.com/search?media=podcast&entity=podcast&country=FR&limit=200&attribute=authorTerm&term=" + enc(a))
            )
            l.filter { it.auteur.contains(a, ignoreCase = true) && vus.add(it.id) }.forEach { out.add(it) }
        }
        return out
    }

    /** Classement France d'une thématique (ou général) ; le flux RSS s'obtient par une seconde requête groupée. */
    fun classement(th: Thematique): List<Trouvee> {
        val genre = th.genreId?.let { "/genre=$it" } ?: ""
        val entrees = JSONObject(lire("https://itunes.apple.com/fr/rss/toppodcasts/limit=100$genre/json"))
            .optJSONObject("feed")?.optJSONArray("entry") ?: return emptyList()
        val ids = (0 until entrees.length()).mapNotNull {
            entrees.optJSONObject(it)?.optJSONObject("id")?.optJSONObject("attributes")?.optString("im:id")?.toLongOrNull()
        }
        if (ids.isEmpty()) return emptyList()
        val details = resultats(lire("https://itunes.apple.com/lookup?entity=podcast&country=FR&id=" + ids.joinToString(",")))
            .associateBy { it.id }
        // l'ordre du classement est celui de la première liste
        return ids.mapNotNull { details[it] }
    }

    /** Derniers épisodes d'une émission pas encore ajoutée, pour l'aperçu. */
    fun apercu(t: Trouvee): List<Episode> {
        val essai = Source("apercu", t.nom, t.auteur, t.flux, type = t.type)
        return Feed.telecharger(essai, System.currentTimeMillis() - 90 * 86_400_000L, 5).episodes
            .sortedByDescending { it.date }.take(6)
    }

    fun dejaAjoutee(t: Trouvee): Boolean = Sources.TOUTES.any { it.flux == t.flux }

    fun ajouter(c: Context, t: Trouvee): Source =
        if (t.type == RadioFrance.TYPE) Sources.ajouterRadioFrance(c, t.nom, t.auteur, t.flux) else Sources.ajouter(c, t.flux)

    // ---------------------------------------------------------------- réseau

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun lire(adresse: String): String {
        val cx = URL(adresse).openConnection() as HttpURLConnection
        cx.connectTimeout = 15_000
        cx.readTimeout = 20_000
        cx.setRequestProperty("User-Agent", "PodNotes/${BuildConfig.VERSION_NAME} (Android)")
        try {
            if (cx.responseCode != 200) throw IOException("annuaire Apple indisponible (${cx.responseCode})")
            return cx.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            cx.disconnect()
        }
    }

    private fun resultats(json: String): List<Trouvee> {
        val a: JSONArray = JSONObject(json).optJSONArray("results") ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val flux = o.optString("feedUrl")
            if (!flux.startsWith("http")) return@mapNotNull null
            Trouvee(
                id = o.optLong("collectionId"),
                nom = o.optString("collectionName").ifBlank { o.optString("trackName") },
                auteur = o.optString("artistName"),
                flux = flux,
                image = o.optString("artworkUrl600").ifBlank { o.optString("artworkUrl100") }.ifBlank { null },
                genre = o.optString("primaryGenreName").ifBlank { null },
                episodes = o.optInt("trackCount"),
            )
        }
    }
}
