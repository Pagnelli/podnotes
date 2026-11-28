package org.agnelli.podnotes

import android.content.Context
import android.text.Html
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale

data class Invite(val nom: String, val fonction: String)

data class Episode(
    val guid: String,
    val source: String,
    val titre: String,
    val titreBrut: String,
    val date: Long,
    val url: String,
    val dureeSec: Int,
    val animateur: String?,
    val invites: List<Invite>,
    val resume: String,
    val partie: Int,
)

data class Jour(val cle: String, val date: Long, val parties: List<Episode>)

/**
 * Une émission = un flux RSS.
 * parties : l'émission est découpée en parties dans la journée (Les Experts) ; on les numérote.
 * exclure : épisodes à ignorer (l'intégrale des Experts, qui double les deux parties).
 */
data class Source(
    val id: String,
    val nom: String,
    val diffuseur: String,
    val flux: String,
    val parties: Boolean = false,
    val exclure: Regex? = null,
    val prefixe: Regex? = null,
    /** "rss", ou "radiofrance" : émission lue par l'API Radio France (flux = adresse de l'émission). */
    val type: String = "rss",
)

/**
 * Les émissions de l'auditeur : celles fournies d'origine et celles ajoutées par adresse RSS.
 * Retirer une émission la cache de l'accueil sans rien effacer : elle se réactive telle quelle.
 * L'ordre de l'accueil est celui de la liste des actives.
 */
object Sources {
    val EXPERTS = Source(
        "les-experts", "Les Experts", "BFM Business", "https://feeds.simplecast.com/NBt25pxR",
        parties = true,
        exclure = Regex("^L['’]int[ée]grale", RegexOption.IGNORE_CASE),
        prefixe = Regex("^Les Experts\\s*:\\s*", RegexOption.IGNORE_CASE),
    )

    private val CATALOGUE = listOf(
        EXPERTS,
        Source("c-ce-soir", "C ce soir", "France 5", "https://api.octopus.saooti.com/rss/playlist/502.rss"),
        Source("c-dans-l-air", "C dans l'air", "France 5", "https://api.octopus.saooti.com/rss/playlist/500.rss"),
        Source("face-a-lechypre", "Face à Lechypre", "BFM Business", "https://feeds.simplecast.com/_Lpfa6Nf"),
        Source("angle-eco", "L'angle éco", "RTL", "https://feeds.audiomeans.fr/feed/2c0f0853-d472-44bf-a920-baaa0bcd4c35.xml"),
        Source(
            "billet-politique", "Le Billet politique", "France Culture",
            "https://radiofrance-podcast.net/podcast09/d4463877-caa3-4507-9399-f5eb00fde027/podcast_964b6996-12cb-45fb-8528-61c8188e6990.xml"
        ),
        Source("sismique", "Sismique", "Julien Devaureix", "https://feeds.acast.com/public/shows/9851446c-d9b9-47a2-99a9-26d0a4968cc3"),
    )

    /**
     * Émissions fournies d'origine. Maison : le catalogue, plus la mémoire du serveur lue dans le dossier partagé (1.7).
     * Édition publique : aucune d'office ; le catalogue sert de suggestions à cocher (assistant, accueil vide).
     */
    private val ORIGINE = if (Edition.publique) CATALOGUE else CATALOGUE + Memoire.SOURCE

    /** Suggestions de l'édition publique : émissions du catalogue pas encore suivies ni retirées. */
    val SUGGESTIONS: List<Source> get() = CATALOGUE.filter { s -> (actives + retirees).none { it.id == s.id } }

    /**
     * Source invisible : les épisodes trouvés pour les personnes suivies, dans des émissions auxquelles on
     * n'est pas abonné. Ils s'écoutent, s'annotent et se transcrivent comme les autres.
     */
    val TROUVAILLES = Source("personnes-suivies", "Personnes suivies", "", "")

    @Volatile private var actives: List<Source> = if (Edition.publique) emptyList() else ORIGINE
    @Volatile private var retirees: List<Source> = emptyList()
    /** Émissions cochées « télécharger et transcrire sur le serveur » : id → jour où la case a été cochée. */
    @Volatile private var serveur: Map<String, String> = emptyMap()
    private var app: Context? = null

