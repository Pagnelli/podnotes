package org.agnelli.podnotes

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * `ecoute` : le HTML embarque le lecteur de l'épisode et ses horodatages cliquables.
 * LinkedIn n'a que faire des horodatages : on y cite seulement les personnes.
 */
enum class TypeArticle(val id: String, val nom: String, val consigne: String, val jetons: Int, val ecoute: Boolean) {
    PERSO(
        "perso", "Notes personnelles",
        "des notes personnelles structurées, directes, sans effet de style, environ 600 mots", 1_500, true,
    ),
    BLOG(
        "blog", "Billet de blog",
        "un billet de blog vivant et argumenté, avec un titre accrocheur, des intertitres et une conclusion, environ 1 200 mots", 3_000, true,
    ),
    LINKEDIN(
        "linkedin", "Post LinkedIn rapide",
        "un post LinkedIn rapide et percutant : une accroche en une ligne, 3 ou 4 paragraphes très courts, un avis personnel assumé, " +
            "une question finale, environ 900 caractères", 700, false,
    ),
    LINKEDIN_LONG(
        "linkedin-long", "Post LinkedIn long",
        "un post LinkedIn long et argumenté d'environ 2 500 caractères (jamais plus de 2 900) : une accroche forte en une ligne, " +
            "des paragraphes courts aérés, deux ou trois idées développées avec les arguments des intervenants, un avis personnel assumé, " +
            "une question finale qui invite au débat, sans intertitres", 1_600, false,
    );

    companion object {
        fun parId(id: String?) = entries.firstOrNull { it.id == id } ?: BLOG
    }
}

/** Extrait Wikipédia joint à une demande, avec son adresse pour la citer. */
data class Extrait(val titre: String, val url: String, val texte: String)

/** Ce que l'IA produit pour un épisode, rangé à part des transcriptions. */
object Productions {
    private fun dossier(c: Context, guid: String) = File(File(c.filesDir, "ia"), Store.nomSur(guid)).apply { mkdirs() }

    class Resume(val texte: String, val date: Long, val moteur: String)

    fun resume(c: Context, guid: String): Resume? = runCatching {
        val o = JSONObject(File(dossier(c, guid), "resume.json").readText())
        Resume(o.getString("texte"), o.optLong("date"), o.optString("moteur"))
    }.getOrNull()

    fun sauverResume(c: Context, guid: String, texte: String, moteur: String) {
        File(dossier(c, guid), "resume.json")
            .writeText(JSONObject().put("texte", texte).put("date", System.currentTimeMillis()).put("moteur", moteur).toString())
    }

    fun supprimerResume(c: Context, guid: String) = File(dossier(c, guid), "resume.json").delete()

    fun article(c: Context, guid: String, type: TypeArticle): File? =
        File(dossier(c, guid), "article-${type.id}.html").takeIf { it.exists() }

    /** Le plus récent des articles générés pour cet épisode, tous types confondus. */
    fun dernierArticle(c: Context, guid: String): Pair<TypeArticle, File>? =
        TypeArticle.entries.mapNotNull { t -> article(c, guid, t)?.let { t to it } }.maxByOrNull { it.second.lastModified() }

    fun sauverArticle(c: Context, guid: String, type: TypeArticle, html: String, markdown: String): File {
        File(dossier(c, guid), "article-${type.id}.md").writeText(markdown)
        return File(dossier(c, guid), "article-${type.id}.html").apply { writeText(html) }
    }

    fun articleMarkdown(c: Context, guid: String, type: TypeArticle): String? =
        File(dossier(c, guid), "article-${type.id}.md").takeIf { it.exists() }?.readText()

    /** Dernière instruction libre donnée pour un article : proposée de nouveau la fois suivante. */
    fun derniereInstruction(c: Context): String = c.getSharedPreferences("ia", Context.MODE_PRIVATE).getString("instruction", "")!!
    fun noterInstruction(c: Context, v: String) = c.getSharedPreferences("ia", Context.MODE_PRIVATE).edit().putString("instruction", v.trim()).apply()

