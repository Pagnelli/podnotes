package org.agnelli.podnotes

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.IOException
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * MP3 -> PCM mono 16 kHz en virgule flottante, le format qu'attend sherpa-onnx.
 * Décodage matériel par MediaCodec, rééchantillonnage en flux : le fichier source
 * n'est jamais tenu en mémoire à 44,1 kHz (il pèserait près de 300 Mo).
 */
object Audio {
    const val CADENCE = 16_000

    fun decoder16k(f: File, progres: (Float) -> Unit): FloatArray {
        val ex = MediaExtractor()
        ex.setDataSource(f.absolutePath)
        var piste = -1
        var format: MediaFormat? = null
        for (i in 0 until ex.trackCount) {
            val m = ex.getTrackFormat(i)
            if (m.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                piste = i
                format = m
                break
            }
        }
        if (piste < 0 || format == null) {
            ex.release()
            throw IOException("aucune piste audio")
        }
        ex.selectTrack(piste)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val dureeUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
        var cadence = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var canaux = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

        val sortie = Tampon((dureeUs / 1_000_000L * CADENCE + CADENCE).toInt().coerceAtLeast(CADENCE))
        var reech = Reechantillonneur(cadence, CADENCE)
        var mono = FloatArray(1 shl 16)

        val codec = MediaCodec.createDecoderByType(mime)
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var finEntree = false
            var finSortie = false
            var dernierSignal = 0L
            while (!finSortie) {
                if (!finEntree) {
                    val idx = codec.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val buf = codec.getInputBuffer(idx)!!
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(idx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            finEntree = true
                        } else {
                            codec.queueInputBuffer(idx, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val nf = codec.outputFormat
                    val nouvelle = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    canaux = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    if (nouvelle != cadence) {
                        cadence = nouvelle
                        reech = Reechantillonneur(cadence, CADENCE)
                    }
                } else if (o >= 0) {
                    if (info.size > 0) {
                        val buf = codec.getOutputBuffer(o)!!
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val sb = buf.order(ByteOrder.nativeOrder()).asShortBuffer()
                        val trames = sb.remaining() / canaux
                        if (mono.size < trames) mono = FloatArray(trames)
                        val echelle = 1f / (32768f * canaux)
                        for (t in 0 until trames) {
                            var s = 0
                            for (k in 0 until canaux) s += sb.get()
                            mono[t] = s * echelle
                        }
                        reech.ajouter(mono, trames, sortie)
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) finSortie = true
                    val maintenant = System.currentTimeMillis()
                    if (dureeUs > 0 && maintenant - dernierSignal > 250) {
                        dernierSignal = maintenant
                        progres((info.presentationTimeUs.toFloat() / dureeUs).coerceIn(0f, 1f))
                    }
                }
            }
            reech.terminer(sortie)
        } finally {
            try {
                codec.stop()
            } catch (e: Exception) {
            }
            codec.release()
            ex.release()
        }
        progres(1f)
        return sortie.tableau()
    }
}

class Tampon(capacite: Int) {
    private var a = FloatArray(capacite)
    var n = 0
        private set

    fun ajouter(v: Float) {
        if (n == a.size) a = a.copyOf(a.size + a.size / 2 + 1024)
        a[n++] = v
    }

    fun tableau(): FloatArray = if (n == a.size) a else a.copyOf(n)
}

/**
 * Sinus cardinal fenêtré (Hann, 16 coefficients, 512 phases).
 * Le filtre coupe sous la nouvelle fréquence de Nyquist : sans lui, la voix
 * au-dessus de 8 kHz se replierait en bruit dans la bande utile.
 */
class Reechantillonneur(source: Int, cible: Int) {
    private val pas = source.toDouble() / cible
    private val demi = 8
    private val phases = 512
    private val table: Array<FloatArray>
    private var buf = FloatArray(1 shl 17)
    private var n = 0
    private var origine = 0L      // indice absolu de buf[0]
    private var k = 0L            // prochain échantillon de sortie

    init {
        val coupure = minOf(1.0, cible.toDouble() / source) * 0.92
        table = Array(phases) { ph ->
            val frac = ph.toDouble() / phases
            val t = DoubleArray(2 * demi)
            var somme = 0.0
            for (i in 0 until 2 * demi) {
                val d = (i - demi + 1) - frac
                val x = PI * coupure * d
                val sinc = if (abs(x) < 1e-9) 1.0 else sin(x) / x
                val fenetre = if (abs(d) < demi) 0.5 + 0.5 * cos(PI * d / demi) else 0.0
                t[i] = coupure * sinc * fenetre
                somme += t[i]
            }
            FloatArray(2 * demi) { i -> (t[i] / somme).toFloat() }
        }
    }

    fun ajouter(x: FloatArray, len: Int, sortie: Tampon) {
        if (n + len > buf.size) compacter(len)
        System.arraycopy(x, 0, buf, n, len)
        n += len
        produire(sortie)
    }

    fun terminer(sortie: Tampon) {
        // complète la fin par du silence pour vider le filtre
        val zeros = FloatArray(2 * demi)
        ajouter(zeros, zeros.size, sortie)
    }

    private fun produire(sortie: Tampon) {
        while (true) {
            val p = k * pas
            val base = floor(p).toLong()
            val dernier = base + demi
            if (dernier >= origine + n) return
            val t = table[((p - base) * phases).toInt().coerceIn(0, phases - 1)]
            val o = (base - demi + 1 - origine).toInt()
            var s = 0f
            if (o >= 0) {
                for (i in 0 until 2 * demi) s += buf[o + i] * t[i]
            } else {
                for (i in 0 until 2 * demi) {
                    val j = o + i
                    if (j >= 0) s += buf[j] * t[i]
                }
            }
            sortie.ajouter(s)
            k++
        }
    }

    private fun compacter(besoin: Int) {
        val garde = (floor(k * pas).toLong() - demi - origine).toInt().coerceIn(0, n)
        if (garde > 0) {
            System.arraycopy(buf, garde, buf, 0, n - garde)
            n -= garde
            origine += garde
        }
        if (n + besoin > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, n + besoin))
    }
}
