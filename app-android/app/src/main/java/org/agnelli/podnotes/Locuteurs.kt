package org.agnelli.podnotes

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Les voix retrouvées partout (PodNotes 1.6, demande du 06/10/2026).
 *
 * Cas déclencheur : Les Experts du 05/10, partie 2 calculée par le serveur avant que les voix de la partie 1
 * soient nommées sur le téléphone ; la reconnaissance ne se faisait qu'au calcul, la partie 2 est restée anonyme.
 *
 *  - [completerIci] : à l'ouverture d'un épisode, la mémoire des voix du téléphone nomme les voix encore anonymes ;
 *  - [completerDepuisServeur] : les noms trouvés après coup par le serveur (annuaire des voix) ou donnés sur la page
 *    web sont repris, si la voix est bien la même ;
 *  - un nom donné à la main n'est jamais remplacé.
 */
object Retrouver {
    private const val MEME_VOIX = 0.90f

    /** Noms donnés par la mémoire des voix du téléphone aux voix encore anonymes ; renvoie combien. */
    fun completerIci(c: Context, e: Episode, r: Resultat): Int {
        val deja = Noms.details(c, e.guid)
        if (r.empreintes.isEmpty() || r.recurrentes.all { it.loc in deja }) return 0
        val annonces = (listOfNotNull(e.animateur) + e.invites.map { it.nom }).toSet()
        val pris = deja.values.map { it.nom }.toSet()
        val anonymes = Resultat(
            r.guid, r.date, r.profil, r.seg, r.emb, r.seuil, r.coeurs, r.dureeAudioS, r.decodageS, r.chargementS,
            r.diarisationS, r.batterieDebut, r.batterieFin, r.segments, r.voix, r.pubs,
            r.empreintes.filterKeys { it !in deja && r.recurrentes.any { v -> v.loc == it } },
        )
        var n = 0
        VoixConnues.reconnaitre(c, anonymes, annonces).forEach { (loc, p) ->
            if (p.first !in pris) {
                Noms.ecrire(c, e.guid, loc, p.first, auto = true, score = p.second)
                Propositions.retirer(c, e.guid, loc)
                n++
            }
        }
        return n
    }

    /** Noms du résultat du NAS (reconnus après coup par le serveur, ou donnés sur la page web). Réseau. */
    fun completerDepuisServeur(c: Context, e: Episode, r: Resultat): Int {
        if (!Partage.actif(c)) return 0
        val o = Partage.resultatDistant(c, e.guid) ?: return 0
        val noms = o.optJSONObject("noms") ?: return 0
        // les numéros de locuteurs ne valent que pour la même diarisation : on compare les empreintes
        val distantes = HashMap<Int, FloatArray>()
        val va = o.getJSONObject("diarisation").getJSONArray("voix")
        for (i in 0 until va.length()) {
            val v = va.getJSONObject(i)
            val emp = v.optJSONArray("empreinte") ?: continue
            distantes[v.getInt("loc")] = FloatArray(emp.length()) { emp.getDouble(it).toFloat() }
        }
        val deja = Noms.details(c, e.guid)
        var n = 0
        for (k in noms.keys()) {
            val loc = k.toIntOrNull() ?: continue
            val x = noms.getJSONObject(k)
            val nom = x.optString("nom").trim()
            if (nom.isEmpty()) continue
            val ici = r.empreintes[loc] ?: continue
            val la = distantes[loc] ?: continue
            if (VoixConnues.cosinus(ici, la) < MEME_VOIX) continue
            val d = deja[loc]
            val manuel = x.optString("origine") == "auditeur"
            when {
                d != null && !d.auto -> continue                   // nommé à la main ici : on n'y touche pas
                d != null && d.nom == nom && d.auto == !manuel -> continue
                d != null && d.auto && !manuel -> continue         // les deux automatiques : on garde celui d'ici
            }
            // un nom ne désigne qu'une voix dans l'épisode
            if (deja.any { it.key != loc && it.value.nom == nom }) continue
            Noms.ecrire(c, e.guid, loc, nom, auto = !manuel, score = x.optDouble("ressemblance", 1.0).toFloat())
            Propositions.retirer(c, e.guid, loc)
            n++
        }
        return n
    }
}

/** Nom proposé par l'IA pour une voix anonyme, en attente de validation humaine. */
data class Proposition(val nom: String, val indice: String, val certitude: String)

/**
 * Propositions de l'IA, par épisode : elles ne valent pas nom. Rien n'entre dans la mémoire des voix avant que
 * l'auditeur valide ; un refus est retenu pour ne pas reproposer le même nom à la même voix.
 */
object Propositions {
    private fun p(c: Context) = c.getSharedPreferences("propositions_noms", Context.MODE_PRIVATE)

    fun lire(c: Context, guid: String): Map<Int, Proposition> = runCatching {
        val o = JSONObject(p(c).getString(guid, null) ?: return emptyMap())
        o.keys().asSequence().filter { it.toIntOrNull() != null }.associate { k ->
            val x = o.getJSONObject(k)
            k.toInt() to Proposition(x.getString("nom"), x.optString("indice"), x.optString("certitude"))
        }
    }.getOrDefault(emptyMap())

