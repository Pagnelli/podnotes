package org.agnelli.podnotes

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Remarques partagées entre l'écran d'écoute et la dictée aux écouteurs :
 * la transcription d'une note vocale continue même quand aucun écran n'est ouvert.
 */
object Remarques {
    private val ecouteurs = LinkedHashSet<(String) -> Unit>()
    private val principal = Handler(Looper.getMainLooper())

    fun ecouter(f: (String) -> Unit) { ecouteurs.add(f) }
    fun oublier(f: (String) -> Unit) { ecouteurs.remove(f) }
    fun signaler(guid: String) = principal.post { ecouteurs.toList().forEach { it(guid) } }

    fun modifier(c: Context, guid: String, id: Long, maj: (Note) -> Unit) {
        val app = c.applicationContext
        synchronized(this) {
            val l = Store.notes(app, guid)
            l.firstOrNull { it.id == id }?.let(maj)
            Store.sauverNotes(app, guid, l)
        }
        signaler(guid)
    }

    fun ajouter(c: Context, guid: String, n: Note) {
        synchronized(this) {
            val l = Store.notes(c, guid)
            l.add(n)
            Store.sauverNotes(c, guid, l)
        }
        signaler(guid)
        // note écrite : le texte est déjà là, l'IA peut proposer sa réponse
        if (n.texte.isNotBlank()) IA.proposerReponse(c, guid, n.id)
    }

    /** Transcrit une note vocale ; installe d'abord Whisper si besoin. */
    fun transcrire(c: Context, guid: String, id: Long) {
        val app = c.applicationContext
        val n = Store.notes(app, guid).firstOrNull { it.id == id } ?: return
        val audio = n.audio ?: return
        val m = Modeles.asrParId(Reglages.asr(app))
        // édition publique : jamais de téléchargement lourd déclenché par une note ; l'enregistrement est gardé
        if (Edition.publique && !Fonctions.transcription(app)) {
            modifier(app, guid, id) { it.etat = "erreur:transcription désactivée (Réglages › Écoute › Fonctions) ; l'enregistrement est gardé" }
            return
        }
        if (Edition.publique && !Modeles.asrInstalle(app, m) && !Modeles.asrEnTelechargement(m)) {
            modifier(app, guid, id) {
                it.etat = "erreur:installe d'abord ${m.nom} (${Modeles.taille(m.octets)}, en Wi-Fi) dans Réglages › Calcul › Transcription ; l'enregistrement est gardé"
            }
            return
        }
        if (!Modeles.asrInstalle(app, m)) {
            modifier(app, guid, id) { it.etat = "installation" }
            Modeles.telechargerAsr(app, m) { ok ->
                if (ok) transcrire(app, guid, id) else modifier(app, guid, id) { it.etat = "erreur:téléchargement de ${m.nom} impossible" }
            }
            return
        }
        modifier(app, guid, id) { it.etat = "transcription" }
        Transcripteur.transcrire(app, NotesVocales.fichier(app, audio)) { texte, erreur ->
            modifier(app, guid, id) {
                if (!texte.isNullOrBlank()) {
                    it.texte = texte
                    it.etat = null
                } else {
                    it.etat = "erreur:" + (erreur ?: "aucune parole reconnue")
                }
            }
            if (!texte.isNullOrBlank()) IA.proposerReponse(app, guid, id)
        }
    }
}

/**
 * Remarque dictée aux écouteurs, téléphone dans la poche.
 * Geste (double appui réglé sur « piste suivante ») → pause → « J'écoute ta remarque »
 * → enregistrement par le micro des écouteurs → fin au silence ou au geste suivant
 * → « C'est noté » → la lecture reprend. La note est une note vocale ordinaire, transcrite ensuite.
 */
object MainsLibres {
    enum class Phase { REPOS, PREPARATION, ECOUTE, CLOTURE }

    @Volatile var phase = Phase.REPOS
        private set
    val actif: Boolean get() = phase != Phase.REPOS
    /** Épisode sur lequel porte la remarque en cours. */
    var guid: String? = null
        private set

    private val h = Handler(Looper.getMainLooper())
    private val ecouteurs = LinkedHashSet<() -> Unit>()
    private var app: Context? = null
    private var tts: TextToSpeech? = null
    private var ttsPret = false
    private val apresParole = HashMap<String, () -> Unit>()
    private var enr: Enregistreur? = null
    private var instant = 0
    private var reprendre = false
    private var id = 0L
    private var nomFichier = ""
    private var ecouteursBt = false
    private var verrou: PowerManager.WakeLock? = null
    private var jeton = 0

    fun ecouter(f: () -> Unit) { ecouteurs.add(f) }
    fun oublier(f: () -> Unit) { ecouteurs.remove(f) }
    private fun signaler() = ecouteurs.toList().forEach { it() }

