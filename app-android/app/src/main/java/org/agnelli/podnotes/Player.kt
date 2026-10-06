package org.agnelli.podnotes

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.view.KeyEvent
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import java.io.File

/** Un seul lecteur pour toute l'application, qui survit aux changements d'écran. */
object Player {
    private var mp: MediaPlayer? = null
    private var pret = false
    private var app: Context? = null
    private var focus: AudioFocusRequest? = null
    private val ecouteurs = LinkedHashSet<() -> Unit>()

    var episode: Episode? = null
        private set
    var vitesse = 1f
        private set

    val enLecture: Boolean get() = pret && mp?.isPlaying == true
    val estPret: Boolean get() = pret

    fun ecouter(f: () -> Unit) { ecouteurs.add(f) }
    fun oublier(f: () -> Unit) { ecouteurs.remove(f) }
    private fun signaler() {
        majSession()
        ecouteurs.toList().forEach { it() }
    }

    // ---- touches des écouteurs et de l'écran verrouillé -------------------------

    private var session: MediaSession? = null

    private fun session(ctx: Context): MediaSession = session ?: MediaSession(ctx, "PodNotes").apply {
        setCallback(object : MediaSession.Callback() {
            override fun onMediaButtonEvent(i: Intent): Boolean {
                @Suppress("DEPRECATION")
                val k = i.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return false
                if (k.action != KeyEvent.ACTION_DOWN || k.repeatCount > 0) return true
                val nom = when (k.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_NEXT -> "Piste suivante"
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Piste précédente"
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> "Lecture/pause"
                    KeyEvent.KEYCODE_MEDIA_PLAY -> "Lecture"
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> "Pause"
                    KeyEvent.KEYCODE_MEDIA_STOP -> "Stop"
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "Avance rapide"
                    KeyEvent.KEYCODE_MEDIA_REWIND -> "Retour rapide"
                    else -> return super.onMediaButtonEvent(i)
                }
                MainsLibres.noterTouche(ctx, nom)
                val geste = Reglages.gesteEcouteurs(ctx)
                when {
                    // pendant une remarque, n'importe quelle touche la termine
                    MainsLibres.actif -> MainsLibres.geste(ctx)
                    k.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT && geste == "suivante" -> MainsLibres.geste(ctx)
                    k.keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS && geste == "precedente" -> MainsLibres.geste(ctx)
                    k.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT || k.keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> sauter(30_000)
                    k.keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS || k.keyCode == KeyEvent.KEYCODE_MEDIA_REWIND -> sauter(-15_000)
                    k.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY -> jouer()
                    k.keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE || k.keyCode == KeyEvent.KEYCODE_MEDIA_STOP -> pause()
                    else -> basculer()
                }
                return true
            }

            override fun onPlay() = if (MainsLibres.actif) MainsLibres.geste(ctx) else jouer()
            override fun onPause() = if (MainsLibres.actif) MainsLibres.geste(ctx) else pause()
            override fun onSkipToNext() = sauter(30_000)
            override fun onSkipToPrevious() = sauter(-15_000)
            override fun onSeekTo(pos: Long) = aller(pos.toInt())
            override fun onStop() = pause()
        })
        isActive = true
    }.also { session = it }

