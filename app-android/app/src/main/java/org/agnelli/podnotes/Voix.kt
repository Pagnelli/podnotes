package org.agnelli.podnotes

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.sqrt

/** Enregistre la note vocale en WAV 16 kHz mono : réécoutable, et directement transcriptible. */
class Enregistreur(
    private val fichier: File,
    private val source: Int = MediaRecorder.AudioSource.VOICE_RECOGNITION,
    private val peripherique: AudioDeviceInfo? = null,
) {
    @Volatile private var actif = false
    @Volatile var niveau = 0f
        private set
    @Volatile var echantillons = 0L
        private set
    /** Détection de parole pour la dictée aux écouteurs : échantillon de la dernière trame parlée, -1 si rien entendu. */
    @Volatile var derniereVoix = -1L
        private set
    /** Crête la plus forte depuis le début : 0 = micro coupé par le système. */
    @Volatile var creteMax = 0
        private set
    private var plancher = 1f
    private var fil: Thread? = null

    val dureeMs: Int get() = (echantillons * 1000 / NotesVocales.CADENCE).toInt()

    /** false : micro indisponible ou permission refusée. */
    fun demarrer(): Boolean {
        val min = AudioRecord.getMinBufferSize(NotesVocales.CADENCE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val ar = try {
            // VOICE_RECOGNITION : réglages du micro pensés pour la reconnaissance vocale
            AudioRecord(
                source, NotesVocales.CADENCE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, NotesVocales.CADENCE)
            ).also { if (peripherique != null) it.setPreferredDevice(peripherique) }
        } catch (e: Exception) {
            return false
        }
        if (ar.state != AudioRecord.STATE_INITIALIZED) {
            ar.release()
            return false
        }
        fichier.parentFile?.mkdirs()
        actif = true
        fil = Thread {
            try {
                RandomAccessFile(fichier, "rw").use { raf ->
                    raf.setLength(0)
                    raf.write(ByteArray(44))
                    val buf = ShortArray(1600)
                    val octets = ByteArray(3200)
                    ar.startRecording()
                    while (actif) {
                        val n = ar.read(buf, 0, buf.size)
                        if (n <= 0) continue
                        var crete = 0
                        var energie = 0.0
                        for (i in 0 until n) {
                            val v = buf[i].toInt()
                            octets[2 * i] = (v and 0xff).toByte()
                            octets[2 * i + 1] = ((v shr 8) and 0xff).toByte()
                            crete = maxOf(crete, abs(v))
                            energie += v.toDouble() * v
                        }
                        raf.write(octets, 0, 2 * n)
                        echantillons += n
                        niveau = crete / 32768f
                        creteMax = maxOf(creteMax, crete)
                        // parole : nettement au-dessus du bruit de fond le plus bas entendu
                        val rms = (sqrt(energie / n) / 32768.0).toFloat()
                        if (echantillons > NotesVocales.CADENCE / 5) plancher = minOf(plancher, maxOf(rms, 0.0005f))
                        if (rms > maxOf(0.012f, plancher * 4f)) derniereVoix = echantillons
                    }
                    ar.stop()
                    NotesVocales.ecrireEntete(raf, echantillons)
                }
            } catch (e: Exception) {
                actif = false
            } finally {
                ar.release()
            }
        }.apply { start() }
        return true
    }

    fun arreter() {
        actif = false
        fil?.join(3000)
    }
}

object NotesVocales {
    const val CADENCE = 16_000

    fun dossier(c: Context) = File(c.filesDir, "voix").apply { mkdirs() }
    fun fichier(c: Context, nom: String) = File(dossier(c), nom)

