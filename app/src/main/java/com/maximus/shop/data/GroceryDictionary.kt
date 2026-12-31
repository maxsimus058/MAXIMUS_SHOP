package com.maximus.shop.data

object GroceryDictionary {

    // Offline Russian -> Hebrew dictionary for quick 1-tap lookup in Israeli supermarkets (#17)
    private val ruToHe = listOf(
        "помидор" to "עגבניות (агваниёт)",
        "томат" to "עגבניות (агваниёт)",
        "огур" to "מלפפונים (мелафефоним)",
        "лук" to "בצל (бацаль)",
        "чеснок" to "שום (шум)",
        "карто" to "תפוחי אדמה (тапухей адама)",
        "морков" to "גזר (гезер)",
        "капуст" to "כרוב (крув)",
        "перец" to "פלפל (пильпель)",
        "яблок" to "תפוחים (тапухим)",
        "банан" to "בננות (бананот)",
        "апельсин" to "תפוזים (тапузим)",
        "лимон" to "לימון (лимон)",
        "авокад" to "אבוקדו (авокадо)",
        "гриб" to "פטריות (питриёт)",
        "зелен" to "עשבי תיבול (эсвей тибуль)",
        "укроп" to "שמיר (шамир)",
        "петрушк" to "פטרוזיליה (петрузилия)",
        "салат" to "חסה (хаса)",
        "клубник" to "תותים (тутим)",
        "виноград" to "ענבים (анавим)",
        "кабач" to "קישוא (кишу)",
        "баклаж" to "חציל (хациль)",
        "свекл" to "סלק (селек)",
        "молок" to "חלב (халав)",
        "сыр" to "גבינה (гвина)",
        "творог" to "גבינה לבנה (гвина левана)",
        "коттедж" to "קוטג׳ (коттедж)",
        "сметан" to "שמנת חמוצה (шаменет хамуца)",
        "сливк" to "שמנת מתוקה (шаменет метука)",
        "йогурт" to "יוגורט (йогурт)",
        "кефир" to "כפיר / רוויון (ривьён)",
        "яйц" to "ביצים (бейцим)",
        "яиц" to "ביצים (бейцим)",
        "масло сливоч" to "חמאה (хемъа)",
        "масло" to "שמן (шемен)",
        "хлеб" to "לחם (лехем)",
        "батон" to "לחם לבן (лехем лаван)",
        "булк" to "לחמניות (лахманиёт)",
        "пит" to "פיתות (питот)",
        "хал" to "חלה (хала)",
        "куриц" to "עוף (оф)",
        "грудк" to "חזה עוף (хазе оф)",
        "индейк" to "הודו (ходу)",
        "фарш" to "בשר טחון (басар тахун)",
        "говядин" to "בקר (бакар)",
        "рыб" to "דג (даг)",
        "лосос" to "סלמון (салмон)",
        "тунец" to "טונה (туна)",
        "колбас" to "נקניק (накник)",
        "сосиск" to "נקניקיות (накникиёт)",
        "рис" to "אורז (орез)",
        "макарон" to "פסטה (паста)",
        "спагет" to "ספגטי (спагети)",
        "гречк" to "כוסמת (косемет)",
        "мук" to "קמח (кемах)",
        "сахар" to "סוכר (сукар)",
        "сол" to "מלח (мелах)",
        "чай" to "תה (те)",
        "кофе" to "קפה (кафе)",
        "вод" to "מים (маим)",
        "сок" to "מיץ (миц)",
        "пив" to "בירה (бира)",
        "вин" to "יין (яин)",
        "бумаг" to "נייר טואלט (нияр туалет)",
        "салфетк" to "מגבונים / מפיות (магвоним)",
        "порошок" to "אבקת כביסה (авкат квиса)",
        "мыл" to "סבון (сабон)",
        "шампун" to "שמפו (шампу)",
        "зубн" to "משחת שיניים (мишхат шинаим)",
        "пакет" to "שקיות (сакиёт)",
        "фольг" to "נייר אלומיניום (нияр алюминиум)",
        "хумус" to "חומוס (хумус)",
        "тхин" to "טחינה (тхина)",
        "мед" to "דבש (дваш)",
        "мёд" to "דבש (дваш)",
        "шоколад" to "שוקולד (шоколад)"
    )

    fun translateToHebrew(itemName: String): String? {
        val lower = itemName.lowercase()
        for ((stem, he) in ruToHe) {
            if (lower.contains(stem)) return he
        }
        return null
    }

    // Smart base-word extractor for duplicate/similar item merging (#28)
    // e.g. "2 помидора" and "помидоры" -> both normalize to stem "помидор"
    fun extractQuantityAndName(raw: String): Pair<Int, String> {
        val trimmed = raw.trim()
        val match = Regex("^(\\d{1,2})\\s*(?:шт\\.?|пач\\.?|уп\\.?|бан\\.?|бут\\.?|кг)?\\s+(.+)$", RegexOption.IGNORE_CASE)
            .find(trimmed)
        return if (match != null) {
            val q = match.groupValues[1].toIntOrNull()?.coerceIn(1, 99) ?: 1
            val name = match.groupValues[2].trim().replaceFirstChar {
                if (it.isLowerCase()) it.titlecase() else it.toString()
            }
            q to name
        } else {
            1 to trimmed
        }
    }

    fun similarityKey(itemName: String): String {
        val (_, clean) = extractQuantityAndName(itemName)
        val firstWord = clean.lowercase()
            .replace(Regex("[^a-zа-яёא-ת0-9\\s]"), "")
            .trim()
            .split(Regex("\\s+"))
            .firstOrNull()
            .orEmpty()
        return when {
            firstWord.length >= 6 -> firstWord.take(5)
            firstWord.length >= 4 -> firstWord.take(4)
            else -> firstWord
        }
    }

    // Israeli supermarket detection from OCR text
    private val storePatterns = listOf(
        listOf("shufersal", "supersol", "שופרסל", "deal", "shel") to "Shufersal / שופרסל",
        listOf("rami levy", "ramilevy", "רמי לוי") to "Rami Levy / רמי לוי",
        listOf("osher ad", "osherad", "אושר עד") to "Osher Ad / אושר עד",
        listOf("yohananof", "יוחננוף") to "Yohananof / יוחננוף",
        listOf("victory", "ויקטורי") to "Victory / ויקטורי",
        listOf("keshet", "קשת טעמים") to "Keshet Teamim / קשת טעמים",
        listOf("tiv taam", "tivtaam", "טיב טעם") to "Tiv Taam / טיב טעם",
        listOf("super-pharm", "super pharm", "superpharm", "סופר פארם") to "Super-Pharm / סופר-פארם",
        listOf("am:pm", "ampm") to "AM:PM",
        listOf("mahsani", "מחסני השוק") to "Mahsani HaShuk / מחסני השוק",
        listOf("carrefour", "קרפור") to "Carrefour / קרפור"
    )

    fun detectStoreName(ocrText: String): String {
        val lower = ocrText.lowercase()
        for ((keys, label) in storePatterns) {
            if (keys.any { lower.contains(it) }) return label
        }
        return ""
    }
}
