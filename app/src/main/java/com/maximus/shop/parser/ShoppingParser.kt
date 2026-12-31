package com.maximus.shop.parser

import com.maximus.shop.model.Aisle

object ShoppingParser {

    private val defaultTriggers = listOf(
        // Russian
        "купи", "купить", "возьми", "взять", "надо", "нужно", "забери", "забрать",
        "докупи", "захвати", "список", "магазин", "супер", "продукты", "добавь",
        "принеси", "ещё", "еще", "не забудь", "пожалуйста купи",
        // Hebrew
        "תקנה", "לקנות", "תביא", "צריך", "רשימה", "סופר", "עוד", "אל תשכח"
    )

    private val leadingNoisePatterns = listOf(
        Regex("^(привет|зай|зайка|милый|любимый|солнце|дорогой|пожалуйста|плиз|если успеешь|если будешь в магазине|заедь в магазин|зайди в магазин|в магазине|в супере|список покупок|список|надо купить|нужно купить|купи пожалуйста|купи|возьми пожалуйста|возьми|захвати|докупи|забери|принеси|надо|нужно|ещё|еще|и ещё|и еще|добавь|не забудь|תקנה|לקנות|תביא|צריך|רשימה|עוד)[,:!\\-\\s]+", RegexOption.IGNORE_CASE)
    )

    private val ignorePhrases = setOf(
        "привет", "ок", "окей", "хорошо", "спасибо", "люблю", "целую",
        "да", "нет", "пока", "жду", "ладно", "поняла", "понял", "супер",
        "תודה", "בסדר", "אוקיי", "שלום"
    )

    @Volatile
    var extraTriggers: List<String> = emptyList()
    @Volatile
    var extraStopWords: List<String> = emptyList()
    @Volatile
    var extraAisleKeywords: Map<Aisle, List<String>> = emptyMap()

    fun applyRemoteRules(
        triggers: List<String>,
        stopWords: List<String>,
        aisleKeywords: Map<Aisle, List<String>>
    ) {
        extraTriggers = triggers.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        extraStopWords = stopWords.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        extraAisleKeywords = aisleKeywords.mapValues { (_, list) ->
            list.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        }
    }

