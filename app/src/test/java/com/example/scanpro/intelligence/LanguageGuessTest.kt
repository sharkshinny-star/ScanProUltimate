package com.example.scanpro.intelligence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** F1024: made-up sentences; only a plain answer counts. */
class LanguageGuessTest {
    private fun many(line: String) = List(6) { line }.joinToString("\n")

    @Test fun plainWritingIsKnown() {
        assertEquals("en", LanguageGuess.of(many("A stack is a list in which the last item that was added is the first to be taken from it.")))
        assertEquals("fr", LanguageGuess.of(many("Le jardin est dans une petite rue et les voisins sont avec nous pour la fête.")))
        assertEquals("es", LanguageGuess.of(many("El mercado está en la plaza y los vecinos vienen con una cesta para el pan.")))
        assertEquals("de", LanguageGuess.of(many("Der Garten ist nicht groß und die Nachbarn kommen mit einem Korb für das Brot.")))
        assertEquals("hi", LanguageGuess.of(many("यह बगीचा छोटा है और पड़ोसी शाम को गाँव के मंदिर में मिलते हैं")))
        assertEquals("mr", LanguageGuess.of(many("ही बाग छोटी आहे आणि शेजारी संध्याकाळी भेटतात, पण पाऊस नाही")))
        assertEquals("te", LanguageGuess.of(many("ఈ తోట చిన్నది, సాయంత్రం పక్కింటివారు వస్తారు")))
        assertEquals("ta", LanguageGuess.of(many("இந்தத் தோட்டம் சிறியது, மாலையில் அண்டை வீட்டார் வருவார்கள்")))
    }

    @Test fun whatIsNotPlainIsLeftToTheTranslator() {
        assertNull(LanguageGuess.of(""))
        assertNull(LanguageGuess.of("Total 450.00"))
        assertNull(LanguageGuess.of(many("Anil Kumar 42 Hyderabad Invoice Qty Rate Amount CGST SGST")))
        assertNull(LanguageGuess.of(many("The last item that was added is the first. यह बगीचा छोटा है और पड़ोसी शाम को मिलते हैं")))
    }
}
