package org.agnelli.podnotes

import android.content.Context
import java.io.File
import java.util.Locale

enum class TypeModele { SEGMENTATION, EMPREINTES }

/**
 * precision : accord avec la diarisation pyannote du serveur sur le MÊME fichier (partie 1 des Experts
 * du 11/09, 27 min ; 15 min pour TitaNet large et CAM++). Écart de mesure : environ 2 points.
 * Segmenteurs mesurés avec TitaNet small, modèles d'empreintes avec pyannote 3.0. null = pas encore mesuré.
 */
data class Modele(
    val id: String,
    val type: TypeModele,
    val nom: String,
    val detail: String,
    val url: String,
    val octets: Long,
    val precision: Float?,
    val deconseille: Boolean = false,
)

/** Modèle de transcription en plusieurs fichiers (encodeur, décodeur, jetons). */
data class ModeleAsr(
    val id: String,
    val nom: String,
    val detail: String,
    val base: String,
    val encodeur: String,
    val decodeur: String,
    val jetons: String,
    val tailles: Map<String, Long>,
) {
    val fichiers get() = listOf(encodeur, decodeur, jetons)
    val octets: Long get() = tailles.values.sum()
}

data class Profil(
    val id: String,
    val nom: String,
    val resume: String,
    val seg: String,
    val emb: String,
    val recommande: Boolean = false,
)

object Modeles {
    private const val HF = "https://huggingface.co/csukuangfj"
    private const val GH = "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models"

    val TOUS = listOf(
        Modele(
            "seg-pyannote-int8", TypeModele.SEGMENTATION, "pyannote 3.0 allégé", "Le plus léger, précision équivalente",
            "$HF/sherpa-onnx-pyannote-segmentation-3-0/resolve/main/model.int8.onnx", 1_540_506, 93.6f
        ),
        Modele(
            "seg-pyannote", TypeModele.SEGMENTATION, "pyannote 3.0", "Rapide, la référence",
            "$HF/sherpa-onnx-pyannote-segmentation-3-0/resolve/main/model.onnx", 5_992_913, 92.8f
        ),
        Modele(
            "seg-reverb1", TypeModele.SEGMENTATION, "Reverb v1", "Aussi rapide que pyannote, précision équivalente",
            "$HF/sherpa-onnx-reverb-diarization-v1/resolve/main/model.onnx", 9_512_223, 93.5f
        ),
        Modele(
            "seg-reverb2-int8", TypeModele.SEGMENTATION, "Reverb v2 allégé", "Version compacte, précision en cours de mesure",
            "$HF/sherpa-onnx-reverb-diarization-v2/resolve/main/model.int8.onnx", 99_133_046, null
        ),
        Modele(
            "seg-reverb2", TypeModele.SEGMENTATION, "Reverb v2", "1 à 2 points de mieux, cinq fois plus lent",
            "$HF/sherpa-onnx-reverb-diarization-v2/resolve/main/model.onnx", 392_921_403, 94.7f
        ),
        Modele(
            "emb-titanet-s", TypeModele.EMPREINTES, "TitaNet small", "Le meilleur rapport précision / vitesse",
            "$GH/nemo_en_titanet_small.onnx", 40_257_283, 92.8f
        ),
        Modele(
            "emb-titanet-l", TypeModele.EMPREINTES, "TitaNet large", "Déconseillé : coupe une même voix en plusieurs, deux fois plus lent",
            "$GH/nemo_en_titanet_large.onnx", 101_405_493, 68.8f, deconseille = true
        ),
        Modele(
            "emb-campplus", TypeModele.EMPREINTES, "CAM++ 3D-Speaker", "Déconseillé : nettement moins précis",
            "$GH/3dspeaker_speech_campplus_sv_en_voxceleb_16k.onnx", 29_596_978, 75.8f, deconseille = true
        ),
        Modele(
            "emb-wespeaker", TypeModele.EMPREINTES, "CAM++ WeSpeaker", "Déconseillé : confond les voix",
            "$GH/wespeaker_en_voxceleb_CAM%2B%2B.onnx", 29_292_684, 45.9f, deconseille = true
        ),
    )

    val PROFILS = listOf(
        Profil("rapide", "Léger", "Le plus petit téléchargement, précision équivalente", "seg-pyannote-int8", "emb-titanet-s"),
        Profil("equilibre", "Équilibré", "Autour de 93 %, rapide", "seg-pyannote", "emb-titanet-s", recommande = true),
        Profil("precis", "Précis", "1 à 2 points de mieux, cinq fois plus lent", "seg-reverb2", "emb-titanet-s"),
    )

