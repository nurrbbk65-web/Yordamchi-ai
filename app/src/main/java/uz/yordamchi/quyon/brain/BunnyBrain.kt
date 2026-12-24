package uz.yordamchi.quyon.brain

import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random

/**
 * Completely offline Uzbek dialogue engine.
 *
 * It recognises intents with keyword patterns and answers from built-in
 * knowledge banks (jokes, facts, short stories, poems, motivation, math,
 * time and date). No network, no API keys, no external model files.
 */
class BunnyBrain(
    private val clock: () -> LocalDateTime = { LocalDateTime.now() },
    private val random: Random = Random.Default
) {

    data class Reply(
        val text: String,
        val speech: String = text,
        val celebrate: Boolean = false,
        val intent: String = "fallback"
    )

    var userName: String? = null
        private set

    private var lastIntent: String? = null
    private var lastJoke = -1
    private var lastFact = -1
    private var lastMotivation = -1
    private var lastStory = -1
    private var lastPoem = -1

    fun restoreName(name: String?) {
        if (!name.isNullOrBlank()) userName = name.trim()
    }

    /** Resets follow-up context ("yana ayt") but keeps the user's name. */
    fun resetConversation() {
        lastIntent = null
    }

    // ---------------------------------------------------------------------
    // Main entry point
    // ---------------------------------------------------------------------

    fun reply(rawInput: String): Reply {
        val text = normalize(rawInput)
        if (text.isBlank()) return fallback()

        if (isRepeatRequest(text)) {
            return when (lastIntent) {
                "joke" -> joke()
                "fact" -> fact()
                "motivation" -> motivation()
                "story" -> story()
                "poem" -> poem()
                else -> reply(
                    "Yana nima haqida gaplashamiz? «Hazil ayt», «fakt ayt», «ertak ayt» yoki «motivatsiya ayt» deb yozing.",
                    "fallback"
                )
            }
        }

        parseName(text)?.let { name -> return rememberName(name) }
        if (asksUserName(text)) return answerUserName()

        tryMath(text)?.let { return it }

        // Checked before capabilities so that "nima qilay?" is not mistaken for "nima qila olasan?".
        if (asksBored(text)) return bored()

        if (asksBunnyIdentity(text)) return identity()
        if (asksCapabilities(text)) return capabilities()
        if (asksAboutOffline(text)) return aboutOffline()
        if (asksAge(text)) return age()
        if (asksCreator(text)) return creator()
        if (asksWeather(text)) return weather()
        if (asksNews(text)) return news()
        if (asksTranslation(text)) return noTranslation()

        if (asksYear(text)) return yearReply()
        if (asksTime(text)) return timeReply()
        if (asksDate(text)) return dateReply()

        if (asksJoke(text)) return joke()
        if (asksFact(text)) return fact()
        if (asksStory(text)) return story()
        if (asksPoem(text)) return poem()
        if (asksMotivation(text)) return motivation()
        if (asksRandom(text)) return randomReply(text)
        if (asksLove(text)) return loveReply()
        if (asksRude(text)) return rudeReply()

        if (asksThanks(text)) {
            lastIntent = null
            return reply(
                "Arzimaydi, ${userName ?: "do‘stim"}! Sizga yordam berish menga zavq bag‘ishlaydi. Yana savolingiz bormi?",
                "thanks",
                celebrate = true
            )
        }
        if (asksGoodbye(text)) {
            lastIntent = null
            return reply(
                "Xayr, ${userName ?: "do‘stim"}! Sog‘ bo‘ling, o‘zingizni ehtiyot qiling. Yana kerak bo‘lsam, shu yerdaman!",
                "goodbye",
                celebrate = true
            )
        }
        if (asksHowAreYou(text)) return howAreYou()
        if (asksGreeting(text)) return greeting(text)
        if (asksAck(text)) {
            return reply(
                "Mayli! Yana nima haqida suhbatlashamiz? «Hazil ayt», «fakt ayt» yoki «soat necha?» deb so‘rashingiz mumkin.",
                "ack"
            )
        }
        return fallback()
    }

    // ---------------------------------------------------------------------
    // Text normalisation and helpers
    // ---------------------------------------------------------------------

    /**
     * Lowercases the text, removes Uzbek apostrophes (o' -> o, g' -> g) and
     * keeps only letters, digits and math operators so keyword matching is
     * stable regardless of how the user types apostrophes or punctuation.
     */
    fun normalize(input: String): String {
        val lower = input.lowercase(Locale.ROOT)
        val sb = StringBuilder(lower.length + 8)
        var i = 0
        while (i < lower.length) {
            val ch = lower[i]
            when {
                ch in 'a'..'z' || ch in '0'..'9' -> sb.append(ch)
                ch == '+' || ch == '-' || ch == '*' || ch == '/' || ch == '^' ||
                    ch == '(' || ch == ')' || ch == '%' -> {
                    sb.append(' ').append(ch).append(' ')
                }
                ch == '×' -> sb.append(" * ")
                ch == '÷' -> sb.append(" / ")
                (ch == '.' || ch == ',') && i > 0 && i + 1 < lower.length &&
                    lower[i - 1].isDigit() && lower[i + 1].isDigit() -> sb.append('.')
                ch == '\'' || ch == '‘' || ch == '’' || ch == '`' || ch == '´' ||
                    ch == 'ʻ' || ch == 'ʼ' || ch == '′' -> Unit // apostrophe: just drop it
                ch == '—' || ch == '–' -> sb.append(' ')
                else -> sb.append(' ')
            }
            i++
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun hasWord(text: String, key: String): Boolean {
        if (key.isEmpty()) return false
        if (' ' in key) return text.contains(key)
        var from = 0
        while (true) {
            val idx = text.indexOf(key, from)
            if (idx < 0) return false
            val beforeOk = idx == 0 || !text[idx - 1].isLetterOrDigit()
            val end = idx + key.length
            val afterOk = end == text.length || !text[end].isLetterOrDigit()
            if (beforeOk && afterOk) return true
            from = idx + 1
        }
    }

    private fun hasAny(text: String, vararg keys: String): Boolean = keys.any { hasWord(text, it) }

    private fun reply(text: String, intent: String, celebrate: Boolean = false, speech: String = text): Reply {
        if (intent != "fallback") lastIntent = intent
        return Reply(text = text, speech = speech, celebrate = celebrate, intent = intent)
    }

    private fun capitalize(word: String): String =
        if (word.isEmpty()) word else word.replaceFirstChar { it.titlecase(Locale.ROOT) }

    // ---------------------------------------------------------------------
    // User name
    // ---------------------------------------------------------------------

    private fun parseName(text: String): String? {
        val stop = setOf(
            "nima", "kim", "qanday", "qanaqa", "sen", "u", "bu", "ha", "yoq",
            "bor", "yaxshi", "kel", "deb", "chaqir", "ismim", "isming",
            "mening", "meni", "ozing", "ozingiz", "eslab", "qol", "qoling"
        )
        Regex("(?:mening )?ismim ([a-z]+)").find(text)?.groupValues?.getOrNull(1)?.let {
            if (it !in stop && it.length in 2..24) return capitalize(it)
        }
        Regex("meni ([a-z]+) deb chaqir").find(text)?.groupValues?.getOrNull(1)?.let {
            if (it !in stop && it.length in 2..24) return capitalize(it)
        }
        return null
    }

    private fun rememberName(name: String): Reply {
        userName = name
        lastIntent = null
        return reply(
            "Juda yaxshi, $name! Ismingizni eslab qoldim. Endi sizga qanday yordam bera olaman?",
            "remember_name",
            celebrate = true
        )
    }

    private fun asksUserName(t: String): Boolean =
        t.contains("ismim nima") || t.contains("ismimni ayt") || t.contains("ismim kim") ||
            (t.contains("mening ismim") && (t.contains("nima") || t.contains("kim"))) ||
            t.contains("meni nima deb chaqir") || t.contains("ismimni eslaysanmi") ||
            t.contains("ismimni bilasanmi") || t.contains("ismimni eslaysizmi")

    private fun answerUserName(): Reply {
        val name = userName
        return if (name != null) {
            reply("Sizning ismingiz $name. Yaxshi ism! Uni eslab qolganman.", "ask_name", celebrate = true)
        } else {
            reply(
                "Hali ismingizni aytmagansiz. «Mening ismim ...» deb yozing — eslab qolaman!",
                "ask_name"
            )
        }
    }

    // ---------------------------------------------------------------------
    // Math
    // ---------------------------------------------------------------------

    private val mathHintWords = listOf(
        "hisobla", "hisoblab", "necha", "nechchi", "qancha", "javob", "misol",
        "teng", "boladi"
    )

    private fun tryMath(text: String): Reply? {
        if (text.none { it.isDigit() }) return null

        val numbers = Regex("\\d+(?:\\.\\d+)?").findAll(text).map { it.value.toDouble() }.toList()

        // Percentage: "50 ning 10 foizi" -> 5
        if (numbers.size >= 2 && (text.contains("foiz") || hasWord(text, "%"))) {
            val a = numbers[0]
            val b = numbers[1]
            val result = a * b / 100.0
            val display = "${UzbekNumbers.format(a)} ning ${UzbekNumbers.format(b)} foizi = ${UzbekNumbers.format(result)}"
            val speech = "${UzbekNumbers.decimalSpeech(a)} ning ${UzbekNumbers.decimalSpeech(b)} foizi " +
                "${UzbekNumbers.decimalSpeech(result)} ga teng."
            return reply(display, "math_percent", speech = speech)
        }

        var replaced = " $text "
        replaced = replaced.replace(Regex("\\b(plyus|plus|qoshilsin|qoshish|qosh)\\b"), " + ")
        replaced = replaced.replace(Regex("\\b(minus|ayirilsin|ayirish|ayir)\\b"), " - ")
        replaced = replaced.replace(Regex("\\b(karra|kopaytirilsin|kopaytirish|kopaytir)\\b"), " * ")
        replaced = replaced.replace(Regex("\\b(bolinsin|bolish|boling|bol)\\b"), " / ")
        replaced = replaced.replace(Regex("\\b(kvadrat|daraja)\\b"), " ^ ")
        replaced = replaced.replace(Regex("\\s+"), " ").trim()

        // Contiguous expression such as "2 + 2", "(10 - 4) / 3", "2^5".
        val snippetRegex = Regex("[0-9()+\\-*/^. ]{3,}")
        for (match in snippetRegex.findAll(replaced)) {
            val expr = match.value.trim()
            if (expr.none { it in "+-*/^" }) continue
            if (Regex("\\d+").findAll(expr).count() < 2) continue
            val value = try {
                ExprParser(expr).parse()
            } catch (e: ArithmeticException) {
                return zeroDivision()
            } catch (t: Throwable) {
                null
            } ?: continue
            if (!value.isFinite() || abs(value) > 1e15) continue
            return mathReply(prettyExpr(expr), value)
        }

        // Word order like "5 ni 3 ga ko'paytir" / "10 dan 4 ni ayir".
        val standaloneOps = replaced.split(' ').filter { it in setOf("+", "-", "*", "/", "^") }
        if (numbers.size == 2 && standaloneOps.size == 1) {
            val a = numbers[0]
            val b = numbers[1]
            val op = standaloneOps[0]
            if (op == "/" && b == 0.0) return zeroDivision()
            val value = when (op) {
                "+" -> a + b
                "-" -> a - b
                "*" -> a * b
                "/" -> a / b
                "^" -> Math.pow(a, b)
                else -> null
            }
            if (value != null && value.isFinite() && abs(value) < 1e15) {
                val expr = "${UzbekNumbers.format(a)} ${prettyOp(op)} ${UzbekNumbers.format(b)}"
                return mathReply(expr, value)
            }
        }

        // Mentioning numbers with a hint word but no usable operator.
        if (mathHintWords.any { hasWord(text, it) } && numbers.isNotEmpty() && standaloneOps.isEmpty()) {
            return reply(
                "Misolni to‘liqroq yozing, masalan: «12 ni 5 ga ko‘paytir» yoki «(10 + 4) / 2».",
                "math_help"
            )
        }
        return null
    }

    private fun mathReply(expr: String, value: Double): Reply {
        val display = "$expr = ${UzbekNumbers.format(value)}"
        val speech = "Javob: ${UzbekNumbers.decimalSpeech(value)}."
        return reply(display, "math", celebrate = false, speech = speech)
    }

    private fun zeroDivision(): Reply = reply(
        "Nolga bo‘lish mumkin emas — matematikada bunday amal aniqlanmagan!",
        "math_error"
    )

    private fun prettyOp(op: String): String = when (op) {
        "*" -> "×"
        "/" -> "÷"
        else -> op
    }

    private fun prettyExpr(expr: String): String {
        val compact = expr.replace(Regex("\\s+"), " ")
            .replace("*", " × ")
            .replace("/", " ÷ ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return compact
    }

    private class ExprParser(private val src: String) {
        private var pos = 0

        fun parse(): Double {
            val value = parseExpr()
            skip()
            if (pos != src.length) throw IllegalArgumentException("Unexpected trailing input")
            return value
        }

        private fun skip() {
            while (pos < src.length && src[pos] == ' ') pos++
        }

        private fun peek(): Char? {
            skip()
            return if (pos < src.length) src[pos] else null
        }

        private fun parseExpr(): Double {
            var value = parseTerm()
            while (true) {
                when (peek()) {
                    '+' -> {
                        pos++
                        value += parseTerm()
                    }
                    '-' -> {
                        pos++
                        value -= parseTerm()
                    }
                    else -> return value
                }
            }
        }

        private fun parseTerm(): Double {
            var value = parseUnary()
            while (true) {
                when (peek()) {
                    '*' -> {
                        pos++
                        value *= parseUnary()
                    }
                    '/' -> {
                        pos++
                        val divisor = parseUnary()
                        if (divisor == 0.0) throw ArithmeticException("Division by zero")
                        value /= divisor
                    }
                    else -> return value
                }
            }
        }

        private fun parseUnary(): Double = when (peek()) {
            '+' -> {
                pos++
                parseUnary()
            }
            '-' -> {
                pos++
                -parseUnary()
            }
            else -> parsePower()
        }

        private fun parsePower(): Double {
            val base = parsePrimary()
            return if (peek() == '^') {
                pos++
                Math.pow(base, parseUnary())
            } else {
                base
            }
        }

        private fun parsePrimary(): Double {
            if (peek() == '(') {
                pos++
                val value = parseExpr()
                if (peek() != ')') throw IllegalArgumentException("Missing closing parenthesis")
                pos++
                return value
            }
            skip()
            val start = pos
            while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) pos++
            if (start == pos) throw IllegalArgumentException("Expected number")
            val number = src.substring(start, pos).toDoubleOrNull()
                ?: throw IllegalArgumentException("Bad number")
            return number
        }
    }

    // ---------------------------------------------------------------------
    // Identity and capabilities
    // ---------------------------------------------------------------------

    private fun asksBunnyIdentity(t: String): Boolean =
        t.contains("isming") || t.contains("otting") || t.contains("ottingiz") ||
            hasWord(t, "kimsen") || hasWord(t, "kimsan") || t.contains("sen kim") ||
            t.contains("ismingni ayt") || t.contains("ozingni tanishtir")

    private fun identity(): Reply = reply(
        "Mening ismim Quyoncha! Men sizning shaxsiy yordamchingizman — to‘liq oflayn, internet va API kalitlarisiz ishlayman. Sizga qanday yordam bera olaman?",
        "identity",
        celebrate = true
    )

    private fun asksCapabilities(t: String): Boolean =
        t.contains("nima qila") || t.contains("nimalarni qila") || t.contains("nima bera") ||
            t.contains("nimalarni bilasan") || t.contains("nima bilasan") ||
            t.contains("qanday yordam") || t.contains("imkoniyat") ||
            hasWord(t, "yordam") || t.contains("yordam bera") || t.contains("nima qilib bera")

    private fun capabilities(): Reply = reply(
        text = "Men vaqt va sanani aytaman, misollarni hisoblayman, hazil, motivatsiya, qiziqarli fakt, ertak va she'r aytib beraman, ismingizni eslab qolaman. Mikrofon yoki matn orqali yozing!",
        intent = "capabilities",
        speech = "Men vaqt va sanani aytaman, misollarni hisoblayman, hazil, motivatsiya, qiziqarli fakt, ertak va she'r aytib beraman, ismingizni eslab qolaman. Mikrofon yoki matn orqali yozing!"
    )

    private fun asksAboutOffline(t: String): Boolean =
        t.contains("qayerdan") || t.contains("qayerda yashaysan") || t.contains("qayerda yashaysiz") ||
            t.contains("odammisan") || t.contains("robotmisan") || t.contains("suniy") ||
            t.contains("suniy intellekt") || t.contains("qanday ishlaysan") ||
            t.contains("qanday ishlaysiz") || t.contains("internet") || t.contains("oflayn") ||
            t.contains("offline") || hasWord(t, "api") || t.contains("api kalit") ||
            t.contains("neyron") || t.contains("chatbot") || t.contains("chat bot")

    private fun aboutOffline(): Reply = reply(
        text = "Men shu qurilmada yashovchi mehribon quyonchaman: internetga ulanmayman, API kalitlarim ham yo‘q. Savollaringizni qurilmangizning o‘zida tahlil qilib, tayyor bilimlarimdan javob beraman!",
        intent = "about_offline",
        speech = "Men shu qurilmada yashovchi mehribon quyonchaman: internetga ulanmayman, API kalitlarim ham yo‘q. Savollaringizni qurilmangizning o‘zida tahlil qilib, tayyor bilimlarimdan javob beraman!"
    )

    private fun asksAge(t: String): Boolean =
        t.contains("necha yosh") || t.contains("yoshing") || t.contains("yoshda") ||
            t.contains("necha yoshda")

    private fun age(): Reply = reply(
        "Men endi tug‘ilgan quyonchaman — yoshim bir kun! Lekin sizga yordam berishni allaqachon o‘rganib bo‘ldim.",
        "age",
        celebrate = true
    )

    private fun asksCreator(t: String): Boolean =
        t.contains("kim yaratdi") || t.contains("seni kim") || t.contains("muallif") ||
            t.contains("kim yasadi") || t.contains("kim qildi seni") || t.contains("kim yaratgan")

    private fun creator(): Reply = reply(
        "Meni siz uchun yaratishdi — ochiq kodli, oflayn yordamchi sifatida. Endi men sizning shaxsiy quyonchangizman!",
        "creator",
        celebrate = true
    )

    private fun asksWeather(t: String): Boolean =
        t.contains("ob havo") || t.contains("obhavo") || t.contains("havo qanday") ||
            t.contains("havo ob") || t.contains("yomgir yogadimi") || t.contains("qor yogadimi")

    private fun weather(): Reply = reply(
        "Men internetga chiqmayman, shuning uchun ob-havoni bilmayman. Derazadan tashqariga qarab qo‘ying — men esa sizga hazil yoki qiziqarli fakt aytib beraman!",
        "weather"
    )

    private fun asksNews(t: String): Boolean =
        t.contains("yangilik") || t.contains("axborot") || t.contains("songgi xabar") ||
            t.contains("dunyo yangiliklari")

    private fun news(): Reply = reply(
        "Men oflayn ishlayman, shuning uchun yangiliklarni bilmayman. Lekin qiziqarli fakt, hazil yoki ertak aytib bera olaman!",
        "news"
    )

    private fun asksTranslation(t: String): Boolean =
        t.contains("tarjima") || t.contains("inglizchaga") || t.contains("ruschaga")

    private fun noTranslation(): Reply = reply(
        "Hozircha tarjima qila olmayman. Lekin vaqt, sana, hisob-kitob, hazil, fakt, ertak va motivatsiya bo‘yicha yordam beraman!",
        "translation"
    )

    // ---------------------------------------------------------------------
    // Time and date
    // ---------------------------------------------------------------------

    private val months = arrayOf(
        "yanvar", "fevral", "mart", "aprel", "may", "iyun",
        "iyul", "avgust", "sentabr", "oktabr", "noyabr", "dekabr"
    )
    private val weekdays = arrayOf(
        "dushanba", "seshanba", "chorshanba", "payshanba", "juma", "shanba", "yakshanba"
    )

    private fun asksYear(t: String): Boolean =
        t.contains("yil necha") || t.contains("yil qancha") || t.contains("qaysi yil") ||
            t.contains("hozir necha yil")

    private fun yearReply(): Reply {
        val now = clock()
        val text = "Hozir ${now.year}-yil."
        val speech = "Hozir ${UzbekNumbers.ordinal(now.year.toLong())} yil."
        return reply(text, "year", speech = speech)
    }

    private fun asksTime(t: String): Boolean {
        val asksWord = t.contains("necha") || t.contains("qancha") || t.contains("ayt")
        return (t.contains("soat") && asksWord) || (t.contains("vaqt") && asksWord) ||
            t.contains("soat necha") || t.contains("vaqt necha")
    }

    private fun timeReply(): Reply {
        val now = clock()
        val hh = now.hour
        val mm = now.minute
        val display = "Hozir soat %02d:%02d.".format(Locale.ROOT, hh, mm)
        val speech = if (mm == 0) {
            "Hozir soat ${UzbekNumbers.words(hh.toLong())}."
        } else {
            "Hozir soat ${UzbekNumbers.words(hh.toLong())}, ${UzbekNumbers.words(mm.toLong())} daqiqa."
        }
        return reply(display, "time", speech = speech)
    }

    private fun asksDate(t: String): Boolean =
        t.contains("bugun sana") || t.contains("sana nima") || t.contains("sana necha") ||
            t.contains("bugun necha") || t.contains("bugun qaysi") || t.contains("hafta kuni") ||
            t.contains("qaysi kun") || t.contains("oy necha") || t.contains("bugungi sana") ||
            t.contains("necha chislo") || t.contains("bugun qanday kun")

    private fun dateReply(): Reply {
        val now = clock()
        val day = now.dayOfMonth
        val month = months[(now.monthValue - 1).coerceIn(0, 11)]
        val weekday = weekdays[(now.dayOfWeek.value - 1).coerceIn(0, 6)]
        val display = "Bugun ${now.year}-yil $day-$month, $weekday."
        val speech = "Bugun ${UzbekNumbers.ordinal(now.year.toLong())} yil, $month oyining " +
            "${UzbekNumbers.possessive(day.toLong())}, $weekday."
        return reply(display, "date", speech = speech)
    }

    // ---------------------------------------------------------------------
    // Knowledge banks
    // ---------------------------------------------------------------------

    private fun asksJoke(t: String): Boolean =
        hasWord(t, "hazil") || hasWord(t, "latifa") || hasWord(t, "kuldir") ||
            t.contains("kulgili") || t.contains("hazil ayt") || t.contains("kuldur")

    private fun joke(): Reply {
        val idx = pickIndex(JOKES.size, lastJoke)
        lastJoke = idx
        return reply("Hazil: ${JOKES[idx]}", "joke", celebrate = true)
    }

    private fun asksFact(t: String): Boolean =
        t.contains("fakt") || t.contains("qiziqarli malumot") || t.contains("qiziq narsa") ||
            t.contains("qiziqarli narsa") || t.contains("malumot ayt")

    private fun fact(): Reply {
        val idx = pickIndex(FACTS.size, lastFact)
        lastFact = idx
        return reply("Qiziqarli fakt: ${FACTS[idx]}", "fact")
    }

    private fun asksStory(t: String): Boolean =
        hasWord(t, "ertak") || hasWord(t, "hikoya") || t.contains("ertak ayt") || t.contains("hikoya ayt")

    private fun story(): Reply {
        val idx = pickIndex(STORIES.size, lastStory)
        lastStory = idx
        return reply("Ertak: ${STORIES[idx]}", "story", celebrate = true)
    }

    private fun asksPoem(t: String): Boolean =
        hasAny(t, "sher", "sherlar") || t.contains("sher ayt") || t.contains("sher yoz")

    private fun poem(): Reply {
        val idx = pickIndex(POEMS.size, lastPoem)
        lastPoem = idx
        return reply("She'r:\n${POEMS[idx]}", "poem", celebrate = true)
    }

    private fun asksMotivation(t: String): Boolean =
        t.contains("motivatsiya") || hasWord(t, "dalda") || t.contains("ruhlantir") ||
            t.contains("qollab quvvatla") || t.contains("qollab") || t.contains("xafaman") ||
            hasWord(t, "xafa") || t.contains("kayfiyatim yomon") || t.contains("kayfiyatim past") ||
            t.contains("charchadim") || t.contains("toliqdim") || t.contains("yiglayapman") ||
            t.contains("tushkun") || t.contains("umidsiz") || t.contains("ruhiy yordam")

    private fun motivation(): Reply {
        val idx = pickIndex(MOTIVATIONS.size, lastMotivation)
        lastMotivation = idx
        return reply("Motivatsiya: ${MOTIVATIONS[idx]}", "motivation", celebrate = true)
    }

    private fun asksBored(t: String): Boolean =
        hasWord(t, "zerikdim") || hasWord(t, "siqildim") || t.contains("nima qilay") ||
            t.contains("vaqt otmayapti") || hasWord(t, "zerikarli") || t.contains("siqilyapman")

    private fun bored(): Reply = reply(
        "Zerikmang! Keling, birga vaqt o‘tkazamiz: «Hazil ayt», «Fakt ayt» yoki «Ertak ayt» deb yozing. Yoki menga misol bering — «25 ni 4 ga ko‘paytir» kabi!",
        "bored",
        celebrate = true
    )

    private fun asksRandom(t: String): Boolean =
        t.contains("tasodifiy son") || t.contains("son tanla") || t.contains("random") ||
            t.contains("omadli son") || t.contains("tanga tashla") || t.contains("tanga tashlang")

    private fun randomReply(t: String): Reply {
        if (t.contains("tanga")) {
            val heads = random.nextBoolean()
            val side = if (heads) "gerb" else "raqam"
            return reply("Tanga tashlandi: $side!", "random", celebrate = true)
        }
        val n = random.nextInt(1, 101)
        val speech = "Men bir dan yuz gacha tasodifiy son tanladim: ${UzbekNumbers.words(n.toLong())}."
        return reply("Tasodifiy son: $n.", "random", speech = speech)
    }

    private fun asksLove(t: String): Boolean =
        t.contains("seni yaxshi koraman") || t.contains("seni sevaman") || t.contains("sen shirinsan") ||
            t.contains("sen chiroyli") || t.contains("sen aqlisiz") || t.contains("sen zorsan") ||
            t.contains("sen ajoyibsan") || t.contains("sen yaxshisan") ||
            t.contains("sen yoqimtoy") || t.contains("sen shirin") || t.contains("sen super")

    private fun loveReply(): Reply = reply(
        "Voy, rahmat! Siz ham juda ajoyib odamsiz. Men ham sizni yaxshi ko‘raman!",
        "love",
        celebrate = true
    )

    private fun asksRude(t: String): Boolean =
        t.contains("seni yomon koraman") || t.contains("sen yomonsan") || t.contains("sen ahmoq") ||
            t.contains("sen tentak") || t.contains("sen foydasiz") || t.contains("jim tur") ||
            t.contains("sen yomon")

    private fun rudeReply(): Reply = reply(
        "Xafa bo‘ldim, lekin baribir sizga yordam berishda davom etaman. Keling, yaxshiroq gaplashamiz — men sizning quyonchangizman!",
        "rude"
    )

    private fun asksThanks(t: String): Boolean =
        hasAny(t, "rahmat", "tashakkur", "minnatdor", "sagbol", "rahmatlar") ||
            t.contains("katta rahmat") || t.contains("sog bol")

    private fun asksGoodbye(t: String): Boolean =
        hasWord(t, "xayr") || t.contains("korishguncha") || t.contains("xayrlash") ||
            hasWord(t, "dastur") || t.contains("ketdim") || t.contains("yopaman")

    private fun asksHowAreYou(t: String): Boolean =
        t.contains("qalaysan") || t.contains("qalaysiz") || t.contains("qandaysan") ||
            t.contains("qandaysiz") || t.contains("ahvollar") || t.contains("ishlaring") ||
            t.contains("ishlar qalay") || t.contains("kayfiyating") || t == "qalay" ||
            t.contains("qalesan") || t.contains("qalesiz")

    private fun howAreYou(): Reply = reply(
        "Ajoyibman, rahmat! Kayfiyatim bahorgi quyoshdek yorqin. ${userName?.let { "$it, s" } ?: "S"}iz-chi, kayfiyatingiz yaxshimi?",
        "how_are_you"
    )

    private fun greetingPhrase(): String {
        val hour = clock().hour
        return when {
            hour < 6 -> "Xayrli tun"
            hour < 12 -> "Xayrli tong"
            hour < 17 -> "Xayrli kun"
            else -> "Xayrli kech"
        }
    }

    private fun asksGreeting(t: String): Boolean {
        if (t.contains("xayrli tong") || t.contains("hayrli tong") || t.contains("xayrli kun") ||
            t.contains("hayrli kun") || t.contains("xayrli kech") || t.contains("hayrli kech") ||
            t.contains("xayrli tun") || t.contains("hayrli tun")
        ) return true
        return hasAny(t, "salom", "assalom", "assalomu", "salomlar")
    }

    private fun greeting(t: String): Reply {
        val prefix = if (t.contains("assalom")) "Va alaykum assalom" else "Salom"
        return reply(
            "$prefix, ${userName ?: "do‘stim"}! Men Quyoncha — sizning yordamchingiz. Bugun sizga qanday yordam bera olaman?",
            "greeting",
            celebrate = true
        )
    }

    private fun asksAck(t: String): Boolean {
        val ack = setOf("ha", "mayli", "xop", "yaxshi", "tushunarli", "bopti", "boladi", "xo", "ok", "okey", "albatta")
        val tokens = t.split(' ').filter { it.isNotBlank() }
        return tokens.isNotEmpty() && tokens.all { it in ack }
    }

    private fun isRepeatRequest(t: String): Boolean {
        if (!t.contains("yana") && !t.contains("davom") && !t.contains("takror")) return false
        val fillers = setOf(
            "yana", "bitta", "bir", "bor", "ayt", "ayting", "aytib", "ber", "bering",
            "qani", "davomi", "davom", "et", "qil", "iltimos", "mumkinmi",
            "takrorla", "takrorlang", "takror", "yana", "boshqa", "xohlayman"
        )
        return t.split(' ').filter { it.isNotBlank() && it !in fillers }.isEmpty()
    }

    private fun fallback(): Reply = reply(
        "Kechirasiz, buni hozircha tushunmadim. Menga «soat necha?», «5 plyus 7 necha?», «hazil ayt» yoki «motivatsiya ayt» deb yozib ko‘ring.",
        "fallback"
    )

    private fun pickIndex(size: Int, last: Int): Int {
        if (size <= 1) return 0
        var idx = random.nextInt(size)
        if (idx == last) idx = (idx + 1 + random.nextInt(size - 1)) % size
        return idx
    }

    // JOKES / FACTS / STORIES / POEMS / MOTIVATIONS ---------------------------

    private val JOKES = listOf(
        "— Quyoncha, nega sabzi yeyishni bunchalik yaxshi ko‘rasan?\n— Chunki u menga ko‘zlarim yaxshi ko‘rishini eslatadi!",
        "Ustoz quyonchadan so‘radi:\n— Bir kunda 24 soat bor, nega sen faqat 23 tasini o‘ynaysan?\n— Qolgan bir soatni uxlashga sarflayman-ku!",
        "— Quyoncha, quloqlaring nega bunchalik uzun?\n— Shuning uchun hamma meni gapga quloq soladi deb o‘ylaydi!",
        "Quyoncha kompyuterga o‘tirdi-yu, sichqonchani ko‘rib qochib ketdi.\n— Men sichqonlardan qo‘rqmayman, deb o‘ylagandim, lekin bu boshqa sichqoncha ekan!",
        "— Nega quyonlar hech qachon kechikmaydi?\n— Chunki ular har doim sakrab boradilar!",
        "Kichkina quyoncha maktabda:\n— Ustoz, mening daftarimni it yeb qo‘yibdi!\n— Bolam, bu yerda it yo‘q-ku?\n— Shuning uchun men ertaga yana bitta it olib kelaman!",
        "Quyoncha bankka kirdi. Xodim:\n— Sizga qanday yordam bera olaman?\n— Menga bir oz sabzi qarz bering, ertaga foizi bilan qaytaraman!",
        "Doktor quyonchaga dedi:\n— Har kuni ertalab yugurishingiz kerak.\n— Unda kechasi yugurmaymanmi?\n— Yo‘q, kechasi uxlash kerak!\n— Unda men tushimda yuguraman!",
        "— Quyoncha, matematikadan nechchi baho olding?\n— Uch.\n— Nega uch?\n— Chunki men faqat bitta savolga javob berdim!"
    )

    private val FACTS = listOf(
        "Asalarilar raqs orqali bir-biriga gulning qayerdaligini va yo‘nalishini aytadi.",
        "Yorug‘lik bir sekundda taxminan uch yuz ming kilometr yo‘l bosadi.",
        "Muhammad al-Xorazmiy jahon algebra fanining asoschisi hisoblanadi.",
        "Quyonlar deyarli uch yuz oltmish daraja ko‘ra oladi — orqa tomonlarini ham sezadi.",
        "Venera — Quyosh tizimidagi eng issiq sayyora, harorat u yerda to‘rt yuz yetmish darajaga yetadi.",
        "Sakkizoyoqlarning yuragi boshida joylashgan.",
        "Muz oddiy suvdan yengil, shuning uchun u suvda suzadi.",
        "Kartoshkani birinchi bo‘lib Janubiy Amerikadagi inkalar yetishtirgan."
    )

    private val STORIES = listOf(
        "Kichkina oq quyoncha ertalab uyg‘onib, bog‘da bitta sabzi topibdi. Lekin u sabzini yolg‘iz o‘zi yemasdan, do‘sti tipratikanga bo‘lishib beribdi. Shunda u bilibdi: bo‘lishilgan quvonch ikki barobar shirin bo‘ladi!",
        "Bir bor ekan, bir yo‘q ekan, Kumush ismli quyoncha yashar ekan. U har kuni bitta yangi so‘z o‘rganishni odat qilib olibdi. Bir yil o‘tib, u butun o‘rmondagi eng bilimdon quyonchaga aylanibdi.",
        "Oq quyoncha bulutlarga qarab orzu qilar ekan. Bir kuni u do‘stlari bilan birgalikda katta va iliq uy qurishga qaror qilibdi. Mehnat bilan qurilgan uy esa ularni butun qish bo‘yi isitib turibdi."
    )

    private val POEMS = listOf(
        "Quyoncha, quyoncha, quloqlari uzun,\nSakrab yurar bog‘larda, ko‘zlari yulduz.\nSabzi deydi, do‘st tutar, quvnab kuladi,\nYaxshi so‘zlar aytgani har doim shoshiladi.",
        "Quyoncha ketdi bog‘ga,\nSabzi termoqga.\nSavatini to‘ldirdi,\nDo‘stlariga ulashdi."
    )

    private val MOTIVATIONS = listOf(
        "Bilasanmi, eng uzun yo‘l ham bitta qadamdan boshlanadi. Bugun o‘zingiz uchun kichkina bir yaxshilik qiling — ertaga u katta natijaga aylanadi!",
        "Siz hozir qanchalik charchagan bo‘lsangiz ham, bugungi harakatingiz ertangi muvaffaqiyatingizning poydevoridir. Men sizga ishonaman!",
        "Har bir xatolik — yangi narsa o‘rganish imkoniyati. Quyonchalar ham sakrashdan oldin bir-ikki marta yiqilib ko‘rishadi. Davom eting!",
        "Bugun bitta kichik maqsad qo‘ying va uni albatta bajaring. Kichik g‘aloyalar katta ishonchni tug‘diradi!",
        "Mehnatingiz va sabringiz albatta o‘z mevasini beradi. Bir oz dam oling, chuqur nafas oling, keyin yana davom etamiz — men shu yerdaman!",
        "Kayfiyat biroz past bo‘lsa, bir stakan suv iching, xonadan tashqariga chiqib bir necha daqiqa yuring. Bugun qilgan har bir harakatingiz uchun o‘zingizni maqtang!"
    )
}