    /** Émissions affichées sur l'accueil, dans l'ordre choisi. */
    val TOUTES: List<Source> get() = actives
    val RETIREES: List<Source> get() = retirees
    /** Toutes les sources où un épisode peut se trouver, y compris la source invisible des personnes suivies. */
    val PARTOUT: List<Source> get() = actives + retirees + TROUVAILLES

    private fun fichier(c: Context) = File(c.filesDir, "emissions.json")

    @Synchronized
    fun charger(c: Context) {
        app = c.applicationContext
        val f = fichier(c)
        if (!f.exists()) return
        try {
            val o = JSONObject(f.readText())
            val perso = HashMap<String, Source>()
            o.optJSONArray("perso")?.let { a ->
                for (i in 0 until a.length()) {
                    val p = a.getJSONObject(i)
                    perso[p.getString("id")] = Source(
                        p.getString("id"), p.getString("nom"), p.optString("diffuseur"), p.getString("flux"),
                        type = p.optString("type", "rss").ifBlank { "rss" },
                    )
                }
            }
            fun source(id: String) = ORIGINE.firstOrNull { it.id == id } ?: perso[id]
            val act = o.optJSONArray("actives")?.let { a -> (0 until a.length()).mapNotNull { source(a.getString(it)) } }
                ?: if (Edition.publique) emptyList() else ORIGINE
            val ret = o.optJSONArray("retirees")?.let { a -> (0 until a.length()).mapNotNull { source(a.getString(it)) } } ?: emptyList()
            // émission d'origine apparue dans une version plus récente : ajoutée en fin de liste
            // (pas dans l'édition publique : rien n'est imposé)
            val nouvelles = if (Edition.publique) emptyList() else ORIGINE.filter { s -> act.none { it.id == s.id } && ret.none { it.id == s.id } }
            actives = act + nouvelles
            retirees = ret
            serveur = o.optJSONObject("serveur")?.let { m -> m.keys().asSequence().associateWith { m.getString(it) } } ?: emptyMap()
        } catch (e: Exception) {
            actives = if (Edition.publique) emptyList() else ORIGINE
            retirees = emptyList()
        }
    }

    @Synchronized
    private fun sauver(c: Context) {
        val perso = JSONArray()
        (actives + retirees).filter { s -> ORIGINE.none { it.id == s.id } }.forEach {
            perso.put(JSONObject().put("id", it.id).put("nom", it.nom).put("diffuseur", it.diffuseur).put("flux", it.flux).put("type", it.type))
        }
        val coches = JSONObject()
        serveur.forEach { (k, v) -> coches.put(k, v) }
        fichier(c).writeText(
            JSONObject()
                .put("actives", JSONArray(actives.map { it.id }))
                .put("retirees", JSONArray(retirees.map { it.id }))
                .put("perso", perso)
                .put("serveur", coches).toString()
        )
        // le serveur lit les abonnements cochés pour télécharger et transcrire de lui-même
        Thread { Partage.publierAbonnements(c) }.start()
    }

    fun parId(id: String?): Source = PARTOUT.firstOrNull { it.id == id } ?: EXPERTS

    /** Contexte de l'application, pour les sources lues dans le dossier partagé (la mémoire). */
    fun contexte(): Context? = app

    /** Case « télécharger et transcrire sur le serveur » : jour où elle a été cochée, ou null. */
    fun serveur(id: String): String? = serveur[id]