    /** Mesurés le 13 septembre 2026 sur des extraits des Experts, français imposé. */
    val ASR = listOf(
        ModeleAsr(
            "asr-whisper-turbo", "Whisper turbo", "Le plus fidèle en français",
            "$HF/sherpa-onnx-whisper-turbo/resolve/main",
            "turbo-encoder.int8.onnx", "turbo-decoder.int8.onnx", "turbo-tokens.txt",
            mapOf("turbo-encoder.int8.onnx" to 674_716_297L, "turbo-decoder.int8.onnx" to 361_080_764L, "turbo-tokens.txt" to 816_730L)
        ),
        ModeleAsr(
            "asr-whisper-small", "Whisper small", "Trois fois plus léger, quelques fautes",
            "$HF/sherpa-onnx-whisper-small/resolve/main",
            "small-encoder.int8.onnx", "small-decoder.int8.onnx", "small-tokens.txt",
            mapOf("small-encoder.int8.onnx" to 112_442_483L, "small-decoder.int8.onnx" to 262_226_114L, "small-tokens.txt" to 816_730L)
        ),
    )

    fun asrParId(id: String): ModeleAsr = ASR.firstOrNull { it.id == id } ?: ASR[0]

    fun dossierAsr(c: Context, m: ModeleAsr): File = File(dossier(c), m.id).apply { mkdirs() }

    fun asrInstalle(c: Context, m: ModeleAsr) = m.fichiers.all { File(dossierAsr(c, m), it).length() > 0 }

    private fun cleAsr(m: ModeleAsr, f: String) = "asr:${m.id}:$f"

    fun asrEnTelechargement(m: ModeleAsr) = m.fichiers.any { Downloads.enCours(cleAsr(m, it)) }

    /** Progression pondérée par la taille de chaque fichier. */
    fun asrProgression(c: Context, m: ModeleAsr): Float {
        var recu = 0.0
        for (f in m.fichiers) {
            val t = m.tailles[f] ?: 0L
            recu += if (File(dossierAsr(c, m), f).length() > 0) t.toDouble()
            else (Downloads.etat(cleAsr(m, f))?.progression ?: 0f) * t.toDouble()
        }
        return if (m.octets > 0) (recu / m.octets).toFloat() else 0f
    }

    fun asrErreur(m: ModeleAsr): String? = m.fichiers.firstNotNullOfOrNull { Downloads.etat(cleAsr(m, it))?.erreur }

    /** Télécharge les fichiers manquants l'un après l'autre ; fin(true) quand tout est là. */
    fun telechargerAsr(c: Context, m: ModeleAsr, fin: (Boolean) -> Unit) {
        val manquant = m.fichiers.firstOrNull { File(dossierAsr(c, m), it).length() == 0L }
        if (manquant == null) {
            fin(true)
            return
        }
        if (Downloads.enCours(cleAsr(m, manquant))) return
        Downloads.lancer("${m.base}/$manquant", File(dossierAsr(c, m), manquant), cleAsr(m, manquant)) { ok ->
            if (ok) telechargerAsr(c, m, fin) else fin(false)
        }
    }

    fun supprimerAsr(c: Context, m: ModeleAsr) {
        dossierAsr(c, m).deleteRecursively()
    }

    fun parId(id: String): Modele = TOUS.firstOrNull { it.id == id } ?: TOUS[1]

    fun dossier(c: Context): File = (c.getExternalFilesDir("models") ?: File(c.filesDir, "models")).apply { mkdirs() }

    fun fichier(c: Context, m: Modele) = File(dossier(c), m.id + ".onnx")

    /** Le téléchargement écrit dans un .part renommé à la fin : présent = complet. */
    fun installe(c: Context, m: Modele) = fichier(c, m).length() > 0

    private fun cle(m: Modele) = "modele:" + m.id

    fun telecharger(c: Context, m: Modele, fin: (Boolean) -> Unit) {
        if (installe(c, m)) {
            fin(true)
            return
        }
        Downloads.lancer(m.url, fichier(c, m), cle(m), fin = fin)
    }

    fun enTelechargement(m: Modele) = Downloads.enCours(cle(m))
    fun progression(m: Modele): Float = Downloads.etat(cle(m))?.progression ?: 0f
    fun erreur(m: Modele): String? = Downloads.etat(cle(m))?.erreur

    fun supprimer(c: Context, m: Modele) = fichier(c, m).delete()

    fun octetsInstalles(c: Context): Long =
        TOUS.filter { installe(c, it) }.sumOf { fichier(c, it).length() } +
            ASR.sumOf { m -> m.fichiers.sumOf { File(dossierAsr(c, m), it).length() } }

