package com.chotodokan.app.domain.voice

/**
 * What was understood from one spoken product (Milestone 7).
 *
 * A field is null when that part was not heard: [name], the sale price [pricePaisa], the cost
 * price [costPaisa] and the [unit] (one of `ProductUnits.ALL`). [heard] is the recogniser's text
 * the result came from, shown to the user so they can see what was understood.
 */
data class VoiceProduct(
    val name: String?,
    val pricePaisa: Long?,
    val costPaisa: Long? = null,
    val unit: String? = null,
    val heard: String,
) {
    val isEmpty: Boolean get() = name == null && pricePaisa == null && costPaisa == null && unit == null
}

/**
 * Finds a product's name, sale price, cost price and unit in recognised speech, for example
 * "লাল বালতি একশো বিশ টাকা, কেনা নব্বই টাকা, প্রতি পিস" → "লাল বালতি", sale ৳১২০, cost ৳৯০, পিস
 * (docs/01-requirements.md module 4, decision A13). Plain Kotlin.
 *
 * Amounts:
 * - with "টাকা", "৳", "Tk" or "পয়সা": every amount next to such a word, also
 *   "একশো বিশ টাকা পঞ্চাশ পয়সা" (= ৳১২০.৫০) and price-first speech ("একশো বিশ টাকা লাল বালতি");
 * - right after a word that says which price it is ("কেনা নব্বই", "বিক্রি একশো বিশ");
 * - otherwise a number at the end ("লাল বালতি ১২০"). A number at the start or in the middle
 *   without "টাকা" stays in the name ("পাঁচ লিটার বোতল").
 * Numbers are read by [BanglaNumberParser]; the longest run of number words that is one number is taken.
 *
 * Which price: an amount after "কেনা", "কেনার দাম", "ক্রয়মূল্য" or "খরচ", or followed by
 * "টাকায় কেনা" / "দিয়ে কিনেছি", is the cost price; after "বিক্রি", "বিক্রির দাম" or "বেচা", or
 * followed by "টাকায় বিক্রি", the sale price. The first amount that says neither is the sale
 * price. Nothing else is guessed: a second plain amount fills nothing.
 *
 * The unit (পিস, ডজন, সেট, জোড়া, কেজি): with "প্রতি" ("প্রতি কেজি", "কেজি প্রতি"), after "একক",
 * or right next to an amount ("ষাট টাকা কেজি", "এক কেজি ষাট টাকা"). Elsewhere a unit word stays
 * in the name ("পাঁচ কেজি চালের বস্তা").
 *
 * The name is the rest, without filler words around it ("দাম", "মাত্র", "করে", "কেনা", a leading
 * "একটা") and without the possessive before "দাম" ("বালতির দাম" → "বালতি").
 * Nothing here is final: the form shows the result and the user checks it before saving.
 */
object VoiceProductParser {

    /**
     * Parses the recogniser's alternatives (best first). Takes the first one with a name and a
     * price, else the first with a price, else the first with anything, else the first.
     */
    fun parse(alternatives: List<String>): VoiceProduct? {
        val results = alternatives.filter { it.isNotBlank() }.map(::parse)
        return results.firstOrNull { it.name != null && it.hasPrice }
            ?: results.firstOrNull { it.hasPrice }
            ?: results.firstOrNull { !it.isEmpty }
            ?: results.firstOrNull()
    }

    private val VoiceProduct.hasPrice get() = pricePaisa != null || costPaisa != null

    fun parse(text: String): VoiceProduct {
        val words = VoiceText.words(text).map(::Word)
        val spans = findAmounts(words)
        val sale = spans.firstOrNull { it.role == Role.SALE } ?: spans.firstOrNull { it.role == Role.NONE }
        val cost = spans.firstOrNull { it.role == Role.COST }
        val unit = findUnit(words, spans)
        val name = cleanName(words, spans, unit?.indices.orEmpty()).ifEmpty { null }
        return VoiceProduct(
            name = name,
            pricePaisa = sale?.paisa,
            costPaisa = cost?.paisa,
            unit = unit?.unit,
            heard = text.trim(),
        )
    }

    // --- amounts ---

    private enum class Role { NONE, SALE, COST }

    /** Words [start] until [end] (exclusive) are one amount. */
    private data class PriceSpan(val start: Int, val end: Int, val paisa: Long, val role: Role = Role.NONE)

