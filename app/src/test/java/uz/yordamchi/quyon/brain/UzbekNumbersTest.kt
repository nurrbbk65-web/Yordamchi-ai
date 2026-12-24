package uz.yordamchi.quyon.brain

import org.junit.Assert.assertEquals
import org.junit.Test

class UzbekNumbersTest {

    @Test
    fun cardinalNumbers() {
        assertEquals("nol", UzbekNumbers.words(0))
        assertEquals("yetti", UzbekNumbers.words(7))
        assertEquals("o'n", UzbekNumbers.words(10))
        assertEquals("o'n bir", UzbekNumbers.words(11))
        assertEquals("yigirma", UzbekNumbers.words(20))
        assertEquals("yigirma bir", UzbekNumbers.words(21))
        assertEquals("to'qson to'qqiz", UzbekNumbers.words(99))
        assertEquals("yuz", UzbekNumbers.words(100))
        assertEquals("yuz bir", UzbekNumbers.words(101))
        assertEquals("ikki yuz uch", UzbekNumbers.words(203))
        assertEquals("bir ming", UzbekNumbers.words(1000))
        assertEquals("ikki ming yigirma olti", UzbekNumbers.words(2026))
        assertEquals("bir million", UzbekNumbers.words(1_000_000))
        assertEquals("ikki million besh", UzbekNumbers.words(2_000_005))
        assertEquals("minus besh", UzbekNumbers.words(-5))
    }

    @Test
    fun ordinalAndPossessive() {
        assertEquals("birinchi", UzbekNumbers.ordinal(1))
        assertEquals("ikkinchi", UzbekNumbers.ordinal(2))
        assertEquals("yigirmanchi", UzbekNumbers.ordinal(20))
        assertEquals("ikki ming yigirma oltinchi", UzbekNumbers.ordinal(2026))
        assertEquals("yigirma to'rti", UzbekNumbers.possessive(24))
        assertEquals("ikkisi", UzbekNumbers.possessive(2))
        assertEquals("o'ttizi", UzbekNumbers.possessive(30))
        assertEquals("biri", UzbekNumbers.possessive(1))
        assertEquals("elligi", UzbekNumbers.possessive(50))
    }

    @Test
    fun formattingAndSpeech() {
        assertEquals("5", UzbekNumbers.format(5.0))
        assertEquals("2.5", UzbekNumbers.format(2.50))
        assertEquals("0", UzbekNumbers.format(-0.0))
        assertEquals("0", UzbekNumbers.format(1e-13))
        assertEquals("0.3333", UzbekNumbers.format(1.0 / 3.0))
        assertEquals("ikki nuqta besh", UzbekNumbers.decimalSpeech(2.5))
        assertEquals("minus nol nuqta besh", UzbekNumbers.decimalSpeech(-0.5))
        assertEquals("o'n to'rt", UzbekNumbers.decimalSpeech(14.0))
    }
}
