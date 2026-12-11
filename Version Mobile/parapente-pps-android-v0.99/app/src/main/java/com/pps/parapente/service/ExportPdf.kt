package com.pps.parapente.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.pps.parapente.R
import com.pps.parapente.data.AtelierComplet
import com.pps.parapente.data.Creneau
import com.pps.parapente.data.JourneeEntity
import com.pps.parapente.data.plageHoraire
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/**
 * Export du planning d'une journée en PDF (A4), même contenu que sur PC : en-tête, puis le matin
 * et l'après-midi avec leurs ateliers (horaires, lieu, responsable, épreuves dans l'ordre de passage).
 */
object ExportPdf {

    private const val LARGEUR = 595f
    private const val HAUTEUR = 842f
    private const val MARGE = 40f
    private const val UTILE = LARGEUR - 2 * MARGE
    private const val BAS = HAUTEUR - 56f // en dessous : pied de page
    private const val PAD = 12f

    private val BLEU = Color.parseColor("#1b3a5c")
    private val TEXTE = Color.parseColor("#243447")
    private val GRIS = Color.parseColor("#566779")
    private val BORDURE = Color.parseColor("#d5dde6")
    private val FOND_MATIN = Color.parseColor("#e4eefb")
    private val TEXTE_MATIN = Color.parseColor("#1c4a85")
    private val FOND_APRES_MIDI = Color.parseColor("#fcecd6")
    private val TEXTE_APRES_MIDI = Color.parseColor("#7a4608")

    private const val CHAMPIONNAT = "Championnat de France de Parapente sapeur-pompiers"

    /** Nom de fichier proposé : « Planning - Journée 1 - 25-07-2027.pdf ». */
    fun nomFichier(journee: JourneeEntity): String {
        var nom = "Planning - " + journee.nom.trim()
        journee.dateJournee?.takeIf { it.isNotBlank() }?.let { iso ->
            val p = iso.split("-")
            if (p.size == 3) nom += " - ${p[2]}-${p[1]}-${p[0]}"
        }
        return nom.replace(Regex("[\\\\/:*?\"<>|]"), "-") + ".pdf"
    }

    /** Un élément vertical de la page : sa hauteur et son dessin à partir de y. */
    private class Bloc(val hauteur: Float, val dessiner: (Canvas, Float) -> Unit)

    fun ecrire(context: Context, journee: JourneeEntity, ateliers: List<AtelierComplet>, sortie: OutputStream) {
        val logo = BitmapFactory.decodeResource(context.resources, R.drawable.logo)
        val blocs = mutableListOf<Bloc>()
        for (creneau in Creneau.tous) {
            val liste = ateliers.filter { it.atelier.creneau == creneau }
            blocs.add(blocCreneau(creneau, liste.size))
            if (liste.isEmpty()) blocs.add(blocTexte("Aucun atelier sur ce créneau.", GRIS))
            liste.forEach { blocs.add(blocAtelier(it)) }
        }

        // Mise en pages : un bloc qui ne tient plus passe sur la page suivante
        val pages = mutableListOf<MutableList<Pair<Bloc, Float>>>()
        var page = mutableListOf<Pair<Bloc, Float>>()
        var y = MARGE + 110f // sous l'en-tête de la première page
        for (b in blocs) {
            if (y + b.hauteur > BAS && page.isNotEmpty()) {
                pages.add(page)
                page = mutableListOf()
                y = MARGE + 36f // sous l'en-tête des pages suivantes
            }
            page.add(b to y)
            y += b.hauteur + 10f
        }
        pages.add(page)

        val doc = PdfDocument()
        val exporteLe = SimpleDateFormat("dd/MM/yyyy 'à' HH:mm", Locale.FRANCE).format(Date())
        try {
            pages.forEachIndexed { i, contenu ->
                val p = doc.startPage(PdfDocument.PageInfo.Builder(LARGEUR.toInt(), HAUTEUR.toInt(), i + 1).create())
                val c = p.canvas
                if (i == 0) enTete(c, journee, ateliers, logo) else enTeteSuite(c, journee)
                contenu.forEach { (bloc, haut) -> bloc.dessiner(c, haut) }
                piedDePage(c, exporteLe, i + 1, pages.size)
                doc.finishPage(p)
            }
            doc.writeTo(sortie)
        } finally {
            doc.close()
        }
    }

    // ---------------------------------------------------------------- en-têtes et pied de page

    private fun enTete(c: Canvas, journee: JourneeEntity, ateliers: List<AtelierComplet>, logo: Bitmap?) {
        val h = 92f
        c.drawRoundRect(RectF(MARGE, MARGE, LARGEUR - MARGE, MARGE + h), 8f, 8f, fond(BLEU))
        var x = MARGE + PAD
        if (logo != null) {
            c.drawBitmap(logo, null, RectF(x, MARGE + 12f, x + 68f, MARGE + 80f), Paint(Paint.FILTER_BITMAP_FLAG))
            x += 80f
        }
        c.drawText(CHAMPIONNAT, x, MARGE + 26f, texte(9.5f, Color.parseColor("#b9c5d2")))
        c.drawText(couper("Planning – ${journee.nom}", texte(18f, Color.WHITE, true), LARGEUR - MARGE - PAD - x), x, MARGE + 50f, texte(18f, Color.WHITE, true))
        val nbEpreuves = ateliers.sumOf { it.epreuves.size }
        val infos = listOfNotNull(
            dateLongue(journee.dateJournee),
            "${ateliers.size} atelier" + (if (ateliers.size > 1) "s" else ""),
            "$nbEpreuves épreuve" + (if (nbEpreuves > 1) "s" else "")
        ).joinToString("  ·  ")
        c.drawText(infos, x, MARGE + 72f, texte(10.5f, Color.WHITE))
    }