    private fun majSession() {
        val s = session ?: return
        val etat = when {
            enLecture -> PlaybackState.STATE_PLAYING
            pret -> PlaybackState.STATE_PAUSED
            else -> PlaybackState.STATE_CONNECTING
        }
        s.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_STOP or
                        PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND
                )
                .setState(etat, position().toLong(), if (enLecture) vitesse else 0f)
                .build()
        )
        if (!s.isActive) s.isActive = true
    }

    private fun majMetadonnees(e: Episode) {
        val s = session ?: return
        s.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, e.titre)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, Sources.parId(e.source).nom)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duree().toLong())
                .build()
        )
    }

    fun charger(c: Context, e: Episode, fichier: File, lecture: Boolean) {
        val ctx = c.applicationContext
        app = ctx
        session(ctx)
        MainsLibres.preparer(ctx)
        if (episode?.guid == e.guid && mp != null) {
            if (lecture) jouer()
            return
        }
        liberer()
        episode = e
        val depart = Store.position(ctx, e.guid)
        val p = MediaPlayer()
        p.setAudioAttributes(attributs())
        p.setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK)
        p.setOnPreparedListener { pl ->
            pret = true
            if (depart in 1 until pl.duration - 3000) pl.seekTo(depart)
            majMetadonnees(e)
            if (lecture) jouer() else signaler()
        }
        p.setOnCompletionListener {
            Store.sauverPosition(ctx, e.guid, 0)
            Historique.finir(ctx, e.guid)
            PlaybackService.rafraichir()
            signaler()
        }
        p.setOnErrorListener { _, _, _ ->
            pret = false
            signaler()
            true
        }
        try {
            p.setDataSource(fichier.absolutePath)
            p.prepareAsync()
            mp = p
        } catch (ex: Exception) {
            p.release()
            episode = null
        }
        signaler()
    }

    fun position(): Int = if (pret) mp?.currentPosition ?: 0 else 0
    fun duree(): Int = if (pret) mp?.duration ?: 0 else 0

    fun jouer() {
        val p = mp ?: return
        val ctx = app ?: return
        if (!pret || !demanderFocus(ctx)) return
        episode?.let { sauterPubOuverture(ctx, it) }
        p.start()
        if (vitesse != 1f) appliquerVitesse(p)
        episode?.let { Historique.noter(ctx, it.guid, fini = position() >= seuilFin(ctx, it)) }
        PlaybackService.demarrer(ctx)
        surveillerFin()
        signaler()
    }

    // ---- fin d'écoute : la pub finale ou les dernières secondes ne comptent pas ----------------

    private val principal = android.os.Handler(android.os.Looper.getMainLooper())
    private var finConnue: Pair<String, Int>? = null

    /**
     * Position à partir de laquelle l'épisode est « terminé » : début de la pub qui clôt
     * l'épisode si la diarisation l'a repérée, sinon 10 secondes avant la fin.
     */
    fun seuilFin(c: Context, e: Episode): Int {
        finConnue?.let { (guid, s) -> if (guid == e.guid) return s }
        val d = if (pret && episode?.guid == e.guid) duree() else e.dureeSec * 1000
        if (d <= 0) return Int.MAX_VALUE
        var s = d - 10_000
        Diarisation.charger(c, e.guid)?.pubs?.filter { it.finMs >= d - 5_000 }?.minOfOrNull { it.debutMs }?.let { s = minOf(s, it) }
        // la durée exacte n'est connue qu'une fois le fichier ouvert : on ne mémorise qu'à ce moment-là
        if (pret && episode?.guid == e.guid) finConnue = Pair(e.guid, s)
        return s
    }

    /** La diarisation vient d'être calculée : le seuil de fin est à relire. */
    fun oublierFin() {
        finConnue = null
        finPub = null
        ouverture = null
    }

    /** Début de la pub qui clôt l'épisode, si la diarisation en a trouvé une. */
    private fun pubFinale(c: Context, e: Episode): Int? {
        val d = if (pret && episode?.guid == e.guid) duree() else e.dureeSec * 1000
        if (d <= 0) return null
        return Diarisation.charger(c, e.guid)?.pubs?.filter { it.finMs >= d - 5_000 && it.debutMs > d / 2 }?.minOfOrNull { it.debutMs }
    }

    private var finPub: Pair<String, Int?>? = null
    private var ouverture: Pair<String, Pub?>? = null

    /**
     * Si la lecture se trouve dans la pub d'ouverture (commencée dans les 2 premières minutes,
     * comme la détecte l'analyse), on saute directement à sa fin.
     */
    private fun sauterPubOuverture(c: Context, e: Episode) {
        if (!Reglages.sauterDebut(c)) return
        val pub = (ouverture?.takeIf { it.first == e.guid } ?: Pair(
            e.guid,
            Diarisation.charger(c, e.guid)?.pubs?.firstOrNull { it.debutMs <= 120_000 && it.finMs < maxOf(duree(), 1) / 2 },
        ).also { if (it.second != null || Diarisation.existe(c, e.guid)) ouverture = it }).second ?: return
        val pos = position()
        // un peu de marge avant : la diarisation place le début de la pub à la première voix entendue
        if (pos >= pub.debutMs - 3_000 && pos < pub.finMs - 1_000) {
            mp?.seekTo(pub.finMs)
            memoriser()
        }
    }

    private val verifFin = object : Runnable {
        override fun run() {
            val e = episode ?: return
            val ctx = app ?: return
            if (!enLecture) return
            // pub d'ouverture : vérifiée pendant toute l'écoute, pas seulement à l'ouverture du fichier
            // (l'épisode a souvent été chargé avant que la diarisation n'existe)
            sauterPubOuverture(ctx, e)
            val pos = position()
            val dejaFini = Historique.estFini(ctx, e.guid)
            val pub = (finPub?.takeIf { it.first == e.guid } ?: Pair(e.guid, pubFinale(ctx, e)).also { finPub = it }).second
            if (pub != null && Reglages.arreterFin(ctx) && pos >= pub && !dejaFini) {
                // arrivé à la pub de fin : on s'arrête là, épisode terminé
                pause()
                Historique.finir(ctx, e.guid)
                signaler()
                return
            }
            if (pos >= seuilFin(ctx, e) && !dejaFini) {
                Historique.finir(ctx, e.guid)
                signaler()
            }
            principal.postDelayed(this, if ((pub != null && pub - pos < 15_000) || pos < 150_000) 500L else 3_000L)
        }
    }

    private fun surveillerFin() {
        finPub = null
        principal.removeCallbacks(verifFin)
        principal.postDelayed(verifFin, 1_000)
    }

    fun pause() {
        val p = mp ?: return
        if (pret && p.isPlaying) p.pause()
        memoriser()
        PlaybackService.rafraichir()
        signaler()
    }

    fun basculer() = if (enLecture) pause() else jouer()

    fun aller(ms: Int) {
        val p = mp ?: return
        if (!pret) return
        p.seekTo(ms.coerceIn(0, maxOf(0, p.duration - 500)))
        memoriser()
        signaler()
    }

    fun sauter(delta: Int) = aller(position() + delta)

    fun changerVitesse(v: Float) {
        vitesse = v
        val p = mp
        if (p != null && pret && p.isPlaying) appliquerVitesse(p)
        signaler()
    }

    /** Sur un lecteur en pause, setPlaybackParams relance la lecture : on ne l'applique qu'en lecture. */
    private fun appliquerVitesse(p: MediaPlayer) {
        try {
            p.playbackParams = p.playbackParams.setSpeed(vitesse)
        } catch (ex: Exception) {
            // format ne supportant pas le changement de vitesse : on reste à 1×
        }
    }

    fun memoriser() {
        val e = episode ?: return
        val ctx = app ?: return
        if (pret) Store.sauverPosition(ctx, e.guid, position())
    }

    fun liberer() {
        memoriser()
        mp?.release()
        mp = null
        pret = false
        episode = null
        val ctx = app
        val r = focus
        if (ctx != null && r != null) {
            (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).abandonAudioFocusRequest(r)
        }
    }

    private fun attributs() = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private fun demanderFocus(c: Context): Boolean {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val r = focus ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributs())
            .setOnAudioFocusChangeListener { ch ->
                if (ch == AudioManager.AUDIOFOCUS_LOSS || ch == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause()
            }
            .build()
            .also { focus = it }
        return am.requestAudioFocus(r) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }
}

