package org.agnelli.podnotes

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.os.StatFs
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.MessageCreateParams
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.time.Duration
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Un modèle de langage à installer sur le téléphone. */
data class ModeleIA(
    val id: String,
    val nom: String,
    val detail: String,
    val url: String,
    val octets: Long,
    /** Qwen3 réfléchit à voix haute par défaut : on le lui interdit dans chaque demande. */
    val qwen: Boolean = false,
    val recommande: Boolean = false,
)

enum class Fournisseur(val id: String, val nom: String, val modeleParDefaut: String) {
    LOCAL("local", "Sur le téléphone", ""),
    CLAUDE("claude", "Claude (Anthropic)", "claude-opus-5"),
    GEMINI("gemini", "Gemini (Google)", "gemini-flash-latest"),
    MISTRAL("mistral", "Mistral", "mistral-large-latest"),
    CHATGPT("chatgpt", "ChatGPT (OpenAI)", "gpt-5-mini");

    companion object {
        fun parId(id: String?) = entries.firstOrNull { it.id == id } ?: LOCAL
    }
}

/**
 * Modèles Apache 2.0 publiés sans restriction par la communauté LiteRT de Google :
 * téléchargés comme Whisper, rangés hors de l'APK. Tailles relevées le 17 septembre 2026.
 */
object ModelesIA {
    private const val HF = "https://huggingface.co/litert-community"

    val TOUS = listOf(
        ModeleIA(
            "gemma4-e2b", "Gemma 4 E2B", "Le plus rapide ; résumés et réponses courtes",
            "$HF/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm", 2_588_147_712,
        ),
        ModeleIA(
            "gemma4-e4b", "Gemma 4 E4B", "Meilleur français, articles plus soignés",
            "$HF/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm", 3_659_530_240, recommande = true,
        ),
        ModeleIA(
            "qwen3-4b", "Qwen3 4B", "Alibaba ; très bon en langues, à comparer",
            "$HF/Qwen3-4B/resolve/main/qwen3_4b_mixed_int4.litertlm", 2_659_057_664, qwen = true,
        ),
    )

    fun parId(id: String?) = TOUS.firstOrNull { it.id == id } ?: TOUS[1]

    fun dossier(c: Context): File = File(Modeles.dossier(c), "ia").apply { mkdirs() }
    fun fichier(c: Context, m: ModeleIA) = File(dossier(c), m.id + ".litertlm")

    /** Fichier en cours d'arrivée : renommé seulement quand le gestionnaire d'Android le déclare complet. */
    private fun partiel(c: Context, m: ModeleIA) = File(dossier(c), m.id + ".litertlm.telechargement")

    fun installe(c: Context, m: ModeleIA): Boolean {
        verifier(c, m)
        return fichier(c, m).length() > 0
    }

    // ---- téléchargement par le gestionnaire d'Android ----------------------------------------
    // Plusieurs Go : confié au système, qui reprend après une coupure, réessaie seul,
    // continue écran éteint ou appli fermée, et affiche sa propre notification.

    private fun prefs(c: Context) = c.getSharedPreferences("telechargements-ia", Context.MODE_PRIVATE)
    private fun gestionnaire(c: Context) = c.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    /** État lu auprès du gestionnaire : statut, octets reçus, total, raison d'un échec ou d'une attente. */
    class Suivi(val statut: Int, val recu: Long, val total: Long, val raison: Int)

    private fun suivi(c: Context, m: ModeleIA): Suivi? {
        val id = prefs(c).getLong(m.id, -1L).takeIf { it >= 0 } ?: return null
        return runCatching {
            gestionnaire(c).query(DownloadManager.Query().setFilterById(id))?.use { cur ->
                if (!cur.moveToFirst()) return null
                Suivi(
                    cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                    cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                    cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                    cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
                )
            }
        }.getOrNull()
    }

