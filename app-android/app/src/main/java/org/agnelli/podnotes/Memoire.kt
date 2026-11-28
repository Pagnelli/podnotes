package org.agnelli.podnotes

import android.content.Context
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * « Mémoire » : les vidéos et podcasts rangés dans la mémoire d'le serveur (demande du 07/10/2026).
 *
 * Le serveur en fait des épisodes ordinaires : une fiche `emissions/Mémoire/<nom>.episode.json`, le son récupéré
 * tout de suite dans `memoire-sons/<nom>.mp3`, puis déplacé dans `emissions/Mémoire/<nom>.mp3` quand vient son
 * tour d'être transcrit. L'application les lit dans le dossier partagé (même adresse et même clé que pour les
 * transcriptions) et les traite comme les épisodes de n'importe quel podcast : écoute, remarques, texte, voix.
 *
 * La transcription est faite d'office par le serveur, sans publicité à détecter : ce sont des conférences, des débats,
 * où chaque orateur parle d'un bloc (les candidats des Assises de l'Afer étaient pris pour de la publicité).
 */
object Memoire {
    const val TYPE = "memoire"
    const val EMISSION = "Mémoire"

    val SOURCE = Source("memoire", EMISSION, "Vidéos et podcasts de la mémoire d'le serveur", "", type = TYPE)

    /** Conférence : pas de détection de publicité, une voix compte dès qu'elle parle une minute (comme podnotes.py). */
    fun estConference(src: Source?) = src?.type == TYPE

    fun episodes(c: Context): FluxLu {
        if (!Partage.actif(c)) throw IOException("dossier partagé non configuré : renseigne-le dans les réglages")
        val fichiers = Partage.fichiers(c, "emissions", EMISSION).toSet()
        val sons = runCatching { Partage.fichiers(c, "memoire-sons").toSet() }.getOrDefault(emptySet())
        val out = mutableListOf<Episode>()
        for (nom in fichiers.filter { it.endsWith(".episode.json") }) {
            val base = nom.dropLast(".episode.json".length)
            val url = when {
                "$base.mp3" in fichiers -> Partage.urlFichier(c, "emissions", EMISSION, "$base.mp3")
                "$base.mp3" in sons -> Partage.urlFichier(c, "memoire-sons", "$base.mp3")
                else -> continue // son pas encore récupéré par le serveur
            }
            val f = runCatching { JSONObject(Partage.lireFichier(c, "emissions", EMISSION, nom)) }.getOrNull() ?: continue
            val guid = f.optString("guid")
            if (guid.isBlank()) continue
            val inv = f.optJSONArray("invites")
            val invites = (0 until (inv?.length() ?: 0)).mapNotNull { i ->
                inv!!.optJSONObject(i)?.let { Invite(it.optString("nom"), it.optString("fonction").takeIf { x -> x != "null" } ?: "") }
            }.filter { it.nom.isNotBlank() }
            val titre = f.optString("titre").ifBlank { base }
            out.add(
                Episode(
                    guid = guid, source = SOURCE.id, titre = titre, titreBrut = f.optString("titre_rss").ifBlank { titre },
                    date = date(f), url = url, dureeSec = f.optInt("duree_rss_s"), animateur = null, invites = invites,
                    resume = f.optString("resume_rss").takeIf { it != "null" } ?: "", partie = 0,
                )
            )
        }
        return FluxLu(out.sortedByDescending { it.date }, null, EMISSION, SOURCE.diffuseur)
    }

    private fun date(f: JSONObject): Long =
        runCatching { OffsetDateTime.parse(f.getString("publie")).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDate.parse(f.getString("date")).atTime(12, 0).atZone(ZoneId.of("Europe/Paris")).toInstant().toEpochMilli() }.getOrNull()
            ?: System.currentTimeMillis()
}
