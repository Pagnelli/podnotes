package org.agnelli.podnotes

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.net.ConnectivityManager

/**
 * Édition publique (1.8) : la même application, compilée avec `editionPublique = true` pour le dépôt GitHub.
 * Elle s'installe à côté de celle de la maison, démarre par un assistant, n'impose aucun abonnement et
 * choisit les réglages les plus prudents : rien ne part du téléphone et rien de lourd ne se télécharge
 * sans que l'auditeur l'ait demandé.
 */
object Edition {
    val publique: Boolean get() = BuildConfig.EDITION_PUBLIQUE

    /** Dépôt public : les mises à jour de l'édition publique y sont publiées (Releases). */
    const val DEPOT = "Pagnelli/podnotes"
}

/**
 * Les grandes fonctions, à cocher dans l'assistant puis dans Réglages › Écoute › Fonctions.
 * L'intelligence artificielle garde son propre interrupteur (ReglagesIA.active).
 * Dans l'édition de la maison, tout reste visible comme avant.
 */
object Fonctions {
    private fun p(c: Context) = c.getSharedPreferences("fonctions", Context.MODE_PRIVATE)

    /** L'assistant du premier lancement a été parcouru (ou n'existe pas dans cette édition). */
    fun assistantFait(c: Context) = !Edition.publique || p(c).getBoolean("assistant", false)
    fun finirAssistant(c: Context) = p(c).edit().putBoolean("assistant", true).apply()

    /** Séparer les voix et transcrire sur le téléphone (modèles d'environ 1,1 Go). */
    fun transcription(c: Context) = !Edition.publique || p(c).getBoolean("transcription", true)
    fun changerTranscription(c: Context, v: Boolean) = p(c).edit().putBoolean("transcription", v).apply()

    /** Onglet « Personnes suivies » de l'accueil. */
    fun personnes(c: Context) = !Edition.publique || p(c).getBoolean("personnes", true)
    fun changerPersonnes(c: Context, v: Boolean) = p(c).edit().putBoolean("personnes", v).apply()

    /** Section « Dossier partagé » des réglages (un serveur à soi). */
    fun partage(c: Context) = !Edition.publique || p(c).getBoolean("partage", false) || Partage.actif(c)
    fun changerPartage(c: Context, v: Boolean) = p(c).edit().putBoolean("partage", v).apply()
}

object Reseau {
    /** Données mobiles ou point d'accès facturé au volume : pas de gros téléchargement sans le dire. */
    fun limite(c: Context): Boolean =
        c.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true

    /**
     * Dans l'édition publique, tout téléchargement de modèle passe par cette confirmation : taille, et
     * avertissement en données mobiles. L'édition de la maison lance l'action directement, comme avant.
     */
    fun confirmerTelechargement(a: Activity, quoi: String, octets: Long, action: () -> Unit) {
        if (!Edition.publique) {
            action()
            return
        }
        val mobile = limite(a)
        val texte = buildString {
            append("$quoi : ${Modeles.taille(octets)} à télécharger une seule fois. Les modèles restent ensuite sur le téléphone ")
            append("et le calcul se fait sans connexion.")
            if (mobile) append("\n\nAttention : tu n'es pas en Wi-Fi. Ce téléchargement peut entamer ton forfait de données mobiles.")
        }
        AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (mobile) "Télécharger en données mobiles ?" else "Télécharger ${Modeles.taille(octets)} ?")
            .setMessage(texte)
            .setPositiveButton("Télécharger") { _, _ -> action() }
            .setNegativeButton("Annuler", null)
            .show()
    }
}
