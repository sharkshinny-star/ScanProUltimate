package com.example.scanpro.imaging

import android.graphics.Path
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.font.PDCIDFontType0
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1CFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.rendering.PageDrawer
import com.tom_roush.pdfbox.rendering.PageDrawerParameters
import com.tom_roush.pdfbox.util.Matrix
import com.tom_roush.pdfbox.util.Vector

/**
 * PDFBox's page drawing with one fault put right (F952): it moves a letter's kept outline to where the letter goes and
 * leaves it there, so in a Type 1 or CFF font every letter was drawn once and its later copies landed off the page. The
 * outline is put back after each letter.
 */
internal class PdfPageDrawer(doc: PDDocument) : PDFRenderer(doc) {
    override fun createPageDrawer(parameters: PageDrawerParameters): PageDrawer = Drawer(parameters)

    private class Drawer(parameters: PageDrawerParameters) : PageDrawer(parameters) {
        override fun showFontGlyph(textRenderingMatrix: Matrix, font: PDFont, code: Int, displacement: Vector) {
            val kept = when {
                font is PDType1Font || font is PDType1CFont || (font as? PDType0Font)?.descendantFont is PDCIDFontType0 -> PdfOwnLetters.outline(font, code)
                else -> null
            }
            val before = kept?.let(::Path)
            super.showFontGlyph(textRenderingMatrix, font, code, displacement)
            if (before != null) kept.set(before)
        }
    }
}