    /** Termine proprement un téléchargement fini ou échoué : renommage, ou message d'erreur gardé. */
    fun verifier(c: Context, m: ModeleIA) {
        val id = prefs(c).getLong(m.id, -1L).takeIf { it >= 0 } ?: return
        val s = suivi(c, m)
        when {
            s == null -> prefs(c).edit().remove(m.id).putString("erreur:${m.id}", "téléchargement interrompu, relance-le").apply()
            s.statut == DownloadManager.STATUS_SUCCESSFUL -> {
                val p = partiel(c, m)
                if (p.length() > 0 && (p.length() == m.octets || s.total <= 0 || p.length() == s.total) && p.renameTo(fichier(c, m))) {
                    prefs(c).edit().remove(m.id).remove("erreur:${m.id}").apply()
                } else {
                    p.delete()
                    prefs(c).edit().remove(m.id).putString("erreur:${m.id}", "fichier incomplet, relance le téléchargement").apply()
                }
            }
            s.statut == DownloadManager.STATUS_FAILED -> {
                gestionnaire(c).remove(id)
                partiel(c, m).delete()
                prefs(c).edit().remove(m.id).putString("erreur:${m.id}", raisonEchec(s.raison)).apply()
            }
        }
    }

    fun telecharger(c: Context, m: ModeleIA) {
        if (installe(c, m) || enTelechargement(c, m)) return
        partiel(c, m).delete()
        val r = DownloadManager.Request(android.net.Uri.parse(m.url))
            .setTitle("PodNotes · ${m.nom}")
            .setDescription("Modèle d'intelligence artificielle, ${Modeles.taille(m.octets)}")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setDestinationUri(android.net.Uri.fromFile(partiel(c, m)))
        val id = gestionnaire(c).enqueue(r)
        prefs(c).edit().putLong(m.id, id).remove("erreur:${m.id}").apply()
    }

    fun enTelechargement(c: Context, m: ModeleIA): Boolean {
        verifier(c, m)
        return prefs(c).getLong(m.id, -1L) >= 0
    }

    fun progression(c: Context, m: ModeleIA): Float {
        val s = suivi(c, m) ?: return 0f
        val total = if (s.total > 0) s.total else m.octets
        return (s.recu.toFloat() / total).coerceIn(0f, 1f)
    }

    /** « en attente du réseau », « en file »… : pourquoi rien n'avance, quand rien n'avance. */
    fun attente(c: Context, m: ModeleIA): String? {
        val s = suivi(c, m) ?: return null
        return when (s.statut) {
            DownloadManager.STATUS_PENDING -> "en file d'attente du téléphone…"
            DownloadManager.STATUS_PAUSED -> when (s.raison) {
                DownloadManager.PAUSED_WAITING_FOR_NETWORK -> "en attente de réseau"
                DownloadManager.PAUSED_QUEUED_FOR_WIFI -> "en attente du Wi-Fi"
                DownloadManager.PAUSED_WAITING_TO_RETRY -> "coupure réseau, nouvel essai automatique…"
                else -> "en pause"
            }
            else -> null
        }
    }

    fun erreur(c: Context, m: ModeleIA): String? = prefs(c).getString("erreur:${m.id}", null)

    private fun raisonEchec(r: Int) = when (r) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "place insuffisante sur le téléphone"
        DownloadManager.ERROR_HTTP_DATA_ERROR, DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "le serveur a interrompu l'envoi"
        DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "trop de redirections"
        DownloadManager.ERROR_CANNOT_RESUME -> "reprise impossible, relance le téléchargement"
        DownloadManager.ERROR_FILE_ERROR, DownloadManager.ERROR_DEVICE_NOT_FOUND -> "écriture impossible sur le téléphone"
        in 400..599 -> "erreur du serveur ($r)"
        else -> "échec du téléchargement ($r)"
    }

    fun annuler(c: Context, m: ModeleIA) {
        val id = prefs(c).getLong(m.id, -1L)
        if (id >= 0) runCatching { gestionnaire(c).remove(id) }
        prefs(c).edit().remove(m.id).apply()
        partiel(c, m).delete()
    }

    fun supprimer(c: Context, m: ModeleIA) {
        if (Local.charge == m.id) Local.liberer()
        annuler(c, m)
        fichier(c, m).delete()
    }

    fun octetsInstalles(c: Context): Long = TOUS.sumOf { fichier(c, it).length() }
}

