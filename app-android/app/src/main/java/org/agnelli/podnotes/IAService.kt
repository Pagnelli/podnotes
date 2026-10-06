package org.agnelli.podnotes

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

/** Une demande faite à l'IA. */
sealed class TacheIA(val guid: String) {
    class Resume(guid: String) : TacheIA(guid)
    class ReponseNote(guid: String, val noteId: Long) : TacheIA(guid)
    class Article(guid: String, val type: TypeArticle, val instruction: String = "") : TacheIA(guid)
    class Question(guid: String, val echangeId: Long) : TacheIA(guid)
    /** Propose des noms aux voix encore anonymes d'après ce que dit l'animateur (à valider par l'auditeur). */
    class Locuteurs(guid: String) : TacheIA(guid)

    val libelle: String
        get() = when (this) {
            is Resume -> "Résumé"
            is ReponseNote -> "Réponse à une remarque"
            is Article -> type.nom
            is Question -> "Réponse à ta question"
            is Locuteurs -> "Qui parle ?"
        }
}

/**
 * File des calculs d'IA : un seul à la fois, et jamais pendant une diarisation ou une
 * transcription (téléphone déjà à pleine charge). Les écrans suivent l'état par `ecouter`.
 */
object IA {
    class Etat(val tache: TacheIA) {
        val debut = SystemClock.elapsedRealtime()
        @Volatile var etape = "En attente"
    }

    private val file = ConcurrentLinkedQueue<TacheIA>()
    @Volatile var courant: Etat? = null
        internal set
    /** Dernière erreur par épisode et par type de tâche, pour l'afficher à côté du bouton. */
    val erreurs = java.util.concurrent.ConcurrentHashMap<String, String>()

    private val ecouteurs = LinkedHashSet<() -> Unit>()
    private val principal = Handler(Looper.getMainLooper())

    fun ecouter(f: () -> Unit) { ecouteurs.add(f) }
    fun oublier(f: () -> Unit) { ecouteurs.remove(f) }
    internal fun signaler() = principal.post { ecouteurs.toList().forEach { it() } }

    fun cle(t: TacheIA): String = when (t) {
        is TacheIA.Resume -> "${t.guid}:resume"
        is TacheIA.ReponseNote -> "${t.guid}:note:${t.noteId}"
        is TacheIA.Article -> "${t.guid}:article:${t.type.id}"
        is TacheIA.Question -> "${t.guid}:question:${t.echangeId}"
        is TacheIA.Locuteurs -> "${t.guid}:locuteurs"
    }

    fun enAttente(t: TacheIA): Boolean = courant?.tache?.let { cle(it) == cle(t) } == true || file.any { cle(it) == cle(t) }

    /** Tâches de cet épisode encore à faire, en cours comprise. */
    fun enCoursPour(guid: String): List<TacheIA> = listOfNotNull(courant?.tache?.takeIf { it.guid == guid }) + file.filter { it.guid == guid }

    fun taille() = file.size + (if (courant != null) 1 else 0)

    fun demander(c: Context, t: TacheIA) {
        if (enAttente(t)) return
        erreurs.remove(cle(t))
        file.add(t)
        if (t is TacheIA.ReponseNote) Remarques.modifier(c, t.guid, t.noteId) { it.reponseEtat = "attente" }
        ContextCompat.startForegroundService(c, Intent(c, IAService::class.java))
        signaler()
    }

    internal fun suivante(): TacheIA? = file.poll()

    /** Nouvelle question sur l'épisode : gardée dans la conversation, puis mise dans la file. */
    fun poserQuestion(c: Context, guid: String, question: String) {
        if (question.isBlank()) return
        val e = Productions.ajouterQuestion(c, guid, question)
        demander(c.applicationContext, TacheIA.Question(guid, e.id))
    }

    fun annulerTout() {
        file.clear()
        signaler()
    }

    /**
     * Réponse automatique : appelée dès qu'une remarque a son texte (note écrite enregistrée,
     * note vocale transcrite). Ne fait rien si l'IA n'est pas prête ou si l'épisode n'a pas de transcription.
     */
    fun proposerReponse(c: Context, guid: String, noteId: Long) {
        if (!ReglagesIA.prete(c) || !ReglagesIA.reponseAuto(c)) return
        if (!Transcriptions.existe(c, guid)) return
        val n = Store.notes(c, guid).firstOrNull { it.id == noteId } ?: return
        if (n.texte.isBlank() || n.reponse != null) return
        demander(c.applicationContext, TacheIA.ReponseNote(guid, noteId))
    }

    /** Durée écoulée du calcul en cours, lisible. */
    fun ecoule(): String? = courant?.let { Store.court((SystemClock.elapsedRealtime() - it.debut).toInt()) }
}

class IAService : Service() {
    companion object {
        private const val CANAL = "ia"
        private const val ID = 11
        private const val ID_FIN = 12
    }