    @Synchronized
    fun changerServeur(c: Context, id: String, coche: Boolean) {
        serveur = if (coche) serveur + (id to java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.FRANCE).format(java.util.Date()))
        else serveur - id
        sauver(c)
    }

    /** Ajoute une émission Radio France (lue par l'API, sans flux RSS) ; appel réseau, hors du fil principal. */
    fun ajouterRadioFrance(c: Context, nom: String, chaine: String, url: String): Source {
        (actives + retirees).firstOrNull { it.flux == url }?.let { s ->
            if (retirees.any { it.id == s.id }) reactiver(c, s.id)
            return s
        }
        val s = Source("rf-" + Integer.toHexString(url.hashCode()), nom, chaine, url, type = RadioFrance.TYPE)
        if (RadioFrance.episodes(s, 5).episodes.isEmpty()) throw IOException("aucun épisode en podcast pour cette émission")
        synchronized(this) {
            actives = actives + s
            sauver(c)
        }
        Catalogue.rafraichir(c, s)
        return s
    }

    @Synchronized
    fun retirer(c: Context, id: String) {
        val s = actives.firstOrNull { it.id == id } ?: return
        actives = actives.filter { it.id != id }
        retirees = listOf(s) + retirees
        sauver(c)
    }

    @Synchronized
    fun reactiver(c: Context, id: String) {
        val s = retirees.firstOrNull { it.id == id } ?: return
        retirees = retirees.filter { it.id != id }
        actives = actives + s
        sauver(c)
    }

    /** Suggestion cochée (édition publique) : l'émission du catalogue rejoint l'accueil. */
    @Synchronized
    fun suivre(c: Context, id: String) {
        if (actives.any { it.id == id }) return
        if (retirees.any { it.id == id }) return reactiver(c, id)
        val s = CATALOGUE.firstOrNull { it.id == id } ?: return
        actives = actives + s
        sauver(c)
    }

    @Synchronized
    fun deplacer(c: Context, id: String, sens: Int) {
        val l = actives.toMutableList()
        val i = l.indexOfFirst { it.id == id }
        val j = i + sens
        if (i < 0 || j !in l.indices) return
        l.add(j, l.removeAt(i))
        actives = l
        sauver(c)
    }

    /** Glisser-déposer : l'émission prend le rang `rang` dans la liste des actives. */
    @Synchronized
    fun deplacerVers(c: Context, id: String, rang: Int) {
        val l = actives.toMutableList()
        val i = l.indexOfFirst { it.id == id }
        if (i < 0) return
        val s = l.removeAt(i)
        l.add(rang.coerceIn(0, l.size), s)
        actives = l
        sauver(c)
    }

    /** Ajoute une émission d'après son adresse RSS ; appel réseau, hors du fil principal. */
    fun ajouter(c: Context, adresse: String): Source {
        val url = adresse.trim()
        if (!url.startsWith("http")) throw IOException("adresse invalide : elle doit commencer par http")
        (actives + retirees).firstOrNull { it.flux == url }?.let { s ->
            if (retirees.any { it.id == s.id }) reactiver(c, s.id)
            return s
        }
        val id = "rss-" + Integer.toHexString(url.hashCode())
        val essai = Source(id, url, "", url)
        val lu = Feed.telecharger(essai, System.currentTimeMillis() - Catalogue.JOURS_INITIAUX * 86_400_000L, Catalogue.EPISODES_INITIAUX)
        if (lu.episodes.isEmpty()) throw IOException("aucun épisode audio trouvé dans ce flux")
        val s = Source(id, lu.titre?.takeIf { it.isNotBlank() } ?: url, lu.auteur ?: "", url)
        synchronized(this) {
            actives = actives + s
            sauver(c)
        }
        Catalogue.rafraichir(c, s)
        return s
    }
}

class FluxLu(val episodes: List<Episode>, val image: String?, val titre: String? = null, val auteur: String? = null)

