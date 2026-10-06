package org.agnelli.podnotes

import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Téléchargement à la volée du MP3, au moment où l'on demande à écouter. */
object Downloads {
    class Etat {
        @Volatile var recu = 0L
        @Volatile var total = 0L
        @Volatile var erreur: String? = null
        @Volatile var fini = false
        val progression: Float get() = if (total > 0) recu.toFloat() / total else 0f
    }

    private val etats = ConcurrentHashMap<String, Etat>()
    private val principal = Handler(Looper.getMainLooper())

    fun etat(guid: String): Etat? = etats[guid]

    fun enCours(guid: String): Boolean = etats[guid]?.let { !it.fini && it.erreur == null } == true

    fun lancer(url: String, dest: File, guid: String, entetes: Map<String, String> = emptyMap(), fin: (Boolean) -> Unit) {
        if (enCours(guid)) return
        val e = Etat()
        etats[guid] = e
        Thread {
            // écrit dans un .part, renommé seulement quand tout est arrivé :
            // un fichier .mp3 présent est toujours un fichier complet
            val part = File(dest.path + ".part")
            try {
                // un .part laissé par une coupure (réseau, appli fermée) : on reprend où on en était
                val deja = part.length()
                val cx = Feed.ouvrir(url, deja, entetes)
                try {
                    val reprise = deja > 0 && cx.responseCode == 206
                    e.recu = if (reprise) deja else 0L
                    e.total = if (cx.contentLengthLong > 0) cx.contentLengthLong + e.recu else 0L
                    cx.inputStream.use { ins ->
                        java.io.FileOutputStream(part, reprise).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = ins.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                e.recu += n
                            }
                        }
                    }
                } finally {
                    cx.disconnect()
                }
                if (e.total > 0 && part.length() < e.total) throw IOException("fichier incomplet")
                if (!part.renameTo(dest)) throw IOException("renommage impossible")
                e.fini = true
                principal.post { fin(true) }
            } catch (ex: Exception) {
                // le .part est gardé pour les gros fichiers (modèles) : la prochaine tentative reprendra
                if (part.length() < 50_000_000L) part.delete()
                e.erreur = ex.message ?: ex.javaClass.simpleName
                principal.post { fin(false) }
            }
        }.start()
    }
}