/**
 * Garde la lecture en vie écran éteint : HyperOS tue sans prévenir un processus
 * qui joue du son sans service au premier plan.
 */
class PlaybackService : Service() {
    companion object {
        private const val CANAL = "lecture"
        private const val ID = 7
        const val BASCULER = "org.agnelli.podnotes.BASCULER"
        const val FERMER = "org.agnelli.podnotes.FERMER"
        private var instance: PlaybackService? = null

        fun demarrer(c: Context) {
            val s = instance
            if (s != null && s.auPremierPlan) {
                s.afficher(false)
                return
            }
            ContextCompat.startForegroundService(c, Intent(c, PlaybackService::class.java))
        }

        fun rafraichir() {
            instance?.afficher(false)
        }

        /** Remarque aux écouteurs : le service doit être au premier plan avec le type micro. */
        fun demarrerMicro(c: Context) {
            val s = instance
            if (s != null) {
                s.afficher(!s.auPremierPlan)
            } else {
                try {
                    demarrer(c)
                } catch (e: Exception) {
                    // démarrage refusé en arrière-plan : l'enregistrement tentera quand même
                }
            }
        }

        /**
         * Type micro ajouté quand l'accès est accordé : un service lancé pendant que l'écran
         * d'écoute est visible garde ainsi le droit d'enregistrer, écran éteint compris.
         */
        private fun types(c: Context): Int {
            var t = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            if (Build.VERSION.SDK_INT >= 30 &&
                c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            return t
        }
    }

    private val casque = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) Player.pause()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CANAL, "Lecture", NotificationManager.IMPORTANCE_LOW))
        ContextCompat.registerReceiver(
            this, casque, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // obligatoire après startForegroundService, même si l'on repart aussitôt en pause
        afficher(true)
        when (intent?.action) {
            BASCULER -> Player.basculer()
            FERMER -> {
                if (MainsLibres.actif) MainsLibres.annuler("Remarque annulée.", relancer = false)
                Player.pause()
                h.removeCallbacks(detacher)
                stopForeground(STOP_FOREGROUND_REMOVE)
                auPremierPlan = false
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(casque)
        } catch (ex: Exception) {
        }
        h.removeCallbacks(detacher)
        auPremierPlan = false
        instance = null
        super.onDestroy()
    }

    fun afficher(premierPlanExige: Boolean) {
        val n = notification()
        val nm = getSystemService(NotificationManager::class.java)
        // pendant une remarque aux écouteurs, la lecture est en pause mais le service doit rester au premier plan
        val garder = Player.enLecture || MainsLibres.actif
        try {
            if (garder || premierPlanExige) {
                h.removeCallbacks(detacher)
                // déjà au premier plan : on ne fait que redessiner, pour ne pas perdre le type micro
                // obtenu quand l'écran était visible (Android le refuse depuis l'arrière-plan)
                if (auPremierPlan && !premierPlanExige) {
                    nm.notify(ID, n)
                } else {
                    if (Build.VERSION.SDK_INT >= 30) {
                        try {
                            startForeground(ID, n, types(this))
                        } catch (ex: Exception) {
                            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                        }
                    } else if (Build.VERSION.SDK_INT >= 29) {
                        startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                    } else {
                        startForeground(ID, n)
                    }
                    auPremierPlan = true
                }
            } else {
                // en pause : on reste au premier plan une demi-heure, pour qu'une remarque aux
                // écouteurs reste possible pendant une pause ; ensuite la notification se libère
                nm.notify(ID, n)
                h.removeCallbacks(detacher)
                h.postDelayed(detacher, 30 * 60_000L)
            }
        } catch (ex: Exception) {
            nm.notify(ID, n)
        }
    }

    private var auPremierPlan = false
    private val h = android.os.Handler(android.os.Looper.getMainLooper())
    private val detacher = Runnable {
        if (!Player.enLecture && !MainsLibres.actif) {
            stopForeground(STOP_FOREGROUND_DETACH)
            auPremierPlan = false
            getSystemService(NotificationManager::class.java).notify(ID, notification())
        }
    }

    private fun notification(): Notification {
        val e = Player.episode
        val joue = Player.enLecture
        val drapeaux = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val ouvrir = PendingIntent.getActivity(
            this, 0,
            Intent(this, PlayerActivity::class.java)
                .putExtra(PlayerActivity.GUID, e?.guid)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            drapeaux
        )
        val bascule = PendingIntent.getService(this, 1, Intent(this, PlaybackService::class.java).setAction(BASCULER), drapeaux)
        val ferme = PendingIntent.getService(this, 2, Intent(this, PlaybackService::class.java).setAction(FERMER), drapeaux)
        return Notification.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(e?.titre ?: getString(R.string.app_name))
            .setContentText(
                when {
                    MainsLibres.actif -> "Remarque aux écouteurs…"
                    joue -> "Lecture en cours"
                    else -> "En pause à ${Store.court(Player.position())}"
                }
            )
            .setContentIntent(ouvrir)
            .setOngoing(joue)
            .setShowWhen(false)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, if (joue) R.drawable.ic_pause else R.drawable.ic_play),
                    if (joue) "Pause" else "Lecture", bascule
                ).build()
            )
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stop), "Fermer", ferme).build())
            .build()
    }
}