object Feed {
    private val RFC822 = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US)

    /**
     * Lit le flux en continu et s'arrête au premier épisode antérieur à `depuis` :
     * certains flux pèsent plusieurs mégaoctets et remontent à 2015.
     */
    fun telecharger(src: Source, depuis: Long, minimum: Int = 0): FluxLu {
        if (src.type == RadioFrance.TYPE) return RadioFrance.episodes(src, maxOf(minimum, 20))
        if (src.type == Memoire.TYPE) return Memoire.episodes(Sources.contexte() ?: throw IOException("application pas prête"))
        val brut = mutableListOf<Map<String, String>>()
        var retenus = 0
        var image: String? = null
        var titreFlux: String? = null
        var auteurFlux: String? = null
        val cx = ouvrir(src.flux)
        try {
            cx.inputStream.use { ins ->
                val p = Xml.newPullParser()
                // Android active les espaces de noms par défaut : « itunes:duration » deviendrait
                // « duration », et durée, invités structurés et icônes seraient perdus
                p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                p.setInput(ins, null)
                var cur: MutableMap<String, String>? = null
                var dansImage = false
                var ev = p.eventType
                boucle@ while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        val n = p.name
                        if (n == "item") {
                            cur = HashMap()
                        } else if (cur == null) {
                            // en-tête du flux : nom, auteur et image de l'émission
                            when (n) {
                                "itunes:image" -> if (image == null) image = p.getAttributeValue(null, "href")
                                "image" -> dansImage = true
                                "url" -> if (dansImage && image == null) image = p.nextText().trim()
                                "title" -> if (!dansImage && titreFlux == null) titreFlux = texte(p.nextText())
                                "itunes:author" -> if (auteurFlux == null) auteurFlux = texte(p.nextText())
                            }
                        } else {
                            when (n) {
                                "title", "description", "pubDate", "guid", "itunes:duration", "itunes:summary", "content:encoded" ->
                                    if (!cur.containsKey(n)) cur[n] = p.nextText()
                                "enclosure" -> cur["url"] = p.getAttributeValue(null, "url") ?: ""
                                "podcast:person" -> {
                                    val role = p.getAttributeValue(null, "role") ?: ""
                                    val nom = p.nextText().trim()
                                    if (nom.isNotEmpty()) cur["personne"] = (cur["personne"]?.let { "$it\n" } ?: "") + "$role\t$nom"
                                }
                            }
                        }
                    } else if (ev == XmlPullParser.END_TAG) {
                        if (p.name == "image") dansImage = false
                        if (p.name == "item" && cur != null) {
                            val d = date(cur["pubDate"])
                            // on s'arrête une fois la fenêtre dépassée ET le minimum d'épisodes atteint
                            if (d in 1 until depuis && retenus >= minimum) break@boucle
                            brut.add(cur)
                            if (src.exclure == null || !src.exclure.containsMatchIn(texte(cur["title"]))) retenus++
                            cur = null
                        }
                    }
                    ev = p.next()
                }
            }
        } finally {
            cx.disconnect()
        }
        return FluxLu(construire(src, brut), image, titreFlux, auteurFlux)
    }

    private class Brut(val m: Map<String, String>, val d: Long)

    private fun construire(src: Source, brut: List<Map<String, String>>): List<Episode> {
        val tmp = brut.map { Brut(it, date(it["pubDate"])) }
            .filter { b ->
                b.d > 0 && !b.m["url"].isNullOrEmpty() &&
                    (src.exclure == null || !src.exclure.containsMatchIn(texte(b.m["title"])))
            }
        val out = tmp.map { b ->
            val titreBrut = texte(b.m["title"])
            val html = b.m["description"]?.takeIf { it.isNotBlank() } ?: b.m["content:encoded"] ?: b.m["itunes:summary"] ?: ""
            val resume = texte(html)
            val personnes = (b.m["personne"] ?: "").split("\n").filter { it.contains('\t') }
                .map { val (role, nom) = it.split('\t', limit = 2); Pair(role, nom) }
            val (anim, inv) = Invites.extraire(titreBrut, analyse(html), personnes)
            val g = b.m["guid"]?.trim()
            Episode(
                guid = if (g.isNullOrEmpty()) b.m["url"]!! else g,
                source = src.id,
                titre = nettoyerTitre(src, titreBrut),
                titreBrut = titreBrut,
                date = b.d,
                url = b.m["url"]!!,
                dureeSec = duree(b.m["itunes:duration"]),
                animateur = anim,
                invites = inv,
                resume = resume,
                partie = 0,
            )
        }
        return completerInvites(renumeroter(src, out))
    }

    /** Numérote les parties dans la journée, par ordre de publication. */
    fun renumeroter(src: Source, l: List<Episode>): List<Episode> {
        if (!src.parties) return l.sortedByDescending { it.date }
        val out = mutableListOf<Episode>()
        for ((_, jour) in l.groupBy { Store.jourIso(it.date) }) {
            jour.sortedBy { it.date }.forEachIndexed { i, e -> out.add(e.copy(partie = i + 1)) }
        }
        return out.sortedByDescending { it.date }
    }

    /**
     * Un même sujet publié en plusieurs épisodes le même jour (C dans l'air : l'intégrale,
     * les questions SMS) : les invités ne sont écrits que dans l'un d'eux ; on les partage.
     */
    private fun completerInvites(l: List<Episode>): List<Episode> = l.map { e ->
        if (e.invites.isNotEmpty()) return@map e
        val sujet = e.titre.substringBefore(" - ").trim()
        if (sujet.length < 12) return@map e
        val frere = l.firstOrNull {
            it !== e && it.invites.isNotEmpty() && Store.jourIso(it.date) == Store.jourIso(e.date) &&
                it.titre.substringBefore(" - ").trim() == sujet
        }
        if (frere == null) e else e.copy(invites = frere.invites, animateur = e.animateur ?: frere.animateur)
    }

    fun jours(l: List<Episode>): List<Jour> = l.groupBy { Store.jourIso(it.date) }
        .map { (k, v) -> Jour(k, v.maxOf { it.date }, v.sortedWith(compareBy({ it.partie }, { -it.date }))) }
        .sortedByDescending { it.date }

    fun nettoyerTitre(src: Source, t: String): String {
        var s = t
        src.prefixe?.let { s = s.replace(it, "") }
        return s.replace(Regex("\\s*-\\s*\\d{1,2}/\\d{1,2}\\s*$"), "").trim()
    }

    /** Texte lisible : balises retirées, blancs réduits. */
    private fun texte(s: String?): String =
        Html.fromHtml(s ?: "", Html.FROM_HTML_MODE_LEGACY).toString()
            .replace(' ', ' ').replace('’', '\'').replace(Regex("\\s+"), " ").trim()

    /** Texte pour chercher les invités : chaque retour à la ligne devient un séparateur « - ». */
    private fun analyse(s: String): String =
        Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString()
            .replace(' ', ' ').replace('’', '\'')
            .replace(Regex("\\s*\\n\\s*"), " - ").replace(Regex("[ \\t]+"), " ").trim()

    private fun date(s: String?): Long = try {
        synchronized(RFC822) { RFC822.parse(s!!.trim())!!.time }
    } catch (e: Exception) {
        0L
    }

    private fun duree(s: String?): Int {
        val p = (s ?: "").trim().split(":").mapNotNull { it.toIntOrNull() }
        return when (p.size) {
            3 -> p[0] * 3600 + p[1] * 60 + p[2]
            2 -> p[0] * 60 + p[1]
            1 -> p[0]
            else -> 0
        }
    }

    /** HttpURLConnection ne suit pas toujours les redirections entre hôtes : on les suit à la main. */
    /** `debut` > 0 : reprise d'un téléchargement interrompu ; le serveur répond alors 206, ou 200 s'il ne sait pas reprendre. */
    fun ouvrir(adresse: String, debut: Long = 0, entetes: Map<String, String> = emptyMap()): HttpURLConnection {
        var u = URL(adresse)
        repeat(6) {
            val c = u.openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "PodNotes/${BuildConfig.VERSION_NAME} (Android)")
            entetes.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (debut > 0) c.setRequestProperty("Range", "bytes=$debut-")
            val code = c.responseCode
            if (code == 206) return c
            if (code in 300..399) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc == null) throw IOException("redirection sans destination")
                u = URL(u, loc)
                return@repeat
            }
            if (code != 200) {
                c.disconnect()
                throw IOException("HTTP $code")
            }
            return c
        }
        throw IOException("trop de redirections")
    }

    fun versJson(l: List<Episode>): String {
        val a = JSONArray()
        for (e in l) {
            val inv = JSONArray()
            e.invites.forEach { inv.put(JSONObject().put("nom", it.nom).put("fonction", it.fonction)) }
            a.put(
                JSONObject()
                    .put("guid", e.guid).put("source", e.source).put("titre", e.titre).put("titreBrut", e.titreBrut)
                    .put("date", e.date).put("url", e.url).put("duree", e.dureeSec)
                    .put("animateur", e.animateur ?: JSONObject.NULL)
                    .put("resume", e.resume).put("partie", e.partie).put("invites", inv)
            )
        }
        return a.toString()
    }

    fun depuisJson(s: String, sourceParDefaut: String = Sources.EXPERTS.id): List<Episode> {
        val a = JSONArray(s)
        return (0 until a.length()).map { k ->
            val o = a.getJSONObject(k)
            val ia = o.optJSONArray("invites") ?: JSONArray()
            Episode(
                guid = o.getString("guid"),
                source = o.optString("source").ifEmpty { sourceParDefaut },
                titre = o.getString("titre"),
                titreBrut = o.optString("titreBrut"),
                date = o.getLong("date"),
                url = o.getString("url"),
                dureeSec = o.optInt("duree"),
                animateur = if (o.isNull("animateur")) null else o.optString("animateur"),
                invites = (0 until ia.length()).map { j ->
                    val x = ia.getJSONObject(j)
                    Invite(x.getString("nom"), x.optString("fonction"))
                },
                resume = o.optString("resume"),
                partie = o.optInt("partie", 0),
            )
        }
    }
}

