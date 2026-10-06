package org.agnelli.podnotes

import android.content.Context

/**
 * Place disque : les MP3 des épisodes terminés depuis longtemps peuvent partir, jamais sans confirmation
 * (décision du 23/09/2026). Remarques, diarisation et transcription restent ; pour réécouter,
 * l'épisode se retélécharge, depuis le NAS de préférence.
 */
object Nettoyage {
    data class Candidat(val source: Source, val episode: Episode, val octets: Long)

    private fun p(c: Context) = c.getSharedPreferences("reglages", Context.MODE_PRIVATE)

    /** Délai après la fin d'écoute, en jours ; 0 = ne jamais proposer. */
    fun delai(c: Context): Int = p(c).getInt("nettoyageJours", 30)
    fun changerDelai(c: Context, jours: Int) = p(c).edit().putInt("nettoyageJours", jours).apply()

    /** Épisodes terminés depuis plus de `delai` jours dont le MP3 est encore sur le téléphone. */
    fun candidats(c: Context): List<Candidat> {
        val jours = delai(c)
        if (jours <= 0) return emptyList()
        val limite = System.currentTimeMillis() - jours * 86_400_000L
        val finis = Historique.liste(c).filter { it.fini && it.vu in 1 until limite }.map { it.guid }.toHashSet()
        val out = mutableListOf<Candidat>()
        for (s in Sources.PARTOUT) for (e in Catalogue.episodes(c, s)) {
            if (e.guid !in finis || Player.episode?.guid == e.guid) continue
            val f = Store.fichierAudio(c, s, e)
            if (f.length() > 0) out.add(Candidat(s, e, f.length()))
        }
        return out
    }

    /** Supprime le MP3 d'un épisode ; tout le reste (remarques, voix, texte, IA) est gardé. */
    fun supprimerMp3(c: Context, s: Source, e: Episode): Boolean {
        if (Player.episode?.guid == e.guid) Player.liberer()
        val f = Store.fichierAudio(c, s, e)
        java.io.File(f.path + ".part").delete()
        return f.delete()
    }

    fun supprimer(c: Context, l: List<Candidat>): Long {
        var libere = 0L
        for (x in l) if (supprimerMp3(c, x.source, x.episode)) libere += x.octets
        return libere
    }

    /** L'accueil ne propose le nettoyage qu'une fois par semaine au plus. */
    fun aProposer(c: Context): Boolean =
        System.currentTimeMillis() - p(c).getLong("nettoyagePropose", 0L) > 7 * 86_400_000L

    fun propose(c: Context) = p(c).edit().putLong("nettoyagePropose", System.currentTimeMillis()).apply()
}
