package org.agnelli.podnotes

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Nouvelle version. Maison : sur AgnelliStore, le serveur publie `apk/podnotes.json` à côté des APK
 * ({"versionCode", "versionName", "fichier", "octets"}). Édition publique : la dernière Release du dépôt
 * GitHub (étiquette « v1.8 », un fichier .apk joint). Vérifié au plus toutes les 6 heures.
 */
object MiseAJour {
    data class Version(val code: Int, val nom: String, val url: String, val octets: Long)

    private const val INTERVALLE = 6 * 3_600_000L

    private fun prefs(c: Context) = c.getSharedPreferences("mise-a-jour", Context.MODE_PRIVATE)

    fun active() = Edition.publique || BuildConfig.MAGASIN.startsWith("https://")

    /** Version plus récente que celle installée, ou null. Appel réseau : hors du fil principal. */
    fun verifier(c: Context, forcer: Boolean = false): Version? {
        if (!active()) return null
        val p = prefs(c)
        if (!forcer && System.currentTimeMillis() - p.getLong("derniere", 0L) < INTERVALLE) return disponible(c)
        return runCatching {
            val o = if (Edition.publique) depuisGitHub() else lire(BuildConfig.MAGASIN + "apk/podnotes.json")
            p.edit().putLong("derniere", System.currentTimeMillis()).putString("json", o.toString()).apply()
            disponible(c)
        }.getOrElse { disponible(c) }
    }

    private fun lire(adresse: String): JSONObject {
        val cx = URL(adresse).openConnection() as HttpURLConnection
        cx.connectTimeout = 10_000
        cx.readTimeout = 10_000
        cx.useCaches = false
        cx.setRequestProperty("Accept", "application/vnd.github+json")
        cx.setRequestProperty("User-Agent", "PodNotes/${BuildConfig.VERSION_NAME} (Android)")
        return try {
            JSONObject(cx.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
        } finally {
            cx.disconnect()
        }
    }

    /** Dernière Release publiée (ni brouillon ni préversion), ramenée au format du magasin, adresse de l'APK comprise. */
    private fun depuisGitHub(): JSONObject {
        val r = lire("https://api.github.com/repos/${Edition.DEPOT}/releases/latest")
        val nom = r.optString("tag_name").removePrefix("v").trim()
        val assets = r.optJSONArray("assets")
        val apk = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk") }
        return JSONObject().put("versionCode", rang(nom)).put("versionName", nom)
            .put("url", apk?.optString("browser_download_url") ?: "").put("octets", apk?.optLong("size") ?: 0L)
    }

    /** « 1.8 » → 1 008 000, « 1.10.2 » → 1 010 002 : les Releases se comparent par leur numéro de version. */
    private fun rang(nom: String): Int {
        val p = nom.split('.').map { it.takeWhile { ch -> ch.isDigit() }.toIntOrNull() ?: 0 }
        return (p.getOrElse(0) { 0 } * 1_000_000) + (p.getOrElse(1) { 0 } * 1_000) + p.getOrElse(2) { 0 }
    }

    /** Ce que la dernière vérification a trouvé, sans nouvel appel réseau. */
    fun disponible(c: Context): Version? {
        val s = prefs(c).getString("json", null) ?: return null
        val o = runCatching { JSONObject(s) }.getOrNull() ?: return null
        if (Edition.publique) {
            val v = Version(o.optInt("versionCode"), o.optString("versionName"), o.optString("url"), o.optLong("octets"))
            return v.takeIf { it.code > rang(BuildConfig.VERSION_NAME) && it.url.startsWith("https://") }
        }
        val v = Version(o.optInt("versionCode"), o.optString("versionName"), BuildConfig.MAGASIN + "apk/" + o.optString("fichier"), o.optLong("octets"))
        return v.takeIf { it.code > BuildConfig.VERSION_CODE && o.optString("fichier").isNotBlank() }
    }

    /** « Plus tard » : on ne reparle pas de cette version, jusqu'à la suivante. */
    fun ignorer(c: Context, v: Version) = prefs(c).edit().putInt("ignoree", v.code).apply()
    fun ignoree(c: Context, v: Version) = prefs(c).getInt("ignoree", 0) >= v.code

    /** Le navigateur télécharge l'APK ; Android propose ensuite de l'installer par-dessus. */
    fun telecharger(c: Context, v: Version) {
        c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(v.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/**
 * Économie d'énergie : HyperOS coupe les calculs longs d'une application bridée, même avec
 * un service au premier plan. On détecte l'exemption Android et on ouvre les bons écrans.
 */
object Batterie {
    fun exemptee(c: Context): Boolean =
        (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(c.packageName)

    /** Fenêtre système « Autoriser PodNotes à fonctionner en arrière-plan ? ». */
    @SuppressLint("BatteryLife")
    fun demanderExemption(c: Context) {
        val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${c.packageName}"))
        runCatching { c.startActivity(i) }.onFailure { ouvrirFicheAppli(c) }
    }

    /** Fiche de l'application : sur HyperOS, « Économiseur de batterie » › « Pas de restrictions ». */
    fun ouvrirFicheAppli(c: Context) {
        runCatching { c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}"))) }
    }

    /** Écran « Démarrage automatique » propre à Xiaomi ; faux s'il n'existe pas sur ce téléphone. */
    fun ouvrirDemarrageAuto(c: Context): Boolean = runCatching {
        c.startActivity(
            Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }.getOrElse { false }

    fun estXiaomi() = android.os.Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) ||
        android.os.Build.BRAND.lowercase().let { it == "xiaomi" || it == "redmi" || it == "poco" }
}