    fun normalizeContact(name: String): String {
        val sb = StringBuilder()
        for (ch in name.lowercase()) {
            if (ch.isLetterOrDigit() || ch == ' ') {
                sb.append(ch)
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    fun matchesTrustedContact(sender: String, trustedContacts: List<String>): Boolean {
        val normSender = normalizeContact(sender)
        if (normSender.isBlank()) return false
        return trustedContacts.any { contact ->
            val normContact = normalizeContact(contact)
            normContact.isNotBlank() && (
                normSender == normContact ||
                    normSender.contains(normContact) ||
                    normContact.contains(normSender)
            )
        }
    }

    fun isLikelyShoppingMessage(rawText: String): Boolean {
        val text = rawText.trim()
        if (text.length < 2 || text.length > 1500) return false
        val lower = text.lowercase()

        val allTriggers = defaultTriggers + extraTriggers
        if (allTriggers.any { lower.contains(it) }) return true

        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size >= 2 && lines.all { it.length <= 60 }) return true

        val commaParts = text.split(",", ";").map { it.trim() }.filter { it.isNotEmpty() }
        if (commaParts.size >= 3 && commaParts.all { it.length <= 45 }) return true

        return false
    }

    fun parseItems(rawText: String, requireHeuristic: Boolean): List<String> {
        val cleanedText = rawText.trim()
        if (cleanedText.isBlank()) return emptyList()
        if (requireHeuristic && !isLikelyShoppingMessage(cleanedText)) return emptyList()

        val rawChunks = mutableListOf<String>()
        val lines = cleanedText.lines()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val parts = trimmed.split(Regex("[,;\\n]+"))
            for (p in parts) {
                rawChunks.add(p)
            }
        }

        val expanded = mutableListOf<String>()
        for (chunk in rawChunks) {
            val stripped = stripLeadingNoise(chunk)
            if (stripped.isBlank()) continue
            val andParts = stripped.split(Regex("\\s+и\\s+", RegexOption.IGNORE_CASE))
            if (andParts.size in 2..3 && andParts.all { it.trim().length in 2..28 }) {
                expanded.addAll(andParts)
            } else {
                expanded.add(stripped)
            }
        }

        val result = linkedSetOf<String>()
        for (candidate in expanded) {
            val item = cleanItemText(candidate)
            if (item.length < 2) continue
            val lower = item.lowercase()
            if (lower in ignorePhrases) continue
            if (requireHeuristic && extraStopWords.any { lower.contains(it) }) continue
            result.add(item)
        }
        return result.toList()
    }

    private fun stripLeadingNoise(input: String): String {
        var s = input.trim()
            .replace(Regex("^(?:\\d+[.)]\\s*|[\\-•*▪▫✅☑️✔️]+\\s*)+"), "")
            .trim()
        var prev: String
        var guard = 0
        do {
            prev = s
            for (pattern in leadingNoisePatterns) {
                s = pattern.replaceFirst(s, "").trim()
            }
            guard++
        } while (s != prev && guard < 5)
        return s
    }

    private fun cleanItemText(input: String): String {
        val s = stripLeadingNoise(input)
            .replace(Regex("[.!?]+$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (s.isEmpty()) return ""
        return s.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }

    fun detectAisle(itemName: String): Aisle {
        val s = itemName.lowercase()

        // Check OTA remote aisle keywords first
        for ((aisle, keywords) in extraAisleKeywords) {
            if (keywords.any { s.contains(it) }) return aisle
        }

        return when {
            containsAny(
                s,
                "помидор", "томат", "огур", "лук", "чеснок", "карто", "морков", "капуст",
                "перец", "яблок", "банан", "апельсин", "лимон", "виноград", "груш", "ягод",
                "клубник", "зелен", "укроп", "петрушк", "кинз", "салат", "авокад", "кабач",
                "баклаж", "свекл", "гриб", "шампиньон", "арбуз", "дын", "манго", "киви",
                "עגבנ", "מלפפ", "בצל", "שום", "תפוח", "בננ", "גזר", "כרוב", "פלפל", "חסה", "אבוקדו"
            ) -> Aisle.PRODUCE

            containsAny(
                s,
                "молок", "сыр", "творог", "сметан", "йогурт", "кефир", "сливк", "масло сливоч",
                "яйц", "яиц", "коттедж", "ряженк", "маргарин", "брынз", "моцарелл", "пармезан",
                "חלב", "גבינ", "ביצ", "קוטג", "יוגורט", "שמנת", "חמאה"
            ) -> Aisle.DAIRY

            containsAny(
                s,
                "куриц", "курин", "индейк", "фарш", "мяс", "говядин", "свинин", "рыб", "лосос",
                "семг", "тунец", "колбас", "сосиск", "ветчин", "бекон", "стейк", "филе",
                "крылышк", "бедр", "креветк", "икра",
                "עוף", "בשר", "דג", "סלמון", "נקניק", "הודו"
            ) -> Aisle.MEAT

            containsAny(
                s,
                "хлеб", "батон", "булк", "булоч", "пит", "лаваш", "багет", "торт", "печень",
                "круассан", "пирог", "вафл", "пряник", "сушк", "сухар", "хал",
                "לחם", "פית", "חלה", "לחמנ", "עוג"
            ) -> Aisle.BAKERY

            containsAny(
                s,
                "макарон", "спагет", "паст", "рис", "гречк", "овсян", "круп", "мук", "сахар",
                "сол", "масло подсолн", "масло оливк", "оливков", "чай", "кофе", "какао",
                "консерв", "горошек", "кукуруз", "фасол", "соус", "кетчуп", "майонез",
                "горчиц", "специ", "приправ", "шоколад", "конфет", "орех", "семечк", "мед", "мёд",
                "варень", "хлопь", "чипс", "хумус", "тхин",
                "אורז", "פסטה", "סוכר", "מלח", "קמח", "שמן", "תה", "קפה", "חומוס", "טחינה"
            ) -> Aisle.GROCERY

            containsAny(
                s,
                "вод", "сок", "кол", "пепси", "спрайт", "фанта", "газиров", "пив", "вин",
                "энергетик", "квас", "лимонад", "компот", "минералк",
                "מים", "מיץ", "קולה", "בירה", "יין"
            ) -> Aisle.DRINKS

            containsAny(
                s,
                "порошок", "мыл", "шампун", "гель", "бумаг", "туалетн", "салфетк", "губк",
                "пакет", "мешк", "зубн", "щетк", "щётк", "фейри", "средств", "чистящ",
                "отбеливат", "кондиционер для белья", "памперс", "подгузник", "фольг", "пленк",
                "батарейк", "лампочк", "корм", "наполнител",
                "נייר", "סבון", "שמפו", "מגבונ", "שקיות", "משחת שיניים"
            ) -> Aisle.HOME

            else -> Aisle.OTHER
        }
    }

    private fun containsAny(text: String, vararg keys: String): Boolean {
        return keys.any { text.contains(it) }
    }
}