    // ---- conversation avec l'IA, gardée par épisode ----------------------------------

    /** Une question posée et sa réponse ; `etat` : "attente", "calcul", "erreur:…" ou null quand c'est fini. */
    data class Echange(val id: Long, val question: String, val reponse: String?, val etat: String?, val date: Long)

    private fun fichierConversation(c: Context, guid: String) = File(dossier(c, guid), "conversation.json")

    @Synchronized
    fun conversation(c: Context, guid: String): List<Echange> = runCatching {
        val a = org.json.JSONArray(fichierConversation(c, guid).readText())
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Echange(
                o.getLong("id"), o.getString("question"),
                if (o.isNull("reponse")) null else o.optString("reponse"),
                if (o.isNull("etat")) null else o.optString("etat"),
                o.optLong("date"),
            )
        }
    }.getOrElse { emptyList() }

    @Synchronized
    private fun sauverConversation(c: Context, guid: String, l: List<Echange>) {
        val a = org.json.JSONArray()
        l.forEach {
            a.put(
                JSONObject().put("id", it.id).put("question", it.question).put("reponse", it.reponse ?: JSONObject.NULL)
                    .put("etat", it.etat ?: JSONObject.NULL).put("date", it.date)
            )
        }
        fichierConversation(c, guid).writeText(a.toString())
    }

    @Synchronized
    fun ajouterQuestion(c: Context, guid: String, question: String): Echange {
        val e = Echange(System.currentTimeMillis(), question.trim(), null, "attente", System.currentTimeMillis())
        sauverConversation(c, guid, conversation(c, guid) + e)
        return e
    }

    @Synchronized
    fun majEchange(c: Context, guid: String, id: Long, maj: (Echange) -> Echange) {
        sauverConversation(c, guid, conversation(c, guid).map { if (it.id == id) maj(it) else it })
    }

    @Synchronized
    fun effacerConversation(c: Context, guid: String) = fichierConversation(c, guid).delete()
}

object Consignes {
    private fun personne(c: Context) = Reglages.donneurOrdre(c).ifBlank { "l'auditeur" }

    private val REGLES_CITATION =
        "Quand tu t'appuies sur l'émission, cite le passage entre guillemets avec son horodatage et le nom de l'intervenant, " +
            "sous la forme « … » ([12:34], Nom). Quand tu t'appuies sur un extrait Wikipédia fourni, indique son adresse entre parenthèses. " +
            "N'invente ni citation, ni chiffre, ni nom : si l'information n'est pas dans l'émission ou les extraits, dis-le. " +
            "Écris en français. Utilise le Markdown simple : ## pour les intertitres, - pour les listes, **gras**."

    /**
     * Transcription entière, par tours de parole : « [mm:ss] Nom : texte ». Les publicités sont signalées,
     * pas transcrites. Les noms viennent de la reconnaissance des voix ou de l'utilisateur.
     */
    fun transcription(c: Context, e: Episode): String? {
        val t = Transcriptions.charger(c, e.guid) ?: return null
        val r = Diarisation.charger(c, e.guid) ?: return null
        val noms = Noms.lire(c, e.guid)
        val src = Sources.parId(e.source)
        val b = StringBuilder()
        b.append("ÉMISSION : ${src.nom} (${src.diffuseur}) — ${e.titre}\n")
        b.append("Date : ${Store.jourIso(e.date)}\n")
        if (!e.animateur.isNullOrBlank()) b.append("Animateur : ${e.animateur}\n")
        if (e.invites.isNotEmpty()) b.append("Invités : " + e.invites.joinToString("; ") { if (it.fonction.isBlank()) it.nom else "${it.nom}, ${it.fonction}" } + "\n")
        if (e.resume.isNotBlank()) b.append("Présentation : ${e.resume.take(1_500)}\n")
        b.append("\nTRANSCRIPTION (horodatage = position dans l'audio) :\n")
        var dernier = Int.MIN_VALUE
        val evts = t.phrases.map { Triple(it.debutMs, 1, it) } + r.pubs.map { Triple(it.debutMs, 0, it) }
        for ((_, genre, x) in evts.sortedWith(compareBy({ it.first }, { it.second }))) {
            if (genre == 0) {
                val p = x as Pub
                b.append("\n[${Store.court(p.debutMs)}–${Store.court(p.finMs)}] (publicité)\n")
                dernier = Int.MIN_VALUE
                continue
            }
            val p = x as Phrase
            if (p.loc != dernier) {
                b.append("\n[${Store.court(p.debutMs)}] ${r.libelle(p.loc, noms)} : ")
                dernier = p.loc
            } else {
                b.append(' ')
            }
            b.append(p.texte)
        }
        return b.toString()
    }