    private fun findAmounts(words: List<Word>): List<PriceSpan> {
        val spans = ArrayList<PriceSpan>()
        fun free(span: PriceSpan) = spans.none { span.start < it.end && it.start < span.end }

        // With a money word, from the end (so "X টাকা Y পয়সা" is taken as one amount).
        var i = words.size - 1
        while (i >= 0) {
            val span = when (words[i].kind) {
                Kind.PAISA -> paisaSpan(words, i)
                Kind.TAKA -> takaSpanBefore(words, i)
                Kind.TAKA_SIGN -> takaSpanAfter(words, i)
                else -> null
            }
            if (span != null && free(span)) {
                spans += span
                i = span.start - 1
            } else {
                i--
            }
        }
        // A plain number right after a word that names the price: "কেনা নব্বই".
        for (cue in words.indices) {
            if (words[cue].key !in COST_BEFORE && words[cue].key !in SALE_BEFORE) continue
            var start = cue + 1
            while (start < words.size && words[start].key in CUE_LINKS) start++
            val span = numberSpanAt(words, start) ?: continue
            if (free(span)) spans += span
        }
        // Nothing yet: a number at the end, after any trailing filler ("একশো বিশ মাত্র").
        if (spans.isEmpty()) {
            var end = words.size
            while (end > 0 && words[end - 1].key in TRAILING_AFTER_PRICE) end--
            longestNumberEndingAt(words, end)?.let { (start, value) -> spans += PriceSpan(start, words.size, value) }
        }
        spans.sortBy { it.start }
        return withRoles(words, spans)
    }

    /** Gives each amount its role from the word before it ("কেনা দাম …"), else the word after it. */
    private fun withRoles(words: List<Word>, spans: List<PriceSpan>): List<PriceSpan> {
        val before = ArrayList<Role>()

        // A price word right after "… টাকায়" or "… দিয়ে" belongs to that amount, unless that
        // amount already has its own: "নব্বই টাকায় কেনা, একশো বিশ টাকায় বিক্রি", but
        // "বিক্রি একশো বিশ টাকায়, কেনা নব্বই".
        fun attachesBack(cue: Int): Boolean {
            var j = cue - 1
            var linked = false
            while (j >= 0 && words[j].key in AFTER_LINKS) { j--; linked = true }
            val previous = spans.indexOfFirst { it.end == j + 1 }
            if (j < 0 || previous < 0 || before.getOrNull(previous) != Role.NONE) return false
            return linked || words[j].key in TAKA_AT
        }

        val cueUsedBefore = HashSet<Int>()
        for (span in spans) before += run {
            var k = span.start - 1
            while (k >= 0 && words[k].key in CUE_LINKS) k--
            val role = when {
                k < 0 || attachesBack(k) -> Role.NONE
                words[k].key in COST_BEFORE -> Role.COST
                words[k].key in SALE_BEFORE -> Role.SALE
                else -> Role.NONE
            }
            if (role != Role.NONE) cueUsedBefore += k
            role
        }
        return spans.mapIndexed { index, span ->
            if (before[index] != Role.NONE) return@mapIndexed span.copy(role = before[index])
            var k = span.end
            while (k < words.size && words[k].key in AFTER_LINKS) k++
            val role = when {
                k >= words.size || k in cueUsedBefore -> Role.NONE
                words[k].key in COST_AFTER -> Role.COST
                words[k].key in SALE_AFTER -> Role.SALE
                else -> Role.NONE
            }
            span.copy(role = role)
        }
    }

    /** "… [X টাকা] Y পয়সা". */
    private fun paisaSpan(words: List<Word>, paisaIndex: Int): PriceSpan? {
        val run = longestNumberEndingAt(words, paisaIndex) ?: return null
        if (run.second % 100 != 0L || run.second / 100 >= 100) return null
        val paisa = run.second / 100
        val takaIndex = run.first - 1
        if (takaIndex >= 0 && words[takaIndex].kind == Kind.TAKA) {
            val taka = takaSpanBefore(words, takaIndex)
            if (taka != null) return PriceSpan(taka.start, paisaIndex + 1, taka.paisa + paisa)
        }
        return PriceSpan(run.first, paisaIndex + 1, paisa)
    }

    /** "… X টাকা" (also "৳ X টাকা"). */
    private fun takaSpanBefore(words: List<Word>, takaIndex: Int): PriceSpan? {
        val run = longestNumberEndingAt(words, takaIndex) ?: return null
        val start = if (run.first > 0 && words[run.first - 1].kind == Kind.TAKA_SIGN) run.first - 1 else run.first
        return PriceSpan(start, takaIndex + 1, run.second)
    }

    /** "৳ X …". */
    private fun takaSpanAfter(words: List<Word>, signIndex: Int): PriceSpan? {
        val span = numberSpanAt(words, signIndex + 1) ?: return null
        return span.copy(start = signIndex)
    }

