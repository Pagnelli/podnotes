package org.agnelli.podnotes

/** Palette de la maquette : fond presque noir, une seule couleur d'accent ambrée. */
object C {
    val FOND = 0xFF0E1012.toInt()
    val SURFACE = 0xFF16191C.toInt()
    val SURFACE2 = 0xFF1D2126.toInt()
    val BORD = 0xFF23282C.toInt()
    val BORD2 = 0xFF2E343A.toInt()
    val TEXTE = 0xFFE8EBED.toInt()
    val CLAIR = 0xFFC3C9CE.toInt()
    val ATTENUE = 0xFF939BA2.toInt()
    val DISCRET = 0xFF6E767D.toInt()
    val ACCENT = 0xFFE0A458.toInt()
    val VERT = 0xFF8FC49B.toInt()
    val ROUGE = 0xFFE07A6E.toInt()
    val PUB = 0xFF3B4147.toInt()

    /** Une teinte par locuteur, même luminosité, teintes espacées (maquette, écran 3). */
    val LOCUTEURS = intArrayOf(
        0xFF7FB2E5.toInt(), 0xFFE0A458.toInt(), 0xFF8FC49B.toInt(),
        0xFFD08AA8.toInt(), 0xFFB5A0E0.toInt(), 0xFF7FCFC4.toInt(),
    )
}