/**
 * Les épisodes connus de chaque émission, accumulés au fil des mises à jour.
 * Première ouverture : les 10 derniers jours. Ensuite, chaque mise à jour ajoute les
 * nouveaux, jusqu'à 100 par émission ; un épisode annoté, diarisé ou téléchargé n'est jamais oublié.
 */
object Catalogue {
    const val JOURS_INITIAUX = 10
    const val EPISODES_INITIAUX = 10
    const val MAXIMUM = 100

    fun episodes(c: Context, src: Source): List<Episode> =
        Store.flux(c, src)?.let { s -> runCatching { Feed.depuisJson(s, src.id) }.getOrNull() } ?: emptyList()

    /** Renvoie la liste à jour et le nombre de nouveaux épisodes. */
    fun rafraichir(c: Context, src: Source): Pair<List<Episode>, Int> {
        val anciens = episodes(c, src)
        val maintenant = System.currentTimeMillis()
        val fenetre = maintenant - JOURS_INITIAUX * 86_400_000L
        // absent longtemps : on remonte jusqu'au dernier épisode connu pour ne pas créer de trou
        var depuis = anciens.maxOfOrNull { it.date }?.let { minOf(fenetre, it - 86_400_000L) } ?: fenetre
        // 0.3.5 : lecture du flux corrigée (durées, invités structurés) ; on relit une fois tout ce qui est en cache
        val prefs = c.getSharedPreferences("catalogue", Context.MODE_PRIVATE)
        val marque = "relu2-${src.id}"
        if (!prefs.getBoolean(marque, false) && anciens.isNotEmpty()) {
            depuis = minOf(depuis, anciens.minOf { it.date } - 86_400_000L)
        }
        // première fois : au moins les 10 dernières publications, et au moins 10 jours
        val lu = Feed.telecharger(src, depuis, if (anciens.size < EPISODES_INITIAUX) EPISODES_INITIAUX else 0)
        lu.image?.let { Icones.memoriser(c, src, it) }
        val parGuid = LinkedHashMap<String, Episode>()
        anciens.forEach { parGuid[it.guid] = it }
        var nouveaux = 0
        lu.episodes.forEach { if (!parGuid.containsKey(it.guid)) nouveaux++; parGuid[it.guid] = it }
        val tries = parGuid.values.sortedByDescending { it.date }
        val gardes = tries.filterIndexed { i, e -> i < MAXIMUM || aDesTraces(c, src, e) }
        val tous = Feed.renumeroter(src, gardes)
        Store.sauverFlux(c, src, Feed.versJson(tous))
        prefs.edit().putBoolean(marque, true).apply()
        return Pair(tous, nouveaux)
    }

