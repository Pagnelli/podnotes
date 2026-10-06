package org.agnelli.podnotes

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Sauvegarde de l'état du téléphone sur le serveur (telephone/sauvegarde.json), pour tout retrouver après une
 * réinitialisation (décision du 23/09/2026).
 *
 * Ce qui part : abonnements, personnes suivies, historique (épisodes terminés, positions), remarques et
 * réponses de l'IA, résumés, articles et conversations, noms donnés aux voix, mémoire des voix, réglages.
 * Ce qui ne part jamais : les clés d'API (coffre du téléphone), la clé du dossier partagé, les MP3 (ils se
 * retéléchargent), les modèles. Les diarisations et transcriptions sont déjà sur le NAS quand elles y ont été
 * calculées ou déposées.
 */
object Sauvegarde {
    /** Réglages copiés tels quels ; « partage » est à part pour ne jamais emporter sa clé. */
    private val PREFS = listOf(
        "historique", "positions", "noms_locuteurs", "nouveautes", "reglages", "ia", "ecouteurs",
        "lecture-resume", "sections", "personnes",
    )
    /** Fichiers et dossiers de filesDir emportés. */
    private val FICHIERS = listOf("emissions.json", "personnes.json", "trouvailles.json", "voix_connues.json", "flux-personnes-suivies.json")
    private val DOSSIERS = listOf("notes", "ia")

    private const val UN_JOUR = 24 * 3_600_000L

    private fun p(c: Context) = c.getSharedPreferences("sauvegarde", Context.MODE_PRIVATE)

    fun derniere(c: Context): Long = p(c).getLong("derniere", 0L)

    /** Une fois par jour au plus, en silence : appelée au démarrage de l'application. */
    fun siNecessaire(c: Context) {
        if (!Partage.actif(c) || !Partage.deposer(c)) return
        if (System.currentTimeMillis() - derniere(c) < UN_JOUR) return
        runCatching { envoyer(c) }
    }

    /** Envoie la sauvegarde maintenant ; renvoie sa taille en octets. */
    fun envoyer(c: Context): Int {
        val o = JSONObject()
            .put("format", "podnotes-sauvegarde/1")
            .put("version", BuildConfig.VERSION_NAME)
            .put("date", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.FRANCE).format(java.util.Date()))
        val prefs = JSONObject()
        for (nom in PREFS) {
            val m = JSONObject()
            for ((k, v) in c.getSharedPreferences(nom, Context.MODE_PRIVATE).all) {
                if (v == null) continue
                // chaque valeur garde son type : la restauration doit rendre un Int pour un Int
                val t = when (v) {
                    is Boolean -> "b"; is Int -> "i"; is Long -> "l"; is Float -> "f"; is String -> "s"
                    is Set<*> -> "S"; else -> continue
                }
                m.put(k, JSONObject().put("t", t).put("v", if (v is Set<*>) JSONArray(v.toList()) else v))
            }
            prefs.put(nom, m)
        }
        // le dossier partagé : ses réglages, jamais sa clé
        val pa = c.getSharedPreferences("partage", Context.MODE_PRIVATE)
        prefs.put("partage", JSONObject()
            .put("adresse", JSONObject().put("t", "s").put("v", pa.getString("adresse", "")))
            .put("deposer", JSONObject().put("t", "b").put("v", pa.getBoolean("deposer", true)))
            .put("deposerMp3", JSONObject().put("t", "b").put("v", pa.getBoolean("deposerMp3", true))))
        o.put("reglages", prefs)
        val fichiers = JSONObject()
        for (nom in FICHIERS) File(c.filesDir, nom).takeIf { it.isFile }?.let { fichiers.put(nom, it.readText()) }
        for (d in DOSSIERS) {
            val racine = File(c.filesDir, d)
            racine.walkTopDown().filter { it.isFile && it.length() < 2_000_000 }.forEach { f ->
                fichiers.put(f.relativeTo(c.filesDir).path.replace('\\', '/'), f.readText())
            }
        }
        o.put("fichiers", fichiers)
        val octets = o.toString().toByteArray()
        Partage.envoyerSauvegarde(c, octets)
        p(c).edit().putLong("derniere", System.currentTimeMillis()).apply()
        return octets.size
    }

    /** Ce que la sauvegarde du serveur contient, pour le demander avant de restaurer. */
    fun apercu(c: Context): String {
        val o = JSONObject(Partage.lireFichier(c, "telephone", "sauvegarde.json"))
        val f = o.optJSONObject("fichiers") ?: JSONObject()
        val notes = f.keys().asSequence().count { it.startsWith("notes/") }
        return "Sauvegarde du ${o.optString("date").take(16).replace('T', ' ')} (PodNotes ${o.optString("version")}) · " +
            "$notes épisode(s) avec remarques"
    }

    /**
     * Remet l'état sauvegardé. Les réglages et fichiers présents sont remplacés ; rien d'autre n'est effacé.
     * L'application doit ensuite redémarrer pour tout relire.
     */
    fun restaurer(c: Context) {
        val o = JSONObject(Partage.lireFichier(c, "telephone", "sauvegarde.json"))
        if (o.optString("format") != "podnotes-sauvegarde/1") throw IllegalStateException("sauvegarde illisible")
        val reglages = o.optJSONObject("reglages") ?: JSONObject()
        for (nom in reglages.keys()) {
            val m = reglages.getJSONObject(nom)
            val ed = c.getSharedPreferences(nom, Context.MODE_PRIVATE).edit()
            for (k in m.keys()) {
                val x = m.getJSONObject(k)
                when (x.getString("t")) {
                    "b" -> ed.putBoolean(k, x.getBoolean("v"))
                    "i" -> ed.putInt(k, x.getInt("v"))
                    "l" -> ed.putLong(k, x.getLong("v"))
                    "f" -> ed.putFloat(k, x.getDouble("v").toFloat())
                    "s" -> ed.putString(k, x.getString("v"))
                    "S" -> x.getJSONArray("v").let { a -> ed.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
                }
            }
            ed.commit()
        }
        val fichiers = o.optJSONObject("fichiers") ?: JSONObject()
        for (chemin in fichiers.keys()) {
            // jamais en dehors de filesDir
            val f = File(c.filesDir, chemin).canonicalFile
            if (!f.path.startsWith(c.filesDir.canonicalPath)) continue
            f.parentFile?.mkdirs()
            f.writeText(fichiers.getString(chemin))
        }
    }
}