/** Mémoire et stockage du téléphone, pour conseiller un modèle. */
object Appareil {
    fun ramTotale(c: Context): Long = ActivityManager.MemoryInfo().also {
        (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it)
    }.totalMem

    fun ramLibre(c: Context): Long = ActivityManager.MemoryInfo().also {
        (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it)
    }.availMem

    fun stockageLibre(c: Context): Long = StatFs(Modeles.dossier(c).path).availableBytes

    /** Moins de 8 Go de RAM : le petit modèle ; au-delà, E4B. */
    fun modeleConseille(c: Context): ModeleIA =
        if (ramTotale(c) < 7_500_000_000L) ModelesIA.parId("gemma4-e2b") else ModelesIA.parId("gemma4-e4b")
}

enum class Longueur(val id: String, val nom: String, val consigne: String, val jetons: Int) {
    COURTE("courte", "Courte", "en 3 à 5 phrases", 400),
    MOYENNE("moyenne", "Moyenne", "en 2 ou 3 paragraphes", 900),
    LONGUE("longue", "Longue", "de façon détaillée, en 4 à 6 paragraphes", 1800);

    companion object {
        fun parId(id: String?) = entries.firstOrNull { it.id == id } ?: MOYENNE
    }
}

object ReglagesIA {
    private fun p(c: Context) = c.getSharedPreferences("ia", Context.MODE_PRIVATE)

    /** Désactivée par défaut : rien n'est téléchargé tant que l'utilisateur ne l'a pas demandé. */
    fun active(c: Context) = p(c).getBoolean("active", false)
    fun changerActive(c: Context, v: Boolean) = p(c).edit().putBoolean("active", v).apply()

    fun fournisseur(c: Context) = Fournisseur.parId(p(c).getString("fournisseur", "local"))
    fun choisirFournisseur(c: Context, f: Fournisseur) = p(c).edit().putString("fournisseur", f.id).apply()

    fun modele(c: Context) = ModelesIA.parId(p(c).getString("modele", Appareil.modeleConseille(c).id))
    fun choisirModele(c: Context, m: ModeleIA) = p(c).edit().putString("modele", m.id).apply()

    /** Nom du modèle distant ; vide = celui proposé par défaut pour ce fournisseur. */
    fun modeleDistant(c: Context, f: Fournisseur) = p(c).getString("modele:${f.id}", "")!!.ifBlank { f.modeleParDefaut }
    fun changerModeleDistant(c: Context, f: Fournisseur, v: String) = p(c).edit().putString("modele:${f.id}", v.trim()).apply()

    fun longueur(c: Context) = Longueur.parId(p(c).getString("longueur", "moyenne"))
    fun choisirLongueur(c: Context, l: Longueur) = p(c).edit().putString("longueur", l.id).apply()

    /** Une réponse proposée dès qu'une remarque a son texte. */
    fun reponseAuto(c: Context) = p(c).getBoolean("reponseAuto", !Edition.publique)
    fun changerReponseAuto(c: Context, v: Boolean) = p(c).edit().putBoolean("reponseAuto", v).apply()

    fun wikipedia(c: Context) = p(c).getBoolean("wikipedia", !Edition.publique)
    fun changerWikipedia(c: Context, v: Boolean) = p(c).edit().putBoolean("wikipedia", v).apply()

    /** Vitesse mesurée sur ce téléphone : lecture et écriture en jetons par seconde. */
    fun mesure(c: Context, m: ModeleIA): Pair<Double, Double>? {
        val s = p(c).getString("mesure:${m.id}", null) ?: return null
        val o = runCatching { JSONObject(s) }.getOrNull() ?: return null
        return Pair(o.optDouble("lecture"), o.optDouble("ecriture"))
    }