    private fun aDesTraces(c: Context, src: Source, e: Episode) =
        Store.notes(c, e.guid).isNotEmpty() || Diarisation.existe(c, e.guid) || Store.estTelecharge(c, src, e)

    fun trouver(c: Context, guid: String?): Episode? {
        if (guid == null) return null
        Player.episode?.let { if (it.guid == guid) return it }
        for (src in Sources.PARTOUT) episodes(c, src).firstOrNull { it.guid == guid }?.let { return it }
        return null
    }
}

/**
 * Les invités ne sont presque jamais dans un champ structuré : chaque éditeur les écrit
 * à sa façon dans la description. Stratégies éprouvées sur les sept flux le 13 septembre 2026 :
 *   - balise <podcast:person> (RTL/Audiomeans)
 *   - prose BFM : « X a reçu A, fonction, B, fonction, dans l'émission… »
 *   - liste à tirets France Télévisions : « - Nicolas RICHOUX - Ancien commandant… »
 *   - titre « Emmanuel Lechypre face à Marc Fiorentino : … »
 *   - « avec Gérard Araud, ancien ambassadeur… » ; « par : Jean Leymarie » ; « invités de Karim Rissouli »
 * L'animateur change d'une émission à l'autre : il est toujours lu, jamais supposé.
 */