    /** Prépare la voix de synthèse à l'avance : sa première initialisation prend une seconde. */
    fun preparer(c: Context) {
        if (tts != null) return
        val ctx = c.applicationContext
        app = ctx
        var moteur: TextToSpeech? = null
        moteur = TextToSpeech(ctx) { statut ->
            val t = moteur ?: return@TextToSpeech
            if (statut == TextToSpeech.SUCCESS) {
                t.language = Locale.FRANCE
                ttsPret = true
            }
        }
        moteur.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(u: String?) {}
            override fun onDone(u: String?) = terminerParole(u)
            @Deprecated("remplacée par onError(String, Int)")
            override fun onError(u: String?) = terminerParole(u)
            override fun onError(u: String?, code: Int) = terminerParole(u)
        })
        tts = moteur
    }

    private fun terminerParole(u: String?) {
        h.post { u?.let { apresParole.remove(it) }?.invoke() }
    }

    /** Journal de la dernière touche reçue des écouteurs, affiché dans les réglages. */
    fun noterTouche(c: Context, nom: String) {
        val heure = SimpleDateFormat("HH:mm:ss", Locale.FRANCE).format(Date())
        c.getSharedPreferences("ecouteurs", Context.MODE_PRIVATE).edit().putString("derniere", "$nom à $heure").apply()
    }

    fun derniereTouche(c: Context): String? =
        c.getSharedPreferences("ecouteurs", Context.MODE_PRIVATE).getString("derniere", null)

    /** Le geste des écouteurs : démarre une remarque, ou termine celle en cours. */
    fun geste(c: Context) {
        when (phase) {
            Phase.REPOS -> demarrer(c)
            Phase.ECOUTE -> terminer(garder = true)
            Phase.PREPARATION -> annuler("Remarque annulée")
            Phase.CLOTURE -> {}
        }
    }

    fun demarrer(c: Context) {
        val ctx = c.applicationContext
        app = ctx
        preparer(ctx)
        if (phase != Phase.REPOS) return
        val e = Player.episode
        if (e == null || !Player.estPret) {
            dire("Lance d'abord un épisode dans PodNotes.")
            return
        }
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            dire("Autorise le micro dans PodNotes pour dicter une remarque.")
            return
        }
        guid = e.guid
        reprendre = Player.enLecture
        instant = Player.position()
        phase = Phase.PREPARATION
        val moi = ++jeton
        signaler()
        verrou = (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PodNotes:remarque").apply { acquire(10 * 60_000L) }
        // le service reste au premier plan pendant toute la remarque, micro compris
        Player.pause()
        PlaybackService.demarrerMicro(ctx)

        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val cible = ouvrirMicroEcouteurs(am)
        ecouteursBt = cible != null
        val debut = SystemClock.uptimeMillis()
        // le passage des écouteurs en mode « appel » prend jusqu'à deux secondes
        val attente = object : Runnable {
            override fun run() {
                if (moi != jeton || phase != Phase.PREPARATION) return
                val pret = cible == null || microEcouteursActif(am, cible)
                if (!pret && SystemClock.uptimeMillis() - debut < 3000) {
                    h.postDelayed(this, 100)
                    return
                }
                if (!pret) {
                    fermerMicroEcouteurs(am)
                    ecouteursBt = false
                }
                dire("J'écoute ta remarque.") {
                    if (moi == jeton && phase == Phase.PREPARATION) h.postDelayed({ commencerEcoute(ctx, am, moi) }, 150)
                }
            }
        }
        h.post(attente)
    }

    private fun commencerEcoute(ctx: Context, am: AudioManager, moi: Int) {
        if (moi != jeton || phase != Phase.PREPARATION) return
        id = System.currentTimeMillis()
        nomFichier = "note-$id.wav"
        val entree = if (ecouteursBt) {
            am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || (Build.VERSION.SDK_INT >= 31 && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
        } else null
        val source = if (ecouteursBt) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION
        val e = Enregistreur(NotesVocales.fichier(ctx, nomFichier), source, entree)
        if (!e.demarrer()) {
            annuler("Le micro est indisponible.")
            return
        }
        enr = e
        phase = Phase.ECOUTE
        signaler()
        h.postDelayed(surveillance, 100)
    }

    private val surveillance = object : Runnable {
        override fun run() {
            val e = enr ?: return
            if (phase != Phase.ECOUTE) return
            val ctx = app ?: return
            val dureeMs = e.echantillons * 1000 / NotesVocales.CADENCE
            val silenceMs = if (e.derniereVoix < 0) dureeMs else (e.echantillons - e.derniereVoix) * 1000 / NotesVocales.CADENCE
            when {
                dureeMs >= 2500 && e.creteMax == 0 -> annuler("Le micro est bloqué par le téléphone. Ouvre PodNotes et réessaie.")
                e.derniereVoix < 0 && dureeMs >= 8000 -> annuler("Je n'ai rien entendu.")
                e.derniereVoix >= 0 && silenceMs >= Reglages.silenceEcouteurs(ctx) -> terminer(garder = true)
                dureeMs >= 180_000 -> terminer(garder = true)
                else -> h.postDelayed(this, 100)
            }
        }
    }

    /** Fin normale : la note est enregistrée puis transcrite. */
    fun terminer(garder: Boolean) {
        val ctx = app ?: return
        if (phase != Phase.ECOUTE) {
            if (phase == Phase.PREPARATION) annuler("Remarque annulée")
            return
        }
        h.removeCallbacks(surveillance)
        val e = enr
        enr = null
        e?.arreter()
        val g = guid
        val fichier = NotesVocales.fichier(ctx, nomFichier)
        if (garder && g != null && e != null && e.derniereVoix >= 0 && e.dureeMs >= 700) {
            val recul = Reglages.reculEcouteurs(ctx)
            val n = Note(id, maxOf(0, instant - recul), "vocal", "", id, decalageMs = recul, audio = nomFichier, etat = "transcription")
            Remarques.ajouter(ctx, g, n)
            Remarques.transcrire(ctx, g, n.id)
            cloturer("C'est noté.")
        } else {
            fichier.delete()
            cloturer("Remarque annulée.")
        }
    }

    fun annuler(message: String, relancer: Boolean = true) {
        val ctx = app ?: return
        if (phase == Phase.REPOS || phase == Phase.CLOTURE) return
        if (!relancer) reprendre = false
        h.removeCallbacks(surveillance)
        enr?.let {
            it.arreter()
            NotesVocales.fichier(ctx, nomFichier).delete()
        }
        enr = null
        cloturer(message)
    }

    private fun cloturer(message: String) {
        val ctx = app ?: return
        phase = Phase.CLOTURE
        val moi = ++jeton
        signaler()
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        dire(message) {
            if (moi != jeton) return@dire
            fermerMicroEcouteurs(am)
            ecouteursBt = false
            // laisser les écouteurs revenir en mode musique avant de relancer la lecture
            h.postDelayed({
                if (moi != jeton) return@postDelayed
                phase = Phase.REPOS
                guid = null
                verrou?.let { if (it.isHeld) it.release() }
                verrou = null
                if (reprendre) Player.jouer() else PlaybackService.rafraichir()
                reprendre = false
                signaler()
            }, 600)
        }
    }

    // ---------------------------------------------------------------- voix

    private var numero = 0

    /** Parle, puis appelle `ensuite`. Sans synthèse vocale : un bip, et on continue. */
    private fun dire(texte: String, ensuite: () -> Unit = {}) {
        val t = tts
        var fait = false
        val suite = { if (!fait) { fait = true; ensuite() } }
        if (t == null || !ttsPret) {
            try {
                ToneGenerator(if (ecouteursBt) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC, 80)
                    .startTone(ToneGenerator.TONE_PROP_BEEP, 200)
            } catch (e: Exception) {
            }
            h.postDelayed(suite, 400)
            return
        }
        val u = "pn-${++numero}"
        apresParole[u] = suite
        t.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(if (ecouteursBt) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        t.speak(texte, TextToSpeech.QUEUE_FLUSH, Bundle(), u)
        // filet de sécurité si le moteur ne signale jamais la fin
        h.postDelayed({ apresParole.remove(u)?.invoke() }, 1500L + texte.length * 90L)
    }

    // ---------------------------------------------------------------- micro des écouteurs

    /** Bascule les écouteurs Bluetooth en mode micro. null : pas d'écouteurs, on prendra le micro du téléphone. */
    private fun ouvrirMicroEcouteurs(am: AudioManager): AudioDeviceInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= 31) {
                val d = am.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                } ?: return null
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                if (am.setCommunicationDevice(d)) d else { am.mode = AudioManager.MODE_NORMAL; null }
            } else {
                val d = am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
                    ?: return null
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                @Suppress("DEPRECATION")
                am.startBluetoothSco()
                @Suppress("DEPRECATION")
                am.isBluetoothScoOn = true
                d
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun microEcouteursActif(am: AudioManager, d: AudioDeviceInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 31) am.communicationDevice?.id == d.id
        else @Suppress("DEPRECATION") am.isBluetoothScoOn

    private fun fermerMicroEcouteurs(am: AudioManager) {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isBluetoothScoOn = false
                @Suppress("DEPRECATION")
                am.stopBluetoothSco()
            }
            am.mode = AudioManager.MODE_NORMAL
        } catch (e: Exception) {
        }
    }
}