    fun noterMesure(c: Context, m: ModeleIA, lecture: Double, ecriture: Double) =
        p(c).edit().putString("mesure:${m.id}", JSONObject().put("lecture", lecture).put("ecriture", ecriture).toString()).apply()

    /** Prête à travailler : activée et moteur disponible (modèle installé ou clé saisie). */
    fun prete(c: Context): Boolean = active(c) && when (val f = fournisseur(c)) {
        Fournisseur.LOCAL -> ModelesIA.installe(c, modele(c))
        else -> Cles.lire(c, f) != null
    }

    fun nomMoteur(c: Context): String = when (val f = fournisseur(c)) {
        Fournisseur.LOCAL -> modele(c).nom
        else -> "${f.nom} · ${modeleDistant(c, f)}"
    }
}

/** Clés d'API chiffrées par une clé du coffre Android : jamais en clair sur le disque, jamais exportées. */
object Cles {
    private const val ALIAS = "podnotes-cles-api"

    private fun cleSecrete(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return g.generateKey()
    }

    private fun p(c: Context) = c.getSharedPreferences("cles", Context.MODE_PRIVATE)

    fun ecrire(c: Context, f: Fournisseur, cle: String?) = ecrire(c, f.id, cle)

    fun lire(c: Context, f: Fournisseur): String? = lire(c, f.id)

    /** Même coffre pour les autres clés : dossier partagé (« partage »), Radio France (« radiofrance »). */
    fun ecrire(c: Context, nom: String, cle: String?) {
        val v = cle?.trim()
        if (v.isNullOrEmpty()) {
            p(c).edit().remove(nom).apply()
            return
        }
        val chiffre = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, cleSecrete()) }
        val donnees = chiffre.doFinal(v.toByteArray())
        val tout = chiffre.iv + donnees
        p(c).edit().putString(nom, Base64.encodeToString(tout, Base64.NO_WRAP)).commit()
    }

    fun lire(c: Context, nom: String): String? = runCatching {
        val tout = Base64.decode(p(c).getString(nom, null) ?: return null, Base64.NO_WRAP)
        val chiffre = Cipher.getInstance("AES/GCM/NoPadding")
        chiffre.init(Cipher.DECRYPT_MODE, cleSecrete(), GCMParameterSpec(128, tout, 0, 12))
        String(chiffre.doFinal(tout, 12, tout.size - 12))
    }.getOrNull()

    /** « sk-…a3f9 » : de quoi reconnaître sa clé sans l'afficher. */
    fun apercu(c: Context, f: Fournisseur): String? = lire(c, f)?.let { k ->
        if (k.length <= 8) "••••" else k.take(3) + "…" + k.takeLast(4)
    }
}

/** Ce que rend un moteur : le texte, et la vitesse quand elle est connue. */
class Reponse(val texte: String, val lectureParS: Double? = null, val ecritureParS: Double? = null)

// ---------------------------------------------------------------- moteurs

/** Gemma ou Qwen sur le téléphone, via LiteRT-LM : la puce graphique d'abord, le processeur en secours. */
object Local {
    private var moteur: Engine? = null
    @Volatile var charge: String? = null
        private set
    private var contexte = 0

    /** Au-delà, le modèle du téléphone ne peut plus tout lire : mieux vaut refuser que rendre du charabia. */
    const val FENETRE = 32_768