object Invites {
    private const val MAJ = "A-ZÀÂÄÇÉÈÊËÎÏÔÖÙÛÜŸ"
    private const val MIN = "a-zàâäçéèêëîïôöùûüÿœ"
    private const val MOT = "[$MAJ][$MIN']+(?:-[$MAJ][$MIN']+)*"
    private const val MAJUS = "[$MAJ][$MAJ'-]*[$MAJ]"

    private val RE_NOM = Regex("^$MOT(?:\\s+(?:de |du |le |la |van |von |d')?$MOT\\.?){1,3}$")
    private val RE_NOM_MAJ = Regex(
        "^(?:(?:Général|Amiral|Colonel|Docteur|Dr|Pr|Professeur|Maître|Me|Monseigneur)\\s+)?" +
            "($MOT(?: $MOT)?)\\s+((?:(?:DE|DU|DES|LE|LA|VAN|VON)\\s+)?$MAJUS(?:[ -]$MAJUS)*)(?![$MIN])\\s*[,:–-]?\\s*(.*)$"
    )
    private val RE_FACE = Regex("^($MOT $MOT) face à ($MOT(?: $MOT){1,2})\\s*:")
    private val RE_AVEC = Regex("\\bavec ($MOT(?: $MOT){1,2}),\\s*([^.]{3,120})")
    private val RE_ANIM = Regex("(?:invités de|présentée? par|par :)\\s*($MOT $MOT)")
    private val RE_PRESENTATION = Regex("PRESENTATION\\s*:\\s*([^-–]+?)\\s*[-–]")
    private val EXCLUS = Regex("^(Les|Le|La|Ce|Cette|Il|Elle|On|BFM)\\b")

    fun extraire(titre: String, desc: String, personnes: List<Pair<String, String>>): Pair<String?, List<Invite>> {
        var animateur: String? = null
        val invites = mutableListOf<Invite>()
        fun ajouter(i: Invite) {
            if (invites.none { it.nom == i.nom }) invites.add(i)
        }

        for ((role, nom) in personnes) {
            if (role.contains("host", ignoreCase = true)) {
                if (animateur == null) animateur = nom
            } else {
                ajouter(Invite(nom, role))
            }
        }
        bfm(desc)?.let { (a, l) ->
            if (animateur == null) animateur = a
            l.forEach { ajouter(it) }
        }
        listeTirets(desc).forEach { ajouter(it) }
        RE_FACE.find(titre)?.let { m ->
            val chroniqueur = m.groupValues[1]
            val precedent = animateur
            if (precedent != null && precedent != chroniqueur) ajouter(Invite(precedent, "présentatrice de la matinale"))
            animateur = chroniqueur
            ajouter(Invite(m.groupValues[2], ""))
        }
        RE_AVEC.find(desc)?.let { ajouter(Invite(it.groupValues[1], it.groupValues[2].trim())) }
        if (animateur == null) animateur = RE_ANIM.find(desc)?.groupValues?.get(1)
        if (animateur == null) animateur = RE_PRESENTATION.find(desc)?.groupValues?.get(1)?.trim()
        val a = animateur
        return Pair(a, invites.filter { it.nom != a })
    }