    fun taille(o: Long): String = when {
        o >= 1_000_000_000 -> "%.1f Go".format(Locale.FRANCE, o / 1e9)
        o >= 10_000_000 -> "${o / 1_000_000} Mo"
        o >= 1_000_000 -> "%.1f Mo".format(Locale.FRANCE, o / 1e6)
        else -> "${o / 1000} Ko"
    }

    fun pourcent(v: Float): String = "%.1f %%".format(Locale.FRANCE, v)
}

/** Choix de l'utilisateur, persistés. */
object Reglages {
    private const val F = "reglages"
    const val PERSO = "perso"

    private fun p(c: Context) = c.getSharedPreferences(F, Context.MODE_PRIVATE)

    fun profil(c: Context): String = p(c).getString("profil", "equilibre")!!
    fun choisirProfil(c: Context, id: String) = p(c).edit().putString("profil", id).apply()

    fun segPerso(c: Context): String = p(c).getString("seg", "seg-pyannote")!!
    fun embPerso(c: Context): String = p(c).getString("emb", "emb-titanet-s")!!
    fun choisirSeg(c: Context, id: String) = p(c).edit().putString("seg", id).apply()
    fun choisirEmb(c: Context, id: String) = p(c).edit().putString("emb", id).apply()

    fun seuil(c: Context): Float = p(c).getFloat("seuil", 0.80f)
    fun changerSeuil(c: Context, v: Float) = p(c).edit().putFloat("seuil", v).apply()

    /** Transcrire le texte de l'émission juste après la diarisation. */
    fun transcrire(c: Context): Boolean = p(c).getBoolean("transcrire", true)
    fun changerTranscrire(c: Context, v: Boolean) = p(c).edit().putBoolean("transcrire", v).apply()

    /** Qui fait les remarques : « Remarque de Camille ». Vide = « donneur d'ordre ». */
    fun donneurOrdre(c: Context): String = p(c).getString("donneur", "")!!.trim()
    fun changerDonneurOrdre(c: Context, v: String) = p(c).edit().putString("donneur", v.trim()).apply()

    fun asr(c: Context): String = p(c).getString("asr", "asr-whisper-turbo")!!
    fun choisirAsr(c: Context, id: String) = p(c).edit().putString("asr", id).apply()

    /** Geste des écouteurs qui lance une remarque mains libres : "suivante", "precedente" ou "aucun". */
    // édition publique : désactivé tant que l'auditeur ne l'a pas choisi (la touche garde son rôle habituel)
    fun gesteEcouteurs(c: Context): String = p(c).getString("geste", if (Edition.publique) "aucun" else "suivante")!!
    fun choisirGeste(c: Context, v: String) = p(c).edit().putString("geste", v).apply()

    /** Recul appliqué aux remarques dictées aux écouteurs, en ms. */
    fun reculEcouteurs(c: Context): Int = p(c).getInt("reculEcouteurs", 15_000)
    fun changerReculEcouteurs(c: Context, v: Int) = p(c).edit().putInt("reculEcouteurs", v).apply()

    /** Silence qui clôt la dictée aux écouteurs, en ms. */
    fun silenceEcouteurs(c: Context): Int = p(c).getInt("silence", 2_000)
    fun changerSilenceEcouteurs(c: Context, v: Int) = p(c).edit().putInt("silence", v).apply()

    /** Épisode diarisé : la lecture démarre après la pub (ou le jingle) d'ouverture. */
    fun sauterDebut(c: Context): Boolean = p(c).getBoolean("sauterDebut", true)
    fun changerSauterDebut(c: Context, v: Boolean) = p(c).edit().putBoolean("sauterDebut", v).apply()

    /** Épisode diarisé : la lecture s'arrête au début de la pub (ou du jingle) de fin, épisode terminé. */
    fun arreterFin(c: Context): Boolean = p(c).getBoolean("arreterFin", true)
    fun changerArreterFin(c: Context, v: Boolean) = p(c).edit().putBoolean("arreterFin", v).apply()

    fun coeurs(c: Context): Int = p(c).getInt("coeurs", 6)
    fun changerCoeurs(c: Context, v: Int) = p(c).edit().putInt("coeurs", v).apply()

    fun modeles(c: Context): Pair<Modele, Modele> {
        val pr = Modeles.PROFILS.firstOrNull { it.id == profil(c) }
        return if (pr != null) {
            Pair(Modeles.parId(pr.seg), Modeles.parId(pr.emb))
        } else {
            Pair(Modeles.parId(segPerso(c)), Modeles.parId(embPerso(c)))
        }
    }

    fun nomProfil(c: Context): String = Modeles.PROFILS.firstOrNull { it.id == profil(c) }?.nom ?: "Personnalisé"
}
