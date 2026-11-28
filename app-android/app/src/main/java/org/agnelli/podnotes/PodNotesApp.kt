package org.agnelli.podnotes

import android.app.Application

/** Charge une seule fois, au démarrage, la liste des émissions choisies par l'auditeur. */
class PodNotesApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Plantages.installer(this)
        // un calcul inachevé lors de l'arrêt précédent devient une interruption à signaler et à reprendre
        Reprise.verifierAuDemarrage(this)
        Sources.charger(this)
        // clé Radio France saisie par l'auditeur (édition publique) : lue une fois, avant toute recherche
        if (BuildConfig.RADIO_FRANCE.isBlank()) RadioFrance.chargerCle(this)
        // les voix nommées ici servent au PC et au serveur : elles montent au démarrage, sans rien demander
        if (Partage.actif(this)) Thread { Partage.synchroniserVoix(this) }.start()
    }
}