    fun refusees(c: Context, guid: String): Set<String> = runCatching {
        val a = JSONObject(p(c).getString("refus:$guid", null) ?: return emptySet()).optJSONArray("refus") ?: return emptySet()
        (0 until a.length()).map { a.getString(it) }.toSet()
    }.getOrDefault(emptySet())

    private fun sauver(c: Context, guid: String, m: Map<Int, Proposition>) {
        val o = JSONObject()
        m.forEach { (loc, x) -> o.put(loc.toString(), JSONObject().put("nom", x.nom).put("indice", x.indice).put("certitude", x.certitude)) }
        p(c).edit().putString(guid, o.toString()).apply()
    }

    fun ecrire(c: Context, guid: String, m: Map<Int, Proposition>) = sauver(c, guid, lire(c, guid) + m)

    fun retirer(c: Context, guid: String, loc: Int) {
        val m = lire(c, guid)
        if (loc in m) sauver(c, guid, m - loc)
    }

    /** « Ce n'est pas lui » : la proposition part et ne revient pas pour cette voix. */
    fun refuser(c: Context, guid: String, loc: Int) {
        val x = lire(c, guid)[loc] ?: return
        retirer(c, guid, loc)
        val l = (refusees(c, guid) + "$loc:${x.nom}").toList()
        p(c).edit().putString("refus:$guid", JSONObject().put("refus", org.json.JSONArray(l)).toString()).apply()
    }

    /** L'IA a déjà été lancée sur cet ensemble de voix anonymes : on ne la relance pas d'elle-même. */
    fun dejaTente(c: Context, guid: String, anonymes: Set<Int>): Boolean =
        p(c).getString("tente:$guid", null) == anonymes.sorted().joinToString(",")

    fun noterTentative(c: Context, guid: String, anonymes: Set<Int>) =
        p(c).edit().putString("tente:$guid", anonymes.sorted().joinToString(",")).apply()
}

/**
 * « Qui parle ? » : l'IA lit, pour chaque voix encore anonyme, ce qui est dit juste avant qu'elle prenne la parole.
 * L'animateur annonce souvent la personne (« Robin Rivaton, à vous ») : le nom n'est proposé que s'il est appuyé
 * par le texte, puis attend la validation de l'auditeur.
 */
object QuiParle {
    /** Taille d'une demande : au-delà, les voix sont réparties en plusieurs demandes (jamais de coupe silencieuse). */
    private const val MESSAGE_MAX = 16_000
    private const val PRISES = 4

    fun anonymes(c: Context, guid: String, r: Resultat): Set<Int> {
        val noms = Noms.lire(c, guid)
        return r.recurrentes.map { it.loc }.filter { it !in noms }.toSet()
    }

    /** Une demande par lot de voix : (consigne système, message, voix concernées). */
    fun demandes(c: Context, e: Episode, r: Resultat, t: Transcription): List<Triple<String, String, Map<String, Int>>> {
        val noms = Noms.lire(c, e.guid)
        val anonymes = r.recurrentes.filter { it.loc !in noms }
        if (anonymes.isEmpty()) return emptyList()
        val ph = t.phrases.sortedBy { it.debutMs }
        val etiquette = { loc: Int -> r.idExport(loc, noms) }
        val blocs = anonymes.mapNotNull { v ->
            val id = etiquette(v.loc)
            val prises = mutableListOf<String>()
            for (i in ph.indices) {
                if (ph[i].loc != v.loc || (i > 0 && ph[i - 1].loc == v.loc)) continue
                val avant = ph.subList(maxOf(0, i - 3), i).filter { it.loc != v.loc }.takeLast(2)
                val ctx = avant.joinToString("\n") { "  [${Store.hms(it.debutMs)}] ${etiquette(it.loc)} : ${it.texte.take(320)}" }
                prises.add((if (ctx.isNotEmpty()) ctx + "\n" else "") + "  [${Store.hms(ph[i].debutMs)}] $id : ${ph[i].texte.take(220)}")
                if (prises.size >= PRISES) break
            }
            if (prises.isEmpty()) null
            else Pair(id to v.loc, "=== $id (${v.minutes} min de parole) — moments où cette voix prend la parole :\n" + prises.joinToString("\n  …\n"))
        }
        val entete = buildString {
            append("Émission : ${Sources.parId(e.source).nom} · ${e.titre} · ${Store.jourIso(e.date)}\n")
            val annonces = (listOfNotNull(e.animateur) + e.invites.map { it.nom }).distinct()
            if (annonces.isNotEmpty()) append("Personnes annoncées dans la fiche : ${annonces.joinToString(", ")}\n")
            if (e.resume.isNotBlank()) append("Présentation de l'épisode : ${e.resume.take(1_200)}\n")
            val connus = r.recurrentes.mapNotNull { v -> noms[v.loc] }
            if (connus.isNotEmpty()) append("Voix déjà identifiées (elles apparaissent sous leur nom) : ${connus.joinToString(", ")}\n")
        }
        val lots = mutableListOf<MutableList<Pair<Pair<String, Int>, String>>>()
        for (b in blocs) {
            val l = lots.lastOrNull()
            if (l == null || entete.length + l.sumOf { it.second.length } + b.second.length > MESSAGE_MAX) lots.add(mutableListOf(b)) else l.add(b)
        }
        return lots.map { lot ->
            val ids = lot.map { it.first.first }
            val message = entete + "\n" + lot.joinToString("\n\n") { it.second } +
                "\n\nPour chacune de ces voix (${ids.joinToString(", ")}), réponds par un objet JSON de la forme :\n" +
                "{\"${ids.first()}\": {\"nom\": \"Prénom Nom\" ou null, \"certitude\": \"forte\" ou \"moyenne\", \"indice\": \"courte citation qui justifie\"}}"
            Triple(SYSTEME, message, lot.associate { it.first })
        }
    }