    private val STRUCTURE_RESUME = "Structure attendue :\n" +
        "## En bref\n3 ou 4 phrases.\n" +
        "## Points clés\n5 à 8 puces, chacune avec l'horodatage et qui défend quoi.\n" +
        "## Désaccords et points forts\nLes oppositions entre intervenants, s'il y en a, avec une courte citation."

    fun resume(c: Context, e: Episode, tr: String): Pair<String, String> {
        val systeme = "Tu résumes des émissions de radio et de télévision pour ${personne(c)}. $REGLES_CITATION"
        return Pair(systeme, "$tr\n\n---\nRésume cette émission. $STRUCTURE_RESUME")
    }

    /**
     * Le modèle du téléphone ne peut pas lire une émission d'une heure d'un seul coup : au-delà de
     * PART_MAX caractères, elle est résumée tranche par tranche, puis les notes de tranches sont
     * assemblées en un seul résumé (corrigé le 20/09/2026 — avant, la demande était tronquée en silence).
     */
    const val PART_MAX = 34_000

    /** Découpe la transcription en tranches d'au plus `max` caractères, aux changements d'intervenant. */
    fun decouper(tr: String, max: Int): List<String> {
        if (tr.length <= max) return listOf(tr)
        val parts = mutableListOf<String>()
        val b = StringBuilder()
        for (ligne in tr.lines()) {
            val trop = b.length + ligne.length + 1 > max
            if (b.isNotEmpty() && trop && (ligne.startsWith("[") || b.length >= max)) {
                parts.add(b.toString().trim())
                b.setLength(0)
            }
            b.append(ligne).append('\n')
        }
        if (b.isNotBlank()) parts.add(b.toString().trim())
        return parts
    }

    fun resumePartiel(c: Context, e: Episode, part: String, i: Int, n: Int): Pair<String, String> {
        val systeme = "Tu prépares le résumé d'une émission pour ${personne(c)}, tranche par tranche. $REGLES_CITATION"
        val message = "$part\n\n---\nCeci est la tranche $i sur $n de « ${e.titre} ». Relève ce qu'elle contient " +
            "d'essentiel : 4 à 6 puces, chacune avec son horodatage, qui parle et ce qu'il défend, et les " +
            "désaccords s'il y en a. Seulement les puces, sans introduction ni conclusion."
        return Pair(systeme, message)
    }

    fun resumeAssemble(c: Context, e: Episode, notes: List<String>): Pair<String, String> {
        val systeme = "Tu résumes des émissions de radio et de télévision pour ${personne(c)}. $REGLES_CITATION"
        val corps = notes.mapIndexed { i, n -> "TRANCHE ${i + 1} :\n$n" }.joinToString("\n\n")
        val message = "ÉMISSION : ${e.titre}\n\nNOTES PRISES TRANCHE PAR TRANCHE :\n$corps\n\n---\n" +
            "Écris le résumé de l'émission entière à partir de ces notes, sans rien inventer d'autre. $STRUCTURE_RESUME"
        return Pair(systeme, message)
    }

