package org.agnelli.podnotes

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Un calcul (diarisation, transcription) coupé par le téléphone ne doit ni disparaître en silence,
 * ni obliger à tout recommencer. Le calcul en cours est noté sur disque ; si l'application redémarre
 * alors qu'il était inachevé, on garde la trace de l'interruption, sa cause donnée par Android,
 * et on propose de reprendre là où il s'était arrêté.
 */
object Reprise {
    data class Interruption(
        val guid: String,
        val titre: String,
        val texteSeul: Boolean,
        val etape: String,
        val progres: Float,
        val quand: Long,
        val cause: String?,
        /** Trace du plantage relevée par Android (fonctions en cause), à envoyer pour diagnostic. */
        val detail: String? = null,
    )

    private fun prefs(c: Context) = c.getSharedPreferences("calcul-en-cours", Context.MODE_PRIVATE)

    fun commencer(c: Context, e: Diarisation.Etat) {
        prefs(c).edit().clear()
            .putString("guid", e.guid).putString("titre", e.titre).putBoolean("texteSeul", e.texteSeul)
            .putString("etape", e.etape).putFloat("progres", 0f).putLong("maj", System.currentTimeMillis())
            .apply()
    }

    /** Appelée au fil du calcul (au plus une fois par seconde) : dernière étape connue. */
    fun noter(c: Context, e: Diarisation.Etat) {
        prefs(c).edit().putString("etape", e.etape).putFloat("progres", e.progres).putLong("maj", System.currentTimeMillis()).apply()
    }

    /** Fin normale ou erreur déjà montrée à l'écran : plus rien à reprendre. */
    fun terminer(c: Context) {
        prefs(c).edit().remove("guid").apply()
    }

    /**
     * Au démarrage de l'application : un calcul noté mais plus actif dans ce processus a été coupé.
     * Il devient une interruption à signaler.
     */
    fun verifierAuDemarrage(c: Context) {
        val p = prefs(c)
        val guid = p.getString("guid", null) ?: return
        if (Diarisation.enCours()) return
        val maj = p.getLong("maj", 0L)
        val i = JSONObject()
            .put("guid", guid).put("titre", p.getString("titre", "")).put("texteSeul", p.getBoolean("texteSeul", false))
            .put("etape", p.getString("etape", "")).put("progres", p.getFloat("progres", 0f).toDouble())
            .put("quand", maj).put("cause", causeArret(c, maj) ?: JSONObject.NULL).put("detail", detailArret(c, maj) ?: JSONObject.NULL)
        p.edit().remove("guid").putString("interruption", i.toString()).apply()
    }

    fun interruption(c: Context): Interruption? = runCatching {
        val o = JSONObject(prefs(c).getString("interruption", null) ?: return null)
        Interruption(
            o.getString("guid"), o.optString("titre"), o.optBoolean("texteSeul"), o.optString("etape"),
            o.optDouble("progres").toFloat(), o.optLong("quand"), if (o.isNull("cause")) null else o.optString("cause"),
            if (o.isNull("detail")) null else o.optString("detail"),
        )
    }.getOrNull()

    fun oublier(c: Context) = prefs(c).edit().remove("interruption").apply()

    /**
     * Relance : si la diarisation avait été enregistrée, seule la transcription repart — et elle
     * reprend au morceau où elle s'était arrêtée.
     */
    fun reprendre(c: Context, i: Interruption) {
        oublier(c)
        if (Diarisation.existe(c, i.guid)) DiarisationService.transcrire(c, i.guid) else DiarisationService.lancer(c, i.guid)
    }

    fun resume(i: Interruption): String {
        val quand = SimpleDateFormat("d MMM à HH:mm", Locale.FRANCE).format(Date(i.quand))
        val ou = if (i.etape.isBlank()) "" else " pendant « ${i.etape} » (${(i.progres * 100).toInt()} %)"
        return "${i.titre.ifBlank { "Un calcul" }} s'est arrêté$ou, vers $quand." + (i.cause?.let { "\nCause donnée par Android : $it" } ?: "")
    }

    // ---------------------------------------------------------------- causes d'arrêt

    /** Dernier arrêt du processus PodNotes depuis `depuis` (moins une minute), en français. */
    fun causeArret(c: Context, depuis: Long): String? {
        if (Build.VERSION.SDK_INT < 30) return null
        return runCatching {
            val am = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val x = am.getHistoricalProcessExitReasons(c.packageName, 0, 5).firstOrNull { it.timestamp >= depuis - 60_000 } ?: return null
            libelle(x)
        }.getOrNull()
    }

    /**
     * Trace d'un plantage relevée par Android. Pour un plantage natif c'est un « tombstone » binaire :
     * on n'en garde que les chaînes lisibles utiles (bibliothèques, fonctions, message d'abandon).
     */
    fun detailArret(c: Context, depuis: Long): String? {
        if (Build.VERSION.SDK_INT < 30) return null
        return runCatching {
            val am = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val x = am.getHistoricalProcessExitReasons(c.packageName, 0, 5).firstOrNull { it.timestamp >= depuis - 60_000 } ?: return null
            val brut = x.traceInputStream?.use { it.readBytes() } ?: return null
            val texte = String(brut, Charsets.ISO_8859_1)
            val lisibles = Regex("[\\x20-\\x7E]{8,}").findAll(texte).map { it.value.trim() }
                .filter { s -> listOf(".so", "Java_", "abort", "JNI", "Exception", "Error", "signal", "sherpa", "onnx", "podnotes").any { s.contains(it, true) } }
                .distinct().take(40).toList()
            lisibles.joinToString("\n").ifBlank { null }?.take(4_000)
        }.getOrNull()
    }

    /** Les derniers arrêts, pour les réglages : « 17 sept. 14:32 · tué par l'économiseur d'énergie ». */
    fun historique(c: Context, nombre: Int = 5): List<String> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        return runCatching {
            val am = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val fmt = SimpleDateFormat("d MMM HH:mm", Locale.FRANCE)
            am.getHistoricalProcessExitReasons(c.packageName, 0, nombre).map { "${fmt.format(Date(it.timestamp))} · ${libelle(it)}" }
        }.getOrElse { emptyList() }
    }

    private fun libelle(x: ApplicationExitInfo): String {
        val base = when (x.reason) {
            ApplicationExitInfo.REASON_LOW_MEMORY -> "mémoire insuffisante, le système a libéré la place"
            ApplicationExitInfo.REASON_CRASH -> "plantage de l'application"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "plantage du moteur de calcul"
            ApplicationExitInfo.REASON_ANR -> "application bloquée (ne répondait plus)"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "trop de ressources utilisées (processeur ou batterie)"
            ApplicationExitInfo.REASON_SIGNALED -> "arrêtée par le système (économie d'énergie ou gestion des tâches)"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "arrêtée par l'utilisateur ou une mise à jour"
            ApplicationExitInfo.REASON_USER_STOPPED -> "arrêt forcé"
            ApplicationExitInfo.REASON_OTHER -> "arrêtée par le système"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "autorisation modifiée"
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "un composant système s'est arrêté"
            ApplicationExitInfo.REASON_EXIT_SELF -> "fermeture normale"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "échec au démarrage"
            else -> "arrêt (code ${x.reason})"
        }
        val detail = x.description?.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
        val memoire = if (x.pss > 0) " · mémoire ${x.pss / 1024} Mo" else ""
        return base + detail + memoire
    }
}