    private fun enTeteSuite(c: Canvas, journee: JourneeEntity) {
        c.drawText("Planning – ${journee.nom} (suite)", MARGE, MARGE + 14f, texte(11f, RED, true))
        c.drawLine(MARGE, MARGE + 22f, LARGEUR - MARGE, MARGE + 22f, trait(BORDURE))
    }

    private fun piedDePage(c: Canvas, exporteLe: String, numero: Int, total: Int) {
        val y = HAUTEUR - 30f
        c.drawLine(MARGE, y - 14f, LARGEUR - MARGE, y - 14f, trait(BORDURE))
        c.drawText("$CHAMPIONNAT · exporté le $exporteLe", MARGE, y, texte(8.5f, GRIS))
        val p = texte(8.5f, GRIS)
        val numeroTexte = "Page $numero / $total"
        c.drawText(numeroTexte, LARGEUR - MARGE - p.measureText(numeroTexte), y, p)
    }

    // ---------------------------------------------------------------- blocs

    private fun blocCreneau(creneau: String, nb: Int): Bloc {
        val matin = creneau == Creneau.MATIN
        return Bloc(28f) { c, y ->
            c.drawRoundRect(RectF(MARGE, y, LARGEUR - MARGE, y + 28f), 6f, 6f, fond(if (matin) FOND_MATIN else FOND_APRES_MIDI))
            val couleur = if (matin) TEXTE_MATIN else TEXTE_APRES_MIDI
            c.drawText(Creneau.libelle(creneau), MARGE + PAD, y + 19f, texte(13f, couleur, true))
            val compte = when (nb) { 0 -> "aucun atelier"; 1 -> "1 atelier"; else -> "$nb ateliers" }
            val p = texte(10f, couleur)
            c.drawText(compte, LARGEUR - MARGE - PAD - p.measureText(compte), y + 19f, p)
        }
    }

    private fun blocTexte(contenu: String, couleur: Int) = Bloc(16f) { c, y ->
        c.drawText(contenu, MARGE + PAD, y + 12f, texte(10f, couleur))
    }

    private fun blocAtelier(ac: AtelierComplet): Bloc {
        val a = ac.atelier
        val titre = texte(12.5f, TEXTE, true)
        val info = texte(10f, GRIS)
        val epreuve = texte(10.5f, TEXTE)
        val largeurTexte = UTILE - 2 * PAD
        val infos = listOfNotNull(
            a.plageHoraire().ifBlank { null },
            a.lieu?.takeIf { it.isNotBlank() },
            a.responsable?.takeIf { it.isNotBlank() }?.let { "Resp. $it" }
        ).joinToString("  ·  ")
        val lignesInfos = if (infos.isEmpty()) emptyList() else envelopper(infos, info, largeurTexte)
        val lignesEpreuves = if (ac.epreuves.isEmpty()) listOf("Aucune épreuve dans cet atelier.")
        else ac.epreuves.mapIndexed { i, e -> "${i + 1}.  ${e.nom}" }.flatMap { envelopper(it, epreuve, largeurTexte - 8f) }

        val hauteur = PAD + 16f + lignesInfos.size * 13f + 6f + lignesEpreuves.size * 15f + PAD - 4f
        return Bloc(hauteur) { c, y ->
            val cadre = RectF(MARGE, y, LARGEUR - MARGE, y + hauteur)
            c.drawRoundRect(cadre, 6f, 6f, fond(Color.WHITE))
            c.drawRoundRect(cadre, 6f, 6f, trait(BORDURE))
            var ly = y + PAD + 20f
            c.drawText(couper(a.nom, titre, largeurTexte), MARGE + PAD, ly, titre)
            ly += 5f
            lignesInfos.forEach { ly += 13f; c.drawText(it, MARGE + PAD, ly, info) }
            ly += 6f
            lignesEpreuves.forEach {
                ly += 15f
                c.drawText(it, MARGE + PAD + 8f, ly, if (ac.epreuves.isEmpty()) info else epreuve)
            }
        }
    }

    // ---------------------------------------------------------------- outils

    private fun texte(taille: Float, couleur: Int, gras: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = taille
        color = couleur
        typeface = Typeface.create(Typeface.SANS_SERIF, if (gras) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun fond(couleur: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = couleur; style = Paint.Style.FILL }

    private fun trait(couleur: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = couleur; style = Paint.Style.STROKE; strokeWidth = 20f }

    /** Coupe le texte en lignes qui tiennent dans la largeur (coupure aux espaces quand c'est possible). */
    private fun envelopper(texte: String, p: Paint, largeur: Float): List<String> {
        val lignes = mutableListOf<String>()
        var reste = texte.trim()
        while (reste.isNotEmpty()) {
            var n = p.breakText(reste, flase, largeur, null)
            if (n <= 0) n = 1
            if (n < reste.length) {
                val espace = reste.lastIndexOf(' ', n)
                if (espace > 0) n = espace
            }
            lignes.add(reste.substring(0, n).trim())
            reste = reste.substring(n).trim()
        }
        return lignes
    }

    /** Une seule ligne, terminée par « … » si elle est trop longue. */
    private fun couper(texte: String, p: Paint, largeur: Float): String {
        if (p.measureText(texte) <= largeur) return texte
        val n = p.breakText(texte, true, largeur - p.measureText("…"), null)
        return texte.substring(0, n).trimEnd() + "…"
    }

    /** "2027-07-25" -> "dimanche 25 juillet 2027" ; null si absente ou illisible. */
    private fun dateLongue(iso: String?): String? = try {
        iso?.takeIf { it.isNotBlank() }?.let { LocalDate.parse(it).format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH)) }
    } catch (e: Exception) {
        iso
    }
}