    fun reponse(c: Context, e: Episode, tr: String, n: Note, extraits: List<Extrait>): Pair<String, String> {
        val qui = personne(c)
        val longueur = ReglagesIA.longueur(c)
        val systeme = "Tu réponds aux remarques que $qui note en écoutant une émission. " +
            "Tu connais toute la transcription. Remets la remarque dans le contexte du passage où elle a été prise, " +
            "puis réponds ${longueur.consigne}. $REGLES_CITATION"
        val web = if (extraits.isEmpty()) "" else "\n\nEXTRAITS WIKIPÉDIA :\n" + extraits.joinToString("\n\n") { "${it.titre} (${it.url}) : ${it.texte}" }
        val message = "$tr$web\n\n---\nREMARQUE DE ${qui.uppercase(Locale.FRANCE)}, prise à [${Store.court(n.tMs)}] :\n« ${n.texte} »\n\nRéponds-lui."
        return Pair(systeme, message)
    }

    /** LinkedIn : on nomme les personnes citées, sans horodatage. */
    private val REGLES_CITATION_SANS_HORODATAGE =
        "Quand tu cites l'émission, mets le passage entre guillemets et nomme l'intervenant, sans aucun horodatage. " +
            "Quand tu t'appuies sur un extrait Wikipédia fourni, indique son adresse. " +
            "N'invente ni citation, ni chiffre, ni nom. Écris en français, en texte simple sans Markdown ni intertitres."

    fun article(
        c: Context, e: Episode, tr: String, notes: List<Note>, type: TypeArticle, extraits: List<Extrait>, instruction: String = "",
    ): Pair<String, String> {
        val qui = personne(c)
        val regles = if (type.ecoute) REGLES_CITATION else REGLES_CITATION_SANS_HORODATAGE
        val systeme = "Tu rédiges, pour $qui, ${type.consigne} à partir d'une émission et de ses remarques personnelles. " +
            "L'article parle de l'émission, mais son angle vient des remarques de $qui. $regles " +
            "Commence par une ligne de titre précédée de #." +
            (if (instruction.isBlank()) "" else " Les consignes particulières de $qui passent avant les indications de format ci-dessus.")
        val rem = notes.filter { it.texte.isNotBlank() }.joinToString("\n") { "- [${Store.court(it.tMs)}] ${it.texte}" }
        val web = if (extraits.isEmpty()) "" else "\n\nEXTRAITS WIKIPÉDIA :\n" + extraits.joinToString("\n\n") { "${it.titre} (${it.url}) : ${it.texte}" }
        val consigne = if (instruction.isBlank()) "" else "\n\nCONSIGNES PARTICULIÈRES DE ${qui.uppercase(Locale.FRANCE)} :\n${instruction.trim()}"
        val message = "$tr$web\n\n---\nREMARQUES DE ${qui.uppercase(Locale.FRANCE)} :\n${rem.ifBlank { "(aucune)" }}$consigne\n\nRédige ${type.consigne}."
        return Pair(systeme, message)
    }