    @Synchronized
    fun generer(c: Context, m: ModeleIA, systeme: String, message: String, jetonsMax: Int): Reponse {
        val besoin = (systeme.length + message.length) / 3 + jetonsMax + 512
        // Avant la 1.3, le besoin était simplement ramené à 32 768 : la demande était tronquée en silence
        // et le modèle répondait à côté (résumé illisible d'une émission d'une heure, signalé le 20/09).
        if (besoin > FENETRE) throw IllegalStateException(
            "texte trop long pour ${m.nom} : environ ${besoin / 1000} 000 jetons pour une fenêtre de 32 000. " +
                "Fais d'abord un résumé, ou choisis un fournisseur en ligne."
        )
        val taille = if (besoin <= 8_192) 8_192 else if (besoin <= 16_384) 16_384 else FENETRE
        val e = moteurPour(c, m, taille)
        val conv = e.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(systeme),
                samplerConfig = SamplerConfig(40, 0.95, 0.6, 0),
            )
        )
        try {
            val t0 = android.os.SystemClock.elapsedRealtime()
            val msg = conv.sendMessage(if (m.qwen) "$message\n\n/no_think" else message)
            val texte = msg.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
            // vitesse d'ensemble estimée (≈ 3,5 caractères par jeton en français) : lecture + écriture confondues
            val s = (android.os.SystemClock.elapsedRealtime() - t0) / 1000.0
            val lus = (systeme.length + message.length) / 3.5
            val ecrits = texte.length / 3.5
            return Reponse(nettoyer(texte), if (s > 0) lus / s else null, if (s > 0) ecrits / s else null)
        } finally {
            conv.close()
        }
    }

    private fun moteurPour(c: Context, m: ModeleIA, taille: Int): Engine {
        val deja = moteur
        if (deja != null && charge == m.id && contexte >= taille) return deja
        liberer()
        val chemin = ModelesIA.fichier(c, m).absolutePath
        val cache = File(c.cacheDir, "litertlm").apply { mkdirs() }.absolutePath
        val e = try {
            Engine(EngineConfig(modelPath = chemin, backend = Backend.GPU(), maxNumTokens = taille, cacheDir = cache)).also { it.initialize() }
        } catch (ex: Throwable) {
            Engine(EngineConfig(modelPath = chemin, backend = Backend.CPU(), maxNumTokens = taille, cacheDir = cache)).also { it.initialize() }
        }
        moteur = e
        charge = m.id
        contexte = taille
        return e
    }

    @Synchronized
    fun liberer() {
        runCatching { moteur?.close() }
        moteur = null
        charge = null
        contexte = 0
    }

    /** Qwen peut laisser un bloc de réflexion vide ; on ne garde que la réponse. */
    private fun nettoyer(t: String): String {
        var s = t.replace(Regex("(?s)<think>.*?</think>"), "")
        // bloc de réflexion resté ouvert (réponse coupée) : tout ce qui suit est du brouillon
        val i = s.indexOf("<think>")
        if (i >= 0) s = s.take(i)
        return s.trim().ifBlank { t.trim() }
    }
}

/** Claude par le kit officiel d'Anthropic. */
object Claude {
    private var client: AnthropicClient? = null
    private var cleClient: String? = null

    @Synchronized
    private fun client(cle: String): AnthropicClient {
        client?.let { if (cleClient == cle) return it }
        return AnthropicOkHttpClient.builder().apiKey(cle).timeout(Duration.ofMinutes(10)).build().also {
            client = it
            cleClient = cle
        }
    }

    fun generer(cle: String, modele: String, systeme: String, message: String, jetonsMax: Int): Reponse {
        val params = MessageCreateParams.builder()
            .model(modele)
            .maxTokens(maxOf(16_000L, jetonsMax.toLong()))
            .system(systeme)
            .addUserMessage(message)
            // en cas de refus par les filtres de sécurité, le serveur bascule sur un autre modèle Claude
            .addBeta("server-side-fallback-2026-07-01")
            .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
            .build()
        val r = client(cle).beta().messages().create(params)
        if (r.stopReason().orElse(null) == BetaStopReason.REFUSAL) throw IOException("Claude a refusé de répondre à cette demande")
        val texte = r.content().mapNotNull { b -> b.text().orElse(null)?.text() }.joinToString("")
        return Reponse(texte.trim())
    }
}