    @Volatile private var actif = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CANAL, "Intelligence artificielle", NotificationManager.IMPORTANCE_LOW))
        premierPlan(notification("Préparation…", null))
        if (!actif) {
            actif = true
            Thread { boucle() }.start()
        }
        return START_NOT_STICKY
    }

    private fun premierPlan(n: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(ID, n)
        } catch (e: Exception) {
            getSystemService(NotificationManager::class.java).notify(ID, n)
        }
    }

    private fun boucle() {
        val verrou = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "podnotes:ia")
        verrou.acquire(2 * 3_600_000L)
        val nm = getSystemService(NotificationManager::class.java)
        try {
            while (true) {
                // la diarisation et la transcription passent d'abord
                while (Diarisation.enCours()) {
                    nm.notify(ID, notification("En attente de la fin de la diarisation…", null))
                    Thread.sleep(10_000)
                }
                val t = IA.suivante() ?: break
                val etat = IA.Etat(t)
                IA.courant = etat
                IA.signaler()
                nm.notify(ID, notification("${t.libelle} · calcul en cours", t.guid))
                try {
                    executer(t, etat)
                } catch (ex: Throwable) {
                    val msg = ex.message ?: ex.javaClass.simpleName
                    IA.erreurs[IA.cle(t)] = msg
                    if (t is TacheIA.ReponseNote) Remarques.modifier(this, t.guid, t.noteId) { it.reponseEtat = "erreur:$msg" }
                    if (t is TacheIA.Question) Productions.majEchange(this, t.guid, t.echangeId) { it.copy(etat = "erreur:$msg") }
                    nm.notify(ID_FIN, notification("${t.libelle} impossible : $msg", t.guid, fin = true))
                }
                IA.courant = null
                IA.signaler()
            }
        } finally {
            IA.courant = null
            IA.signaler()
            // le modèle local occupe plusieurs Go : libéré dès que la file est vide
            Local.liberer()
            if (verrou.isHeld) verrou.release()
            actif = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun executer(t: TacheIA, etat: IA.Etat) {
        val c = applicationContext
        val e = Catalogue.trouver(c, t.guid) ?: throw IllegalStateException("épisode introuvable")
        etat.etape = "Lecture de la transcription"
        if (t is TacheIA.Locuteurs) return quiParle(c, e, etat)
        val tr = (if (t is TacheIA.Resume) Consignes.transcription(c, e) else Consignes.contexte(c, e))
            ?: throw IllegalStateException("transcris d'abord l'épisode")
        val moteur = ReglagesIA.nomMoteur(c)
        when (t) {
            is TacheIA.Resume -> {
                // émission longue et modèle du téléphone : tranche par tranche, sinon la demande dépasse sa fenêtre
                val parties = if (ReglagesIA.fournisseur(c) == Fournisseur.LOCAL) Consignes.decouper(tr, Consignes.PART_MAX) else listOf(tr)
                val r = if (parties.size == 1) {
                    val (s, m) = Consignes.resume(c, e, tr)
                    etat.etape = "Rédaction du résumé"
                    IA.signaler()
                    Moteur.generer(c, s, m, 1_200)
                } else {
                    val notes = parties.mapIndexed { i, part ->
                        etat.etape = "Lecture de la tranche ${i + 1} sur ${parties.size}"
                        IA.signaler()
                        val (s, m) = Consignes.resumePartiel(c, e, part, i + 1, parties.size)
                        Moteur.generer(c, s, m, 800).texte
                    }
                    etat.etape = "Rédaction du résumé"
                    IA.signaler()
                    val (s, m) = Consignes.resumeAssemble(c, e, notes)
                    Moteur.generer(c, s, m, 1_200)
                }
                val comment = if (parties.size > 1) "$moteur · en ${parties.size} tranches" else moteur
                Productions.sauverResume(c, t.guid, r.texte, comment)
                getSystemService(NotificationManager::class.java).notify(ID_FIN, notification("Résumé prêt · ${e.titre}", t.guid, fin = true))
            }
            is TacheIA.ReponseNote -> {
                val n = Store.notes(c, t.guid).firstOrNull { it.id == t.noteId } ?: return
                if (n.texte.isBlank()) throw IllegalStateException("la remarque n'a pas encore de texte")
                Remarques.modifier(c, t.guid, t.noteId) { it.reponseEtat = "calcul" }
                val extraits = if (ReglagesIA.wikipedia(c)) {
                    etat.etape = "Recherche sur Wikipédia"
                    IA.signaler()
                    Consignes.wikipedia(Consignes.motsCles(n.texte), 2)
                } else emptyList()
                val (s, m) = Consignes.reponse(c, e, tr, n, extraits)
                etat.etape = "Rédaction de la réponse"
                IA.signaler()
                val r = Moteur.generer(c, s, m, ReglagesIA.longueur(c).jetons)
                Remarques.modifier(c, t.guid, t.noteId) {
                    it.reponse = r.texte
                    it.reponseEtat = null
                }
            }
            is TacheIA.Article -> {
                val notes = Store.notes(c, t.guid)
                val extraits = if (ReglagesIA.wikipedia(c)) {
                    etat.etape = "Recherche sur Wikipédia"
                    IA.signaler()
                    val requete = (e.invites.map { it.nom } + listOfNotNull(e.animateur)).take(3).joinToString(" ") +
                        " " + Consignes.motsCles(notes.joinToString(" ") { it.texte })
                    Consignes.wikipedia(requete.trim(), 3)
                } else emptyList()
                val (s, m) = Consignes.article(c, e, tr, notes, t.type, extraits, t.instruction)
                etat.etape = "Rédaction : ${t.type.nom.lowercase(Locale.FRANCE)}"
                IA.signaler()
                val r = Moteur.generer(c, s, m, t.type.jetons)
                val html = Consignes.versHtml(r.texte, e, t.type, Reglages.donneurOrdre(c))
                Productions.sauverArticle(c, t.guid, t.type, html, r.texte)
                getSystemService(NotificationManager::class.java).notify(ID_FIN, notification("${t.type.nom} prêt · ${e.titre}", t.guid, fin = true))
            }
            is TacheIA.Question -> {
                val historique = Productions.conversation(c, t.guid)
                val ech = historique.firstOrNull { it.id == t.echangeId } ?: return
                Productions.majEchange(c, t.guid, ech.id) { it.copy(etat = "calcul") }
                IA.signaler()
                val extraits = if (ReglagesIA.wikipedia(c)) {
                    etat.etape = "Recherche sur Wikipédia"
                    IA.signaler()
                    Consignes.wikipedia(Consignes.motsCles(ech.question), 2)
                } else emptyList()
                val (s, m) = Consignes.question(
                    c, e, tr, Store.notes(c, t.guid), historique.filter { it.id != ech.id }, ech.question, extraits,
                )
                etat.etape = "Rédaction de la réponse"
                IA.signaler()
                val r = Moteur.generer(c, s, m, ReglagesIA.longueur(c).jetons)
                Productions.majEchange(c, t.guid, ech.id) { it.copy(reponse = r.texte, etat = null) }
            }
            is TacheIA.Locuteurs -> Unit   // traité plus haut (quiParle), sans la transcription mise en forme
        }
    }

    /** « Qui parle ? » : une demande par lot de voix anonymes ; les noms restent des propositions. */
    private fun quiParle(c: android.content.Context, e: Episode, etat: IA.Etat) {
        val r = Diarisation.charger(c, e.guid) ?: throw IllegalStateException("pas de diarisation")
        val tr = Transcriptions.charger(c, e.guid) ?: throw IllegalStateException("transcris d'abord l'épisode")
        val lots = QuiParle.demandes(c, e, r, tr)
        Propositions.noterTentative(c, e.guid, QuiParle.anonymes(c, e.guid, r))
        var trouves = 0
        lots.forEachIndexed { i, (s, m, ids) ->
            etat.etape = if (lots.size > 1) "Écoute des annonces, lot ${i + 1} sur ${lots.size}" else "Écoute des annonces de l'animateur"
            IA.signaler()
            val p = QuiParle.interpreter(c, e.guid, Moteur.generer(c, s, m, 500).texte, ids)
            Propositions.ecrire(c, e.guid, p)
            trouves += p.size
        }
        if (trouves > 0) {
            getSystemService(NotificationManager::class.java).notify(
                ID_FIN, notification("$trouves nom${if (trouves > 1) "s" else ""} proposé${if (trouves > 1) "s" else ""} par l'IA, à valider · ${e.titre}", e.guid, fin = true),
            )
        }
    }

    private fun notification(texte: String, guid: String?, fin: Boolean = false): Notification {
        val b = Notification.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("PodNotes · IA")
            .setContentText(texte)
            .setShowWhen(fin)
            .setOngoing(!fin)
            .setAutoCancel(fin)
        if (guid != null) {
            b.setContentIntent(
                PendingIntent.getActivity(
                    this, guid.hashCode(),
                    Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.GUID, guid).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
        }
        return b.build()
    }
}


/** Plantages : enregistrés pour être montrés et envoyés au lancement suivant. */
object Plantages {
    private fun fichier(c: Context) = java.io.File(c.filesDir, "plantage.txt")

    fun installer(c: Context) {
        val app = c.applicationContext
        val precedent = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { fil, ex ->
            runCatching {
                val trace = java.io.StringWriter().also { ex.printStackTrace(java.io.PrintWriter(it)) }.toString()
                val quand = java.text.SimpleDateFormat("d MMMM yyyy à HH:mm:ss", Locale.FRANCE).format(java.util.Date())
                fichier(app).writeText(
                    "PodNotes ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.RELEASE} · " +
                        "${Build.MANUFACTURER} ${Build.MODEL}\n$quand · fil « ${fil.name} »\n\n$trace"
                )
            }
            precedent?.uncaughtException(fil, ex)
        }
    }

    fun dernier(c: Context): String? = fichier(c).takeIf { it.exists() }?.readText()

    fun effacer(c: Context) = fichier(c).delete()
}