    private fun bfm(desc: String): Pair<String?, List<Invite>>? {
        val i = desc.indexOf(", dans l'émission")
        if (i < 0) return null
        val avant = desc.substring(0, i)
        var anim: String? = null
        var bloc: String
        val r = avant.lastIndexOf(" a reçu")
        if (r >= 0) {
            bloc = avant.substring(r + 7)
            anim = Regex(",\\s*([^,]+)$").find(avant.substring(0, r))?.groupValues?.get(1)?.trim()
        } else {
            val p = avant.lastIndexOf(" par ")
            if (p < 0) return null
            bloc = avant.substring(p + 5)
        }
        if (anim == null) anim = Regex("présentée? par ([^,]+?)(?:,| sur )").find(desc.substring(i))?.groupValues?.get(1)?.trim()
        bloc = bloc.replace(Regex("\\s+dans (?:leur|sa|son) chronique\\s*$"), "")
        val morceaux = bloc.split(Regex(",\\s*|\\s+et\\s+")).map { it.trim().removePrefix("et ").trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<Invite>()
        var nom: String? = null
        val fonction = mutableListOf<String>()
        for (m in morceaux) {
            if (m.split(Regex("\\s+")).size <= 4 && RE_NOM.matches(m) && !EXCLUS.containsMatchIn(m)) {
                val precedent = nom
                if (precedent != null) out.add(Invite(precedent, fonction.joinToString(", ")))
                nom = m
                fonction.clear()
            } else if (nom != null) {
                fonction.add(m)
            }
        }
        val dernier = nom
        if (dernier != null) out.add(Invite(dernier, fonction.joinToString(", ")))
        return Pair(anim, out)
    }

    private fun listeTirets(desc: String): List<Invite> {
        val out = mutableListOf<Invite>()
        for (brut in desc.split(Regex("\\s[-–]\\s"))) {
            val m = RE_NOM_MAJ.find(brut.replace(Regex("^[-–•\\s]+"), "").trim()) ?: continue
            val nom = "${m.groupValues[1]} ${capitaliser(m.groupValues[2])}"
            var f = m.groupValues[3].replace(Regex("\\s*[-–]\\s*$"), "").trim()
            if (f.length > 160) f = f.take(160).replace(Regex("\\s\\S*$"), "") + "…"
            if (out.none { it.nom == nom }) out.add(Invite(nom, f))
        }
        return out
    }

    private fun capitaliser(s: String): String {
        val b = StringBuilder(s.lowercase(Locale.FRANCE))
        for (i in b.indices) {
            if (i == 0 || b[i - 1] == ' ' || b[i - 1] == '-' || b[i - 1] == '\'') b.setCharAt(i, b[i].uppercaseChar())
        }
        return b.toString()
    }
}

/** Image de chaque émission, réduite et gardée sur le téléphone. */
object Icones {
    private val memoire = HashMap<String, android.graphics.Bitmap?>()

    private fun fichier(c: Context, src: Source) = File(File(c.filesDir, "icones").apply { mkdirs() }, src.id + ".png")

    fun memoriser(c: Context, src: Source, url: String) {
        val prefs = c.getSharedPreferences("icones", Context.MODE_PRIVATE)
        val f = fichier(c, src)
        if (f.exists() && prefs.getString(src.id, null) == url) return
        try {
            val cx = Feed.ouvrir(url)
            val octets = try {
                cx.inputStream.use { it.readBytes() }
            } finally {
                cx.disconnect()
            }
            val bornes = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(octets, 0, octets.size, bornes)
            var echelle = 1
            while (bornes.outWidth / (echelle * 2) >= 192) echelle *= 2
            val bm = android.graphics.BitmapFactory.decodeByteArray(
                octets, 0, octets.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = echelle }
            ) ?: return
            val carre = android.graphics.Bitmap.createScaledBitmap(bm, 192, 192, true)
            f.outputStream().use { carre.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            prefs.edit().putString(src.id, url).apply()
            synchronized(memoire) { memoire.remove(src.id) }
        } catch (e: Exception) {
            // pas d'icône : on affichera l'initiale
        }
    }

    fun image(c: Context, src: Source): android.graphics.Bitmap? = synchronized(memoire) {
        memoire.getOrPut(src.id) {
            val f = fichier(c, src)
            if (f.exists()) android.graphics.BitmapFactory.decodeFile(f.absolutePath) else null
        }
    }
}