/** Gemini, Mistral et ChatGPT : requêtes web simples, sans bibliothèque. */
object Distant {
    fun generer(f: Fournisseur, cle: String, modele: String, systeme: String, message: String, jetonsMax: Int): Reponse = when (f) {
        Fournisseur.GEMINI -> gemini(cle, modele, systeme, message, jetonsMax)
        Fournisseur.MISTRAL -> chat("https://api.mistral.ai/v1/chat/completions", cle, modele, systeme, message, jetonsMax, "max_tokens")
        Fournisseur.CHATGPT -> chat("https://api.openai.com/v1/chat/completions", cle, modele, systeme, message, jetonsMax, "max_completion_tokens")
        else -> throw IllegalArgumentException(f.nom)
    }

    private fun chat(url: String, cle: String, modele: String, systeme: String, message: String, jetonsMax: Int, champMax: String): Reponse {
        val corps = JSONObject()
            .put("model", modele)
            .put(champMax, maxOf(4_000, jetonsMax * 3))
            .put(
                "messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systeme))
                    .put(JSONObject().put("role", "user").put("content", message))
            )
        val o = poster(url, corps, mapOf("Authorization" to "Bearer $cle"))
        val texte = o.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content")
        return Reponse(texte.trim())
    }

    private fun gemini(cle: String, modele: String, systeme: String, message: String, jetonsMax: Int): Reponse {
        val corps = JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systeme))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", message)))))
            .put("generationConfig", JSONObject().put("maxOutputTokens", maxOf(4_000, jetonsMax * 3)))
        val o = poster(
            "https://generativelanguage.googleapis.com/v1beta/models/$modele:generateContent", corps, mapOf("x-goog-api-key" to cle)
        )
        val parts = o.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
        val texte = (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
        return Reponse(texte.trim())
    }

    private fun poster(url: String, corps: JSONObject, entetes: Map<String, String>): JSONObject {
        val cx = URL(url).openConnection() as HttpURLConnection
        cx.requestMethod = "POST"
        cx.doOutput = true
        cx.connectTimeout = 20_000
        cx.readTimeout = 600_000
        cx.setRequestProperty("Content-Type", "application/json")
        entetes.forEach { (k, v) -> cx.setRequestProperty(k, v) }
        try {
            cx.outputStream.use { it.write(corps.toString().toByteArray()) }
            val code = cx.responseCode
            val flux = if (code in 200..299) cx.inputStream else cx.errorStream
            val texte = flux?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            if (code !in 200..299) {
                val detail = runCatching { JSONObject(texte).optJSONObject("error")?.optString("message") }.getOrNull()
                throw IOException("erreur $code" + (detail?.let { " : $it" } ?: ""))
            }
            return JSONObject(texte)
        } finally {
            cx.disconnect()
        }
    }
}

/** Point d'entrée unique : le moteur choisi dans les réglages. */
object Moteur {
    fun generer(c: Context, systeme: String, message: String, jetonsMax: Int): Reponse {
        return when (val f = ReglagesIA.fournisseur(c)) {
            Fournisseur.LOCAL -> {
                val m = ReglagesIA.modele(c)
                if (!ModelesIA.installe(c, m)) throw IOException("${m.nom} n'est pas installé")
                Local.generer(c, m, systeme, message, jetonsMax).also { r ->
                    if (r.lectureParS != null && r.ecritureParS != null) ReglagesIA.noterMesure(c, m, r.lectureParS, r.ecritureParS)
                }
            }
            else -> {
                val cle = Cles.lire(c, f) ?: throw IOException("clé ${f.nom} absente")
                val modele = ReglagesIA.modeleDistant(c, f)
                if (f == Fournisseur.CLAUDE) Claude.generer(cle, modele, systeme, message, jetonsMax)
                else Distant.generer(f, cle, modele, systeme, message, jetonsMax)
            }
        }
    }
}
