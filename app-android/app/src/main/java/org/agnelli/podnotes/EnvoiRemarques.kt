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
 * Envoi des remarques au serveur dès qu'elles changent (décision du 02/10/2026).
 *
 * Seules les remarques de l'épisode touché partent, avec son titre et son état d'écoute, dans
 * telephone/remarques/<code>.json : quelques Ko, au lieu de toute la sauvegarde. le serveur les verse dans la
 * base PostgreSQL. Un ajout, une modification, une suppression ou la réponse de l'IA déclenchent un envoi ;
 * les changements rapprochés sont regroupés. Un envoi raté reste noté et repart au changement suivant ou au
 * démarrage de l'application. La sauvegarde quotidienne complète ne change pas.
 */
object EnvoiRemarques {
    /** Regroupe une rafale (note vocale transcrite, réponse de l'IA calculée…) en un seul envoi. */
    private const val ATTENTE_MS = 5_000L

    private val fil = Executors.newSingleThreadScheduledExecutor()
    private val prevus = HashMap<String, ScheduledFuture<*>>()

    /** Épisodes dont les remarques ont changé depuis le dernier envoi réussi : guid → heure du changement. */
    private fun p(c: Context) = c.getSharedPreferences("remarques-a-envoyer", Context.MODE_PRIVATE)

    /** Appelée à chaque enregistrement des remarques d'un épisode. */
    fun signaler(c: Context, guid: String) {
        val app = c.applicationContext
        if (!Partage.actif(app) || !Partage.deposer(app)) return
        p(app).edit().putLong(guid, System.currentTimeMillis()).apply()
        synchronized(prevus) {
            prevus.remove(guid)?.cancel(false)
            prevus[guid] = fil.schedule({ envoyer(app, guid) }, ATTENTE_MS, TimeUnit.MILLISECONDS)
        }
    }

    /** Au démarrage : ce qui n'a pas pu partir faute de réseau. */
    fun reprendre(c: Context) {
        val app = c.applicationContext
        if (!Partage.actif(app) || !Partage.deposer(app)) return
        p(app).all.keys.forEach { guid -> fil.execute { envoyer(app, guid) } }
    }

    private fun envoyer(c: Context, guid: String) {
        synchronized(prevus) { prevus.remove(guid) }
        val change = p(c).getLong(guid, 0L)
        runCatching {
            Partage.envoyerRemarques(c, guid, fiche(c, guid).toString().toByteArray())
            // un changement survenu pendant l'envoi reste à envoyer
            if (p(c).getLong(guid, 0L) == change) p(c).edit().remove(guid).apply()
        }
    }

    /** Les remarques d'un épisode, et de quoi le reconnaître sans autre fichier. */
    private fun fiche(c: Context, guid: String): JSONObject {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.FRANCE)
        val e = Catalogue.trouver(c, guid)
        val src = e?.let { ep -> Sources.PARTOUT.firstOrNull { it.id == ep.source } }
        val vu = Historique.vu(c, guid)
        return JSONObject()
            .put("format", "podnotes-remarques/1")
            .put("version", BuildConfig.VERSION_NAME)
            .put("maj", iso.format(Date()))
            .put("guid", guid)
            .put("code", Partage.code(guid))
            .put("emission", src?.nom ?: JSONObject.NULL)
            .put("diffuseur", src?.diffuseur ?: JSONObject.NULL)
            .put("titre", e?.titre ?: JSONObject.NULL)
            .put("date_publication", e?.let { Store.jourIso(it.date) } ?: JSONObject.NULL)
            .put("duree_s", e?.dureeSec ?: JSONObject.NULL)
            .put("url_mp3", e?.url ?: JSONObject.NULL)
            .put("ecoute_le", if (vu > 0) iso.format(Date(vu)) else JSONObject.NULL)
            .put("termine", Historique.estFini(c, guid))
            .put("position_ms", Store.position(c, guid))
            .put("remarques", Store.notesJson(Store.notes(c, guid)))
    }
}