    /** The longest number starting at [start], with a "টাকা" after it if there is one. */
    private fun numberSpanAt(words: List<Word>, start: Int): PriceSpan? {
        var best: Pair<Int, Long>? = null
        var end = start
        while (end < words.size && words[end].pieces != null) {
            end++
            numberOf(words, start, end)?.let { best = end to it }
        }
        val (runEnd, value) = best ?: return null
        val spanEnd = if (runEnd < words.size && words[runEnd].kind == Kind.TAKA) runEnd + 1 else runEnd
        return PriceSpan(start, spanEnd, value)
    }

    /** The longest run of words ending just before [end] that is one number: its start and value. */
    private fun longestNumberEndingAt(words: List<Word>, end: Int): Pair<Int, Long>? {
        var first = end
        while (first > 0 && words[first - 1].pieces != null) first--
        for (start in first until end) {
            numberOf(words, start, end)?.let { return start to it }
        }
        return null
    }

    private fun numberOf(words: List<Word>, start: Int, end: Int): Long? {
        if (start >= end) return null
        return BanglaNumberParser.combine(words.subList(start, end).flatMap { it.pieces!! })
    }

    // --- unit ---

    private data class UnitFound(val unit: String, val indices: Set<Int>)

    private fun findUnit(words: List<Word>, spans: List<PriceSpan>): UnitFound? {
        fun inSpan(i: Int) = spans.any { i >= it.start && i < it.end }
        for (i in words.indices) {
            val unit = UNITS[words[i].key] ?: continue
            if (inSpan(i)) continue
            val prev = words.getOrNull(i - 1)
            val next = words.getOrNull(i + 1)
            when {
                prev?.key in PER -> return UnitFound(unit, setOf(i - 1, i))
                next?.key in PER -> return UnitFound(unit, setOf(i, i + 1))
                prev?.key in UNIT_CUES -> return UnitFound(unit, setOf(i - 1, i))
            }
            // Right next to an amount: "ষাট টাকা কেজি", "কেজি ষাট টাকা", "এক কেজি ষাট টাকা".
            // A number other than one before it is a quantity in the name ("পাঁচ কেজি").
            val numberBefore = prev != null && !inSpan(i - 1) && prev.pieces != null
            if (numberBefore && numberOf(words, i - 1, i) != 100L) continue
            val first = if (numberBefore) i - 1 else i
            if (spans.any { it.end == first || it.start == i + 1 }) {
                return UnitFound(unit, (first..i).toSet())
            }
        }
        return null
    }

    // --- name ---

    private fun cleanName(words: List<Word>, spans: List<PriceSpan>, unitWords: Set<Int>): String {
        // The words between the amounts, without the unit words.
        val segments = ArrayList<List<Word>>()
        var from = 0
        for (span in spans + PriceSpan(words.size, words.size, 0)) {
            segments += (from until span.start).filter { it !in unitWords }.map { words[it] }
            from = span.end
        }
        val parts = ArrayList<Word>()
        segments.forEachIndexed { index, segment ->
            // After an amount: "একশো বিশ টাকা দামের লাল বালতি", "… নব্বই টাকায় কেনা".
            val trimmed = if (index == 0) segment else segment.dropWhile { it.isLeadingFiller() }
            parts += trimFillers(trimmed)
        }
        while (parts.isNotEmpty() && parts.first().key in LEADING_FILLERS) parts.removeAt(0)
        return parts.joinToString(" ") { it.text }
    }

    private fun Word.isLeadingFiller() =
        key in TRAILING_FILLERS || key in AFTER_PRICE_LEADING || key in AFTER_LINKS || kind != Kind.WORD

    /** Removes filler words at the end of [words] (the side next to an amount), and possessives. */
    private fun trimFillers(words: List<Word>): List<Word> {
        val result = words.toMutableList()
        var droppedPriceWord = false
        while (result.isNotEmpty()) {
            val last = result.last()
            val afterPer = result.size >= 2 && result[result.size - 2].key in PER
            when {
                last.key in TRAILING_FILLERS || last.kind != Kind.WORD -> {
                    if (last.key in PRICE_WORDS) droppedPriceWord = true
                    result.removeAt(result.size - 1)
                }
                afterPer && last.key in UNITS -> result.removeAt(result.size - 1) // "প্রতি কেজি"
                else -> break
            }
        }
        if (droppedPriceWord && result.isNotEmpty()) {
            result[result.size - 1] = result.last().withoutPossessive()
        }
        return result
    }

    private enum class Kind { WORD, TAKA, TAKA_SIGN, PAISA }

    private class Word(val text: String) {
        val key: String = VoiceText.key(text)
        val kind: Kind = when (key) {
            in TAKA_WORDS -> Kind.TAKA
            VoiceText.TAKA_SIGN.toString() -> Kind.TAKA_SIGN
            in PAISA_WORDS -> Kind.PAISA
            else -> Kind.WORD
        }

        /** Null when the word is not part of a number. */
        val pieces: List<BanglaNumberParser.Piece>? = if (kind == Kind.WORD) BanglaNumberParser.piecesOf(text) else null

