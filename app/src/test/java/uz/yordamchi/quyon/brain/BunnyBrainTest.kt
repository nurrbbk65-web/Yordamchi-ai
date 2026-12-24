package uz.yordamchi.quyon.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import kotlin.random.Random

class BunnyBrainTest {

    private val fixedNow = LocalDateTime.of(2026, 12, 24, 14, 5)
    private fun brain(seed: Int = 42) = BunnyBrain(clock = { fixedNow }, random = Random(seed))

    @Test
    fun normalizesApostrophesAndPunctuation() {
        val b = brain()
        assertEquals("salom qandaysan togri", b.normalize("Salom, qandaysan? To'g'ri!"))
        assertEquals("2 + 2", b.normalize("2+2"))
        assertEquals("2.5 * 2", b.normalize("2,5 × 2"))
        assertEquals("ozbekcha", b.normalize("O‘zbekcha"))
        assertEquals("sher ayt", b.normalize("She'r ayt"))
    }

    @Test
    fun greetingAndSmallTalk() {
        val b = brain()
        val hello = b.reply("Salom")
        assertEquals("greeting", hello.intent)
        assertTrue(hello.celebrate)
        assertTrue(hello.text.startsWith("Salom"))

        assertEquals("greeting", b.reply("Assalomu alaykum").intent)
        assertTrue(b.reply("Assalomu alaykum").text.startsWith("Va alaykum assalom"))
        assertEquals("how_are_you", b.reply("Qandaysan?").intent)
        assertEquals("thanks", b.reply("Katta rahmat!").intent)
        assertEquals("goodbye", b.reply("Xayr").intent)
        assertEquals("ack", b.reply("Mayli").intent)
    }

    @Test
    fun identityAndCapabilities() {
        val b = brain()
        val identity = b.reply("Isming nima?")
        assertEquals("identity", identity.intent)
        assertTrue(identity.text.contains("Quyoncha"))

        assertEquals("identity", b.reply("Sen kimsan?").intent)
        val caps = b.reply("Nima qila olasan?")
        assertEquals("capabilities", caps.intent)
        assertTrue(caps.text.contains("hazil"))
        assertEquals("about_offline", b.reply("Sen odammisan?").intent)
        assertEquals("about_offline", b.reply("API kalitlaring bormi?").intent)
        assertEquals("age", b.reply("Yoshing necha?").intent)
        assertEquals("creator", b.reply("Seni kim yaratdi?").intent)
    }

    @Test
    fun remembersUserName() {
        val b = brain()
        val remember = b.reply("Mening ismim Ali")
        assertEquals("remember_name", remember.intent)
        assertTrue(remember.text.contains("Ali"))
        val ask = b.reply("Ismim nima?")
        assertEquals("ask_name", ask.intent)
        assertTrue(ask.text.contains("Ali"))
        assertTrue(b.reply("Salom").text.contains("Ali"))
    }

    @Test
    fun mathWorks() {
        val b = brain()
        val sum = b.reply("2+2")
        assertEquals("math", sum.intent)
        assertEquals("2 + 2 = 4", sum.text)
        assertEquals("Javob: to'rt.", sum.speech)

        assertTrue(b.reply("5 ni 3 ga ko'paytir").text.endsWith("= 15"))
        assertTrue(b.reply("10 dan 4 ni ayir").text.endsWith("= 6"))
        assertTrue(b.reply("8 ni 2 ga bo'l").text.endsWith("= 4"))
        assertTrue(b.reply("(10 + 4) / 2").text.endsWith("= 7"))
        assertTrue(b.reply("2^5").text.endsWith("= 32"))
        assertTrue(b.reply("50 ning 10 foizi").text.endsWith("= 5"))
        assertTrue(b.reply("2,5 * 2").text.endsWith("= 5"))
        assertEquals("math_error", b.reply("10 ni 0 ga bo'l").intent)

        val two = b.reply("2+2")
        assertTrue(two.speech.contains("to'rt"))
    }

    @Test
    fun timeDateAndYear() {
        val b = brain()
        val time = b.reply("Soat necha?")
        assertEquals("time", time.intent)
        assertEquals("Hozir soat 14:05.", time.text)
        assertEquals("Hozir soat o'n to'rt, besh daqiqa.", time.speech)

        val date = b.reply("Bugun sana nima?")
        assertEquals("date", date.intent)
        assertEquals("Bugun 2026-yil 24-dekabr, payshanba.", date.text)
        assertTrue(date.speech.contains("ikki ming yigirma oltinchi yil"))
        assertTrue(date.speech.contains("yigirma to'rti"))
        assertTrue(date.speech.contains("payshanba"))

        assertEquals("year", b.reply("Yil necha?").intent)
        assertEquals("Hozir 2026-yil.", b.reply("Yil necha?").text)
    }

    @Test
    fun storiesAndFollowUps() {
        val b = brain()
        val joke1 = b.reply("Hazil ayt")
        assertEquals("joke", joke1.intent)
        assertTrue(joke1.text.startsWith("Hazil:"))
        val joke2 = b.reply("Yana bitta")
        assertEquals("joke", joke2.intent)
        assertFalse(joke1.text == joke2.text)

        val fact = b.reply("Fakt ayt")
        assertEquals("fact", fact.intent)
        assertEquals("fact", b.reply("Yana").intent)

        assertEquals("motivation", b.reply("Menga motivatsiya ayt").intent)
        assertEquals("story", b.reply("Ertak ayt").intent)
        val poem = b.reply("She'r ayt")
        assertEquals("poem", poem.intent)
        assertTrue(poem.text.contains("\n"))
    }

    @Test
    fun miscellaneousIntents() {
        val b = brain()
        assertEquals("bored", b.reply("Zerikdim, nima qilay?").intent)
        assertEquals("random", b.reply("Tasodifiy son ayt").intent)
        assertTrue(Regex("Tasodifiy son: \\d+").matches(b.reply("Tasodifiy son ayt").text))
        assertEquals("random", b.reply("Tanga tashla").intent)
        assertEquals("love", b.reply("Seni yaxshi ko'raman").intent)
        assertEquals("rude", b.reply("Sen yomonsan").intent)
        assertEquals("weather", b.reply("Ob-havo qanday?").intent)
        assertEquals("news", b.reply("Yangiliklar bormi?").intent)
        assertEquals("fallback", b.reply("Kvant fizikasi haqida gapirib ber").intent)
        assertTrue(b.reply("Kvant fizikasi haqida gapirib ber").text.contains("tushunmadim"))
    }

    @Test
    fun resetConversationKeepsName() {
        val b = brain()
        b.reply("Mening ismim Nodira")
        b.reply("Hazil ayt")
        b.resetConversation()
        assertTrue(b.reply("Salom").text.startsWith("Salom, Nodira!"))
        val afterReset = b.reply("Yana ayt")
        assertEquals("fallback", afterReset.intent)
    }
}