    fun ecrireEntete(raf: RandomAccessFile, echantillons: Long) {
        val donnees = (echantillons * 2).toInt()
        val b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + donnees).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(CADENCE).putInt(CADENCE * 2).putShort(2).putShort(16)
        b.put("data".toByteArray()).putInt(donnees)
        raf.seek(0)
        raf.write(b.array())
    }

    /** Lit un WAV écrit par l'Enregistreur. */
    fun lire(f: File): FloatArray {
        val o = f.readBytes()
        if (o.size <= 44) return FloatArray(0)
        val sb = ByteBuffer.wrap(o, 44, o.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(sb.remaining()) { sb.get() / 32768f }
    }

    /**
     * Whisper ne voit que 30 secondes à la fois : au-delà de 15 s, on coupe dans le
     * passage le plus silencieux entre 8 et 15 secondes, pour ne pas trancher un mot.
     */
    fun morceaux(pcm: FloatArray): List<FloatArray> =
        bornes(pcm, 0, pcm.size).map { (a, b) -> pourWhisper(pcm, a, b) }

    /**
     * Le morceau suivi d'une seconde de silence. Sans elle, Whisper perd souvent les derniers
     * mots d'un morceau coupé en pleine phrase : essai du 13 septembre sur Face à Lechypre,
     * 5 fins tronquées sur 5 récupérées, et moins de boucles « Non mais… ».
     */
    fun pourWhisper(pcm: FloatArray, a: Int, b: Int): FloatArray = pcm.copyOfRange(a, b).copyOf(b - a + CADENCE)

    /** Même découpe, en indices d'échantillons dans [debut, fin[ : sert aussi à la transcription d'un épisode. */
    fun bornes(pcm: FloatArray, debutTotal: Int, finTotal: Int): List<Pair<Int, Int>> {
        // 15 s plutôt que 25 : avec le silence ajouté, c'est la découpe qui a restitué le plus de mots
        val max = 15 * CADENCE
        val out = mutableListOf<Pair<Int, Int>>()
        var debut = debutTotal
        val fenetre = CADENCE * 3 / 10
        while (finTotal - debut > max) {
            val a = debut + 8 * CADENCE
            val b = debut + max
            var coupe = b
            var mini = Double.MAX_VALUE
            var i = a
            while (i + fenetre <= b) {
                var e = 0.0
                for (j in i until i + fenetre) e += (pcm[j] * pcm[j]).toDouble()
                if (e < mini) {
                    mini = e
                    coupe = i + fenetre / 2
                }
                i += CADENCE / 10
            }
            out.add(Pair(debut, coupe))
            debut = coupe
        }
        if (finTotal > debut) out.add(Pair(debut, finTotal))
        return out
    }
}

/**
 * Transcription des notes vocales par Whisper, français imposé : les essais du
 * 13 septembre ont montré que Parakeet, qui devine la langue, bascule en anglais.
 * Un seul calcul à la fois ; le modèle (jusqu'à 1 Go) est libéré après deux minutes d'inactivité.
 */
object Transcripteur {
    private val file = Executors.newSingleThreadExecutor()
    private val principal = Handler(Looper.getMainLooper())
    private var rec: OfflineRecognizer? = null
    private var charge: String? = null
    @Volatile private var enAttente = 0
    private var jeton = 0

    val occupe: Boolean get() = enAttente > 0

    fun transcrire(c: Context, wav: File, fin: (String?, String?) -> Unit) {
        val ctx = c.applicationContext
        enAttente++
        file.execute {
            var texte: String? = null
            var erreur: String? = null
            try {
                val m = Modeles.asrParId(Reglages.asr(ctx))
                if (!Modeles.asrInstalle(ctx, m)) throw IllegalStateException("modèle ${m.nom} non installé")
                val r = reconnaisseur(ctx, m)
                val pcm = NotesVocales.lire(wav)
                texte = NotesVocales.morceaux(pcm).joinToString(" ") { bloc ->
                    val s = r.createStream()
                    try {
                        s.acceptWaveform(bloc, NotesVocales.CADENCE)
                        r.decode(s)
                        r.getResult(s).text.trim()
                    } finally {
                        s.release()
                    }
                }.replace(Regex("\\s+"), " ").trim()
            } catch (e: Throwable) {
                erreur = e.message ?: e.javaClass.simpleName
            }
            enAttente--
            val t = texte
            val er = erreur
            principal.post {
                fin(t, er)
                planifierLiberation()
            }
        }
    }

    private fun reconnaisseur(c: Context, m: ModeleAsr): OfflineRecognizer {
        val deja = rec
        if (deja != null && charge == m.id) return deja
        deja?.release()
        rec = null
        return creer(c, m, Reglages.coeurs(c)).also {
            rec = it
            charge = m.id
        }
    }

    /** Whisper en français imposé ; l'appelant libère avec release(). */
    fun creer(c: Context, m: ModeleAsr, coeurs: Int): OfflineRecognizer {
        val d = Modeles.dossierAsr(c, m)
        val cfg = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = NotesVocales.CADENCE, featureDim = 80),
            modelConfig = OfflineModelConfig(
                whisper = OfflineWhisperModelConfig(
                    encoder = File(d, m.encodeur).absolutePath,
                    decoder = File(d, m.decodeur).absolutePath,
                    language = "fr",
                    task = "transcribe",
                ),
                tokens = File(d, m.jetons).absolutePath,
                numThreads = coeurs,
                modelType = "whisper",
            ),
        )
        return OfflineRecognizer(null, cfg)
    }

    private fun planifierLiberation() {
        val moi = ++jeton
        principal.postDelayed({
            if (moi == jeton && enAttente == 0) {
                file.execute {
                    if (enAttente == 0) {
                        rec?.release()
                        rec = null
                        charge = null
                    }
                }
            }
        }, 120_000)
    }
}