    /**
     * Question libre sur l'épisode : transcription entière, remarques et articles déjà écrits,
     * plus les échanges précédents pour suivre le fil de la conversation.
     */
    fun question(
        c: Context, e: Episode, tr: String, notes: List<Note>, historique: List<Productions.Echange>, question: String, extraits: List<Extrait>,
    ): Pair<String, String> {
        val qui = personne(c)
        val systeme = "Tu discutes avec $qui d'une émission dont tu as la transcription entière, ses remarques, " +
            "et éventuellement les articles déjà rédigés à partir de l'émission. Réponds précisément à la question posée. $REGLES_CITATION"
        val rem = notes.filter { it.texte.isNotBlank() }.joinToString("\n") { "- [${Store.court(it.tMs)}] ${it.texte}" }
        val articles = TypeArticle.entries.mapNotNull { t -> Productions.articleMarkdown(c, e.guid, t)?.let { "— ${t.nom} :\n$it" } }
        val web = if (extraits.isEmpty()) "" else "\n\nEXTRAITS WIKIPÉDIA :\n" + extraits.joinToString("\n\n") { "${it.titre} (${it.url}) : ${it.texte}" }
        val fil = historique.filter { it.reponse != null }.takeLast(6)
            .joinToString("\n\n") { "QUESTION : ${it.question}\nTA RÉPONSE : ${it.reponse}" }
        val message = buildString {
            append(tr)
            append("\n\n---\nREMARQUES DE ${qui.uppercase(Locale.FRANCE)} :\n${rem.ifBlank { "(aucune)" }}")
            if (articles.isNotEmpty()) append("\n\nARTICLES DÉJÀ RÉDIGÉS :\n" + articles.joinToString("\n\n"))
            append(web)
            if (fil.isNotBlank()) append("\n\nÉCHANGES PRÉCÉDENTS :\n$fil")
            append("\n\nNOUVELLE QUESTION DE ${qui.uppercase(Locale.FRANCE)} :\n$question")
        }
        return Pair(systeme, message)
    }

    /**
     * Ce que reçoit le modèle : la transcription entière. Seul le modèle du téléphone a une limite
     * (32 000 jetons, environ 1 h 30 de parole) ; au-delà, le résumé la remplace s'il existe.
     */
    fun contexte(c: Context, e: Episode): String? {
        val tr = transcription(c, e) ?: return null
        if (ReglagesIA.fournisseur(c) != Fournisseur.LOCAL || tr.length <= 2 * PART_MAX) return tr
        val res = Productions.resume(c, e.guid)
            ?: throw IllegalStateException("épisode trop long pour le modèle du téléphone : fais d'abord un résumé, ou utilise un fournisseur en ligne")
        return tr.lines().take(8).joinToString("\n") + "\n\n(Transcription trop longue pour ce modèle : voici le résumé de l'émission.)\n\n" + res.texte
    }

    // ---------------------------------------------------------------- Wikipédia

    /** Mots qui portent le sens : noms propres et mots longs, sans les mots-outils. */
    private val VIDES = setOf(
        "est-ce", "parce", "comment", "pourquoi", "quand", "alors", "aussi", "encore", "toujours", "jamais", "vraiment",
        "cette", "celle", "celui", "ceux", "leurs", "notre", "votre", "entre", "depuis", "pendant", "avant", "après",
        "faire", "dire", "avoir", "être", "pense", "penser", "croire", "savoir", "vérifier", "question",
    )

    fun motsCles(texte: String): String {
        val mots = Regex("[\\p{L}][\\p{L}'’-]+").findAll(texte).map { it.value }.toList()
        val choisis = mots.filter { m ->
            val bas = m.lowercase(Locale.FRANCE)
            bas !in VIDES && (m.first().isUpperCase() || m.length >= 7)
        }.distinctBy { it.lowercase(Locale.FRANCE) }.take(6)
        return choisis.joinToString(" ")
    }

