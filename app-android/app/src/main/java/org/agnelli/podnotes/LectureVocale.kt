package org.agnelli.podnotes

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Lecture à voix haute du résumé, avec la voix française du téléphone, comme un petit lecteur :
 * progression, sauts de 15 et 30 s, reprise là où on s'était arrêté.
 *
 * La synthèse vocale ne donne pas de minutage : le texte est découpé en phrases, dont la durée
 * est estimée à 14 caractères par seconde. Un saut tombe donc au début de la phrase la plus proche.
 */
object LectureVocale {
    private const val CARACTERES_PAR_SECONDE = 14f

    private var tts: TextToSpeech? = null
    private var pret = false
    private var enAttente: (() -> Unit)? = null

    @Volatile var enLecture = false
        private set
    /** Épisode dont le résumé est chargé. */
    var guid: String? = null
        private set
    private var phrases: List<String> = emptyList()
    @Volatile private var index = 0
    private var app: Context? = null

    private val ecouteurs = LinkedHashSet<() -> Unit>()
    private val principal = Handler(Looper.getMainLooper())

    fun ecouter(f: () -> Unit) { ecouteurs.add(f) }
    fun oublier(f: () -> Unit) { ecouteurs.remove(f) }
    private fun signaler() = principal.post { ecouteurs.toList().forEach { it() } }

    /** Le Markdown se lit mal : titres, puces et horodatages sont adaptés à l'oreille. */
    private fun pourOreille(md: String) = md
        .replace(Regex("(?m)^#+\\s*(.*)$"), "$1.")
        .replace(Regex("(?m)^\\s*[-*]\\s+"), "")
        .replace("**", "")
        .replace(Regex("\\[(\\d{1,2}):(\\d{2})]"), "à $1 minutes $2")
        .replace(Regex("\\(?https?://\\S+\\)?"), "")

    private fun decouper(texte: String): List<String> =
        pourOreille(texte).split(Regex("(?<=[.!?…])\\s+|\\n+")).map { it.trim() }.filter { it.length > 1 }

    private fun duree(p: String) = p.length / CARACTERES_PAR_SECONDE

    // ---------------------------------------------------------------- position

    fun dureeTotaleS(): Float = phrases.sumOf { duree(it).toDouble() }.toFloat()

    fun positionS(): Float = phrases.take(index).sumOf { duree(it).toDouble() }.toFloat()

    /** Position du résumé de cet épisode : celle en cours s'il est chargé, sinon la dernière mémorisée. */
    fun fraction(c: Context, g: String, texte: String): Float {
        if (guid != g) {
            val l = decouper(texte)
            val i = memoire(c, g).coerceIn(0, l.size)
            val total = l.sumOf { duree(it).toDouble() }
            return if (total > 0) (l.take(i).sumOf { duree(it).toDouble() } / total).toFloat() else 0f
        }
        val t = dureeTotaleS()
        return if (t > 0) positionS() / t else 0f
    }

    private fun prefs(c: Context) = c.getSharedPreferences("lecture-resume", Context.MODE_PRIVATE)
    private fun memoire(c: Context, g: String) = prefs(c).getInt(g, 0)
    private fun memoriser() {
        val c = app ?: return
        val g = guid ?: return
        prefs(c).edit().putInt(g, if (index >= phrases.size) 0 else index).apply()
    }

    // ---------------------------------------------------------------- commandes

    /** Lecture ou reprise : repart de la phrase mémorisée pour cet épisode. */
    fun lire(c: Context, g: String, texte: String) {
        charger(c, g, texte)
        if (index >= phrases.size) index = 0
        demarrer(c)
    }

    fun pause() {
        tts?.stop()
        enLecture = false
        memoriser()
        signaler()
    }

    fun arreter() = pause()

    /** Déplacement du curseur : 0 = début, 1 = fin. */
    fun allerA(c: Context, g: String, texte: String, f: Float) {
        charger(c, g, texte)
        val cible = f.coerceIn(0f, 1f) * dureeTotaleS()
        var acc = 0f
        var i = 0
        while (i < phrases.size && acc + duree(phrases[i]) <= cible) {
            acc += duree(phrases[i])
            i++
        }
        index = i.coerceAtMost(phrases.size - 1).coerceAtLeast(0)
        memoriser()
        if (enLecture) demarrer(c) else signaler()
    }

    /** −30, −15, +15, +30 secondes. */
    fun sauter(c: Context, g: String, texte: String, secondes: Int) {
        charger(c, g, texte)
        val t = dureeTotaleS()
        if (t <= 0f) return
        allerA(c, g, texte, (positionS() + secondes) / t)
    }

    private fun charger(c: Context, g: String, texte: String) {
        app = c.applicationContext
        val l = decouper(texte)
        if (guid != g || l != phrases) {
            if (enLecture) pause()
            guid = g
            phrases = l
            index = memoire(c, g).coerceIn(0, l.size)
        }
    }

    private fun demarrer(c: Context) {
        if (Player.enLecture) Player.pause()
        val t = tts
        if (t == null || !pret) {
            enAttente = { parler() }
            if (t == null) {
                tts = TextToSpeech(c.applicationContext) { statut ->
                    pret = statut == TextToSpeech.SUCCESS
                    tts?.language = Locale.FRANCE
                    if (pret) enAttente?.invoke()
                    enAttente = null
                }.apply {
                    setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(u: String?) {
                            u?.removePrefix("p")?.toIntOrNull()?.let { index = it }
                            enLecture = true
                            signaler()
                        }

                        override fun onDone(u: String?) {
                            val i = u?.removePrefix("p")?.toIntOrNull() ?: return
                            if (i >= phrases.size - 1) {
                                index = phrases.size
                                enLecture = false
                                memoriser()
                            } else {
                                index = i + 1
                            }
                            signaler()
                        }

                        @Deprecated("remplacée par onError(String, Int)")
                        override fun onError(u: String?) {
                            enLecture = false
                            signaler()
                        }
                    })
                }
            }
            return
        }
        parler()
    }

    /** Toutes les phrases restantes en file : l'identifiant « pN » dit où l'on en est. */
    private fun parler() {
        val t = tts ?: return
        t.stop()
        for (i in index until phrases.size) {
            t.speak(phrases[i], if (i == index) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "p$i")
        }
        enLecture = index < phrases.size
        signaler()
    }
}