        /** "বালতির" → "বালতি", "কাপের" → "কাপ". Only used before "দাম". */
        fun withoutPossessive(): Word {
            val stripped = when {
                text.endsWith("ের") && text.length > 2 -> text.dropLast(2)
                POSSESSIVE_AFTER_VOWEL.any { text.endsWith(it) } && text.length > 2 -> text.dropLast(1)
                else -> text
            }
            return Word(stripped)
        }
    }

    private fun keys(vararg words: String): Set<String> = words.map(VoiceText::key).toSet()

    private val TAKA_WORDS = keys("টাকা", "টাকার", "টাকায়", "টাকাই", "tk", "taka")
    private val PAISA_WORDS = keys("পয়সা", "পয়সার", "পইসা")

    /** "… টাকায়": a price word after it belongs to this amount ("নব্বই টাকায় কেনা"). */
    private val TAKA_AT = keys("টাকায়")

    /** Words for "price"; the word before them may carry a possessive ("বালতির দাম"). */
    private val PRICE_WORDS = keys("দাম", "দামে", "দামটা", "মূল্য", "মূল্যে")

    /** Before an amount: it is the cost price ("কেনা দাম নব্বই টাকা"). */
    private val COST_BEFORE = keys(
        "কেনা", "কেনার", "কেনাদাম", "ক্রয়", "ক্রয়ের", "ক্রয়মূল্য", "খরচ", "কিনেছি", "কিনলাম",
    )

    /** Before an amount: it is the sale price ("বিক্রি একশো বিশ টাকা"). */
    private val SALE_BEFORE = keys("বিক্রি", "বিক্রির", "বিক্রয়", "বিক্রয়ের", "বিক্রয়মূল্য", "বেচা", "বেচার", "বেচি")

    /** After an amount: "নব্বই টাকায় কেনা", "নব্বই টাকা দিয়ে কিনেছি". */
    private val COST_AFTER = keys("কেনা", "কিনেছি", "কিনলাম", "ক্রয়")

    /** After an amount: "একশো বিশ টাকায় বিক্রি", "একশো বিশ টাকায় বেচি". */
    private val SALE_AFTER = keys("বিক্রি", "বিক্রয়", "বেচি", "বেচব", "বেচবো", "বেচা")

    /** Words between a price word and its amount: "কেনা দাম হলো নব্বই". */
    private val CUE_LINKS: Set<String> = PRICE_WORDS + keys("হলো", "হল", "হবে", "হচ্ছে", "ছিল", "ছিলো", "পড়েছে", "পড়ছে")

    /** Words between an amount and the price word after it: "নব্বই টাকা দিয়ে কিনেছি". */
    private val AFTER_LINKS = keys("দিয়ে", "দিয়া", "করে")

    private val PER = keys("প্রতি", "প্রতিটা", "প্রতিটি")

    /** Spoken unit words and the unit they mean (`ProductUnits.ALL`). */
    private val UNITS: Map<String, String> = buildMap {
        for (w in listOf("পিস", "পিছ", "পিচ", "piece", "pcs")) put(VoiceText.key(w), "পিস")
        for (w in listOf("ডজন", "dozen")) put(VoiceText.key(w), "ডজন")
        for (w in listOf("সেট", "set")) put(VoiceText.key(w), "সেট")
        for (w in listOf("জোড়া", "জোড়া", "জোরা", "pair")) put(VoiceText.key(w), "জোড়া")
        for (w in listOf("কেজি", "কিলো", "কিলোগ্রাম", "kg")) put(VoiceText.key(w), "কেজি")
    }

    /** Before a unit: "একক কেজি". */
    private val UNIT_CUES = keys("একক", "ইউনিট", "unit")

    private val TRAILING_FILLERS: Set<String> = PRICE_WORDS + PER + COST_BEFORE + SALE_BEFORE + COST_AFTER +
        SALE_AFTER + UNIT_CUES + keys(
            "হলো", "হল", "হবে", "হচ্ছে", "ছিল", "ছিলো", "পিস", "পিছ", "করে", "মাত্র",
            "শুধু", "এর", "ও", "আর", "দিয়ে", "is", "price",
        )

    /** Allowed after a price at the end without a money word: "লাল বালতি একশো বিশ মাত্র". */
    private val TRAILING_AFTER_PRICE = keys("মাত্র", "করে")

    /** Words that link a price said first to the name after it. */
    private val AFTER_PRICE_LEADING = keys("দামের", "দামি", "দামী", "এর")

    private val LEADING_FILLERS = keys("একটা", "একটি", "নাম", "পণ্যের", "পণ্য")

    private val POSSESSIVE_AFTER_VOWEL = listOf("ির", "ীর", "ুর", "ূর")
}