    /** Deux ou trois extraits de fr.wikipedia.org ; rien en cas d'échec réseau, la réponse se fera sans. */
    fun wikipedia(requete: String, nombre: Int = 3): List<Extrait> = runCatching {
        if (requete.isBlank()) return emptyList()
        val q = URLEncoder.encode(requete, "UTF-8")
        val recherche = JSONObject(lire("https://fr.wikipedia.org/w/api.php?action=query&list=search&format=json&utf8=1&srlimit=$nombre&srsearch=$q"))
        val titres = recherche.getJSONObject("query").getJSONArray("search").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("title") } }
        titres.mapNotNull { titre ->
            runCatching {
                val chemin = URLEncoder.encode(titre.replace(' ', '_'), "UTF-8").replace("+", "%20")
                val o = JSONObject(lire("https://fr.wikipedia.org/api/rest_v1/page/summary/$chemin"))
                val url = o.optJSONObject("content_urls")?.optJSONObject("desktop")?.optString("page") ?: "https://fr.wikipedia.org/wiki/$chemin"
                Extrait(titre, url, o.optString("extract").take(1_200))
            }.getOrNull()
        }.filter { it.texte.isNotBlank() }
    }.getOrElse { emptyList() }

    private fun lire(adresse: String): String {
        val cx = URL(adresse).openConnection() as HttpURLConnection
        cx.connectTimeout = 10_000
        cx.readTimeout = 15_000
        cx.setRequestProperty("User-Agent", "PodNotes/${BuildConfig.VERSION_NAME} (application personnelle ; Android)")
        try {
            return cx.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            cx.disconnect()
        }
    }

    // ---------------------------------------------------------------- Markdown → HTML

    private fun echapper(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun enLigne(s: String): String {
        var t = echapper(s)
        t = t.replace(Regex("\\*\\*(.+?)\\*\\*"), "<strong>$1</strong>")
        t = t.replace(Regex("(?<![*\\w])\\*(?!\\s)(.+?)(?<!\\s)\\*(?!\\w)"), "<em>$1</em>")
        t = t.replace(Regex("\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)"), "<a href=\"$2\">$1</a>")
        t = t.replace(Regex("(?<![\"=>])(https?://[^\\s)<]+)"), "<a href=\"$1\">$1</a>")
        t = t.replace(Regex("\\[(\\d{1,2}:\\d{2}(?::\\d{2})?)]")) { m ->
            val s = secondes(m.groupValues[1])
            if (horodatagesCliquables) "<a class=\"horo\" href=\"#t=$s\" data-t=\"$s\">${m.groupValues[1]}</a>"
            else "<span class=\"horo\">${m.groupValues[1]}</span>"
        }
        return t
    }

    /** « 12:34 » ou « 1:02:03 » en secondes. */
    fun secondes(horo: String): Int = horo.split(':').fold(0) { acc, p -> acc * 60 + (p.toIntOrNull() ?: 0) }

    /** Vrai pendant la mise en page d'un article qui embarque le lecteur de l'épisode. */
    private var horodatagesCliquables = false

    /** Mise en page faite par l'application : un petit modèle écrit mal le HTML, bien le Markdown. */
    @Synchronized
    fun versHtml(markdown: String, e: Episode, type: TypeArticle, auteur: String): String {
        // lecteur embarqué : l'adresse MP3 du flux RSS, celle-là même qui a servi à la transcription
        val audio = e.url.takeIf { type.ecoute && it.startsWith("http") }
        horodatagesCliquables = audio != null
        val lignes = markdown.lines()
        val corps = StringBuilder()
        var titre = e.titre
        var liste = false
        val para = StringBuilder()
        fun fermerPara() {
            if (para.isNotBlank()) corps.append("<p>").append(enLigne(para.toString().trim())).append("</p>\n")
            para.clear()
        }
        fun fermerListe() {
            if (liste) corps.append("</ul>\n")
            liste = false
        }
        var titreVu = false
        for (brut in lignes) {
            val l = brut.trimEnd()
            when {
                l.startsWith("# ") && !titreVu -> { fermerPara(); fermerListe(); titre = l.removePrefix("# ").trim(); titreVu = true }
                l.startsWith("#") -> { fermerPara(); fermerListe(); corps.append("<h2>").append(enLigne(l.trimStart('#').trim())).append("</h2>\n") }
                l.trimStart().startsWith("- ") || l.trimStart().startsWith("* ") -> {
                    fermerPara()
                    if (!liste) { corps.append("<ul>\n"); liste = true }
                    corps.append("<li>").append(enLigne(l.trimStart().drop(2))).append("</li>\n")
                }
                l.startsWith(">") -> { fermerPara(); fermerListe(); corps.append("<blockquote>").append(enLigne(l.trimStart('>').trim())).append("</blockquote>\n") }
                l.isBlank() -> { fermerPara(); fermerListe() }
                else -> { fermerListe(); para.append(l).append(' ') }
            }
        }
        fermerPara()
        fermerListe()
        val src = Sources.parId(e.source)
        val date = SimpleDateFormat("d MMMM yyyy", Locale.FRANCE).format(Date())
        val signature = if (auteur.isBlank()) "" else "par ${echapper(auteur)} · "
        horodatagesCliquables = false
        val lecteur = if (audio == null) "" else """
<figure class="ecoute"><audio id="emission" controls preload="none" src="${echapper(audio)}"></audio>
<figcaption>Écouter l'émission · touchez un horodatage pour aller au passage cité</figcaption></figure>
<script>
document.addEventListener('click', function (ev) {
  var a = ev.target.closest('a.horo'); if (!a) return;
  ev.preventDefault();
  var au = document.getElementById('emission');
  au.currentTime = parseInt(a.getAttribute('data-t'), 10) || 0;
  au.play();
  au.scrollIntoView({behavior: 'smooth', block: 'center'});
});
</script>"""
        return """<!doctype html>
<html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${echapper(titre)}</title>
<style>
:root{--fond:#fbfaf7;--texte:#1d1f21;--doux:#6b6f73;--accent:#b0712a;--bord:#e6e1d8}
@media (prefers-color-scheme:dark){:root{--fond:#0e1012;--texte:#e8ebed;--doux:#939ba2;--accent:#e0a458;--bord:#23282c}}
body{margin:0;background:var(--fond);color:var(--texte);font:18px/1.65 Georgia,'Times New Roman',serif}
main{max-width:42rem;margin:0 auto;padding:2.5rem 1.25rem 4rem}
.genre{font:600 .72rem/1 system-ui,sans-serif;letter-spacing:.12em;text-transform:uppercase;color:var(--accent)}
h1{font-size:2rem;line-height:1.2;margin:.6rem 0 .8rem}
.meta{font:.85rem/1.4 system-ui,sans-serif;color:var(--doux);border-bottom:1px solid var(--bord);padding-bottom:1.2rem;margin-bottom:1.6rem}
h2{font-size:1.3rem;margin:2rem 0 .6rem}
blockquote{margin:1.2rem 0;padding:.2rem 0 .2rem 1rem;border-left:3px solid var(--accent);color:var(--doux);font-style:italic}
a{color:var(--accent)} .horo{font:.8em ui-monospace,monospace;color:var(--accent)}
footer{margin-top:3rem;font:.78rem/1.5 system-ui,sans-serif;color:var(--doux);border-top:1px solid var(--bord);padding-top:1rem}
.ecoute{margin:0 0 2rem;position:sticky;top:0;background:var(--fond);padding:.6rem 0;z-index:1}
.ecoute audio{width:100%} .ecoute figcaption{font:.78rem/1.4 system-ui,sans-serif;color:var(--doux);margin-top:.3rem}
a.horo{text-decoration:none;border-bottom:1px dotted var(--accent);white-space:nowrap}
</style></head><body><main>
<div class="genre">${echapper(type.nom)}</div>
<h1>${enLigne(titre)}</h1>
<div class="meta">${signature}d'après « ${echapper(e.titre)} », ${echapper(src.nom)} (${Store.jourIso(e.date)}) · $date</div>
$lecteur
$corps
<footer>Texte généré par PodNotes à partir de la transcription de l'émission et des remarques de son auditeur. Les citations et les faits sont à vérifier ; les extraits Wikipédia sont cités avec leur adresse.</footer>
</main></body></html>"""
    }
}