    private const val SYSTEME =
        "Tu identifies les intervenants d'une émission française à partir de sa transcription. Les voix ont été " +
            "séparées automatiquement et portent des étiquettes comme LOCUTEUR_2. Dans ces émissions, l'animateur " +
            "annonce souvent la personne qui va parler (« Robin Rivaton, je me tourne vers vous »), une voix se " +
            "présente, ou un autre l'appelle par son nom juste avant sa réponse. Ne propose un nom que s'il est appuyé " +
            "par le texte de cette façon ; sinon mets null. N'invente jamais un nom, recopie-le tel qu'il est écrit, " +
            "sans développer une initiale. Un nom ne va qu'à une seule voix. Réponds uniquement par l'objet JSON demandé."

    /** Lit la réponse : propositions valides seulement (nom non pris, pas refusé, une voix par nom). */
    fun interpreter(c: Context, guid: String, texte: String, ids: Map<String, Int>): Map<Int, Proposition> {
        val debut = texte.indexOf('{')
        val fin = texte.lastIndexOf('}')
        if (debut < 0 || fin <= debut) return emptyMap()
        val o = runCatching { JSONObject(texte.substring(debut, fin + 1)) }.getOrNull() ?: return emptyMap()
        val pris = Noms.lire(c, guid).values.map { it.lowercase(Locale.FRANCE) }.toMutableSet()
        val refus = Propositions.refusees(c, guid)
        val out = HashMap<Int, Proposition>()
        val candidats = ids.mapNotNull { (id, loc) ->
            val x = o.optJSONObject(id) ?: return@mapNotNull null
            val nom = x.optString("nom").trim().takeIf { it.isNotEmpty() && it != "null" && it.length <= 60 } ?: return@mapNotNull null
            Triple(loc, nom, x)
        }.sortedBy { if (it.third.optString("certitude") == "forte") 0 else 1 }
        for ((loc, nom, x) in candidats) {
            val cle = nom.lowercase(Locale.FRANCE)
            if (cle in pris || "$loc:$nom" in refus) continue
            pris.add(cle)
            out[loc] = Proposition(nom, x.optString("indice").take(200), x.optString("certitude").ifBlank { "moyenne" })
        }
        return out
    }
}

/**
 * Envoi des noms donnés aux voix d'un épisode dès qu'ils changent (comme les remarques) :
 * telephone/noms/<code>.json, lu par l'annuaire des voix du serveur. Un envoi raté repart au démarrage.
 */
object EnvoiNoms {
    private const val ATTENTE_MS = 5_000L
    private val fil = Executors.newSingleThreadScheduledExecutor()
    private val prevus = HashMap<String, ScheduledFuture<*>>()

    private fun p(c: Context) = c.getSharedPreferences("noms-a-envoyer", Context.MODE_PRIVATE)

    fun signaler(c: Context, guid: String) {
        val app = c.applicationContext
        if (!Partage.actif(app) || !Partage.deposer(app)) return
        p(app).edit().putLong(guid, System.currentTimeMillis()).apply()
        synchronized(prevus) {
            prevus.remove(guid)?.cancel(false)
            prevus[guid] = fil.schedule({ envoyer(app, guid) }, ATTENTE_MS, TimeUnit.MILLISECONDS)
        }
    }

    fun reprendre(c: Context) {
        val app = c.applicationContext
        if (!Partage.actif(app) || !Partage.deposer(app)) return
        p(app).all.keys.forEach { guid -> fil.execute { envoyer(app, guid) } }
    }

    private fun envoyer(c: Context, guid: String) {
        synchronized(prevus) { prevus.remove(guid) }
        val change = p(c).getLong(guid, 0L)
        runCatching {
            val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.FRANCE)
            val noms = JSONObject()
            Noms.details(c, guid).forEach { (loc, n) ->
                noms.put(loc.toString(), JSONObject().put("nom", n.nom).put("auto", n.auto).put("score", n.score.toDouble()))
            }
            val o = JSONObject().put("format", "podnotes-noms/1").put("version", BuildConfig.VERSION_NAME)
                .put("maj", iso.format(Date())).put("guid", guid).put("code", Partage.code(guid)).put("noms", noms)
            Partage.envoyerNoms(c, guid, o.toString().toByteArray())
            if (p(c).getLong(guid, 0L) == change) p(c).edit().remove(guid).apply()
        }
    }
}
