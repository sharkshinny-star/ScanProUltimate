package com.example.scanpro.intelligence

import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the translator is given, with a stand-in that puts words in capitals between angle marks. */
class TranslationRulesTest {
    private val given = ArrayList<String>()
    private fun paragraph(text: String, translate: (String) -> String = { "«$it»" }): String =
        runBlocking { TranslationRules.paragraph(text, Locale.ENGLISH) { given += it; translate(it) } }

    @Test fun codeNumbersAndIdsStay() {
        for (same in listOf(
            "#include<stdio.h>", "int main() { return 0; }", "for (i = 0; i < n; i++)", "printf(\"%d\", x);", "x == y && z",
            "System.out.println(total);", "21A91A0501", "3,500.00", "12/08/2026", "https://example.com/a?b=c", "name@example.com",
            "CSE", "A", "(a + b) * 2 = 14", "- 7 -"
        )) assertEquals(same, paragraph(same))
        assertEquals(emptyList<String>(), given)
    }

    @Test fun proseIsNotMistakenForCode() {
        for (prose in listOf(
            "Write a program to find the largest number.", "The value (see Fig. 2) is small; repeat the step.",
            "Return the form to the office before Monday.", "Import duty is 5% of the price.", "For more details, ask the teacher."
        )) {
            assertFalse(prose, TranslationRules.isCode(prose))
            assertTrue(prose, TranslationRules.hasWords(prose))
        }
    }

    @Test fun oneSentenceAtATimeAndLinesOfAParagraphAreJoined() {
        assertEquals("«The first line goes on here.» «Then comes another.»", paragraph("The first line\ngoes on here. Then comes another."))
        assertEquals(listOf("The first line goes on here.", "Then comes another."), given)
    }

    @Test fun addressesAndRomanNumeralsAreNeverGivenAway() {
        assertEquals("«Write to» name@example.com «before the visit»", paragraph("Write to name@example.com before the visit"))
        assertEquals("«Year» I", paragraph("Year I"))
        assertEquals("«Unit» IV «Sorting»", paragraph("Unit IV Sorting"))
        // "I" the word is still a word.
        assertEquals("«When I came home it was late»", paragraph("When I came home it was late"))
    }

    @Test fun aLostNumberIsPutBack() {
        // A translator that drops digits.
        val said = paragraph("Pay 3,500 rupees before 12 March") { it.filterNot(Char::isDigit).trim(' ', ',') }
        assertEquals("Pay 3,500 rupees before 12 March", said)
        // Digits in another script are not lost.
        given.clear()
        assertEquals("१२ मार्च से पहले", paragraph("Before 12 March") { "१२ मार्च से पहले" })
        assertEquals(1, given.size)
    }

    @Test fun headingsInCapitalsAreReadInSmallLetters() {
        paragraph("COMPUTER SCIENCE LAB")
        assertEquals(listOf("Computer science lab"), given)
    }

    @Test fun sentencesJoinBackExactly() {
        val text = "One. Two!  Three?\tFour " + "word ".repeat(400)
        assertEquals(text, TranslationRules.sentences(text, Locale.ENGLISH).joinToString(""))
        assertTrue(TranslationRules.sentences(text, Locale.ENGLISH).all { it.length <= TranslationRules.MAX_SENTENCE })
    }

    private class Marking : TranslationSession {
        override val sourceTag = "en"
        override val leftInOtherLanguages = 0
        override suspend fun paragraph(text: String) = TranslationRules.paragraph(text, Locale.ENGLISH) { "<$it>" }
        override fun close() = Unit
    }

    @Test fun plainTextKeepsItsBlankLinesListsAndCode() {
        val translator = object : Translator {
            override suspend fun open(sample: String, targetTag: String, onDownload: (percent: Int?) -> Unit) = Marking()
        }
        val text = "This is a long line of the first paragraph\nand it goes on for a little while here.\n\n1. Open the file\n2. Read it well\nint a = 0;\n\n\nThe end."
        assertEquals(
            "<This is a long line of the first paragraph and it goes on for a little while here.>\n\n1. <Open the file>\n2. <Read it well>\nint a = 0;\n\n\n<The end.>",
            runBlocking { translator.translate(text, "te") }
        )
    }

    /** F1027: a form's labels, names and places look like other languages to the guesser. */
    @Test fun aFormsLabelsAndNamesAreTranslatedWhateverTheyLookLike() {
        for (label in listOf("District Officer", "GARDENIA MARIGOLD THISTLE ROSEBUD OF RIVERTON MEADOWFIELD HILLS", "Scholarship Apply date School/Equivalent HT No Course Name"))
            assertFalse(label, TranslationRules.leaveAsIs(label, "en"))
        assertTrue(TranslationRules.leaveAsIs("यह बगीचा छोटा है और पड़ोसी शाम को गाँव के मंदिर में मिलते हैं और बातें करते हैं ".repeat(2), "en"))
        assertTrue(TranslationRules.leaveAsIs("Le jardin est dans une petite rue et les voisins sont avec nous pour la fête. ".repeat(3), "en"))
    }
}
