package com.chotodokan.app.domain.voice

/**
 * What was understood from one spoken product (Milestone 7).
 *
 * [name] and [pricePaisa] are null when that part was not heard. [heard] is the recogniser's text
 * the result came from, shown to the user so they can see what was understood.
 */
data class VoiceProduct(val name: String?, val pricePaisa: Long?, val heard: String) {
    val isEmpty: Boolean get() = name == null && pricePaisa == null
}

/**
 * Finds a product name and its sale price in recognised speech, for example
 * "লাল বালতি একশো বিশ টাকা" → "লাল বালতি", ৳১২০ (docs/01-requirements.md module 4). Plain Kotlin.
 *
 * The price:
 * - with "টাকা", "৳", "Tk" or "পয়সা": the last amount next to such a word, also
 *   "একশো বিশ টাকা পঞ্চাশ পয়সা" (= ৳১২০.৫০) and price-first speech ("একশো বিশ টাকা লাল বালতি");
 * - otherwise a number at the end ("লাল বালতি ১২০"). A number at the start or in the middle
 *   without "টাকা" stays in the name ("পাঁচ লিটার বোতল").
 * Numbers are read by [BanglaNumberParser]; the longest run of number words that is one number is taken.
 *
 * The name is the rest, without filler words around it ("দাম", "মাত্র", "করে", "প্রতি পিস",
 * a leading "একটা") and without the possessive before "দাম" ("বালতির দাম" → "বালতি").
 * Nothing here is final: the form shows the result and the user checks it before saving.
 */
object VoiceProductParser {

    /**
     * Parses the recogniser's alternatives (best first). Takes the first one with a name and a
     * price, else the first with a price, else the first one as a name.
     */
    fun parse(alternatives: List<String>): VoiceProduct? {
        val results = alternatives.filter { it.isNotBlank() }.map(::parse)
        return results.firstOrNull { it.name != null && it.pricePaisa != null }
            ?: results.firstOrNull { it.pricePaisa != null }
            ?: results.firstOrNull()
    }

    fun parse(text: String): VoiceProduct {
        val words = VoiceText.words(text).map(::Word)
        val price = findPrice(words)
        val name = cleanName(words, price).ifEmpty { null }
        return VoiceProduct(name = name, pricePaisa = price?.paisa, heard = text.trim())
    }

    // --- price ---

    /** Words [start] until [end] (exclusive) are the price. */
    private data class PriceSpan(val start: Int, val end: Int, val paisa: Long)

    private fun findPrice(words: List<Word>): PriceSpan? {
        // With a money word: the last one that has an amount next to it.
        for (i in words.indices.reversed()) {
            val span = when (words[i].kind) {
                Kind.PAISA -> paisaSpan(words, i)
                Kind.TAKA -> takaSpanBefore(words, i)
                Kind.TAKA_SIGN -> takaSpanAfter(words, i)
                else -> null
            }
            if (span != null) return span
        }
        // Without one: a number at the end, after any trailing filler ("একশো বিশ মাত্র").
        var end = words.size
        while (end > 0 && words[end - 1].key in TRAILING_AFTER_PRICE) end--
        val run = longestNumberEndingAt(words, end) ?: return null
        return PriceSpan(run.first, words.size, run.second)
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
        var best: Pair<Int, Long>? = null
        var end = signIndex + 1
        while (end < words.size && words[end].pieces != null) {
            end++
            numberOf(words, signIndex + 1, end)?.let { best = end to it }
        }
        val (runEnd, value) = best ?: return null
        val end2 = if (runEnd < words.size && words[runEnd].kind == Kind.TAKA) runEnd + 1 else runEnd
        return PriceSpan(signIndex, end2, value)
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

    // --- name ---

    private fun cleanName(words: List<Word>, price: PriceSpan?): String {
        val before = if (price == null) words else words.subList(0, price.start)
        val after = if (price == null) emptyList() else words.subList(price.end, words.size)
        // Price-first speech: "একশো বিশ টাকা দামের লাল বালতি".
        val afterName = after.dropWhile { it.key in TRAILING_FILLERS || it.key in AFTER_PRICE_LEADING || it.kind != Kind.WORD }
        val parts = (trimFillers(before) + trimFillers(afterName)).toMutableList()
        while (parts.isNotEmpty() && parts.first().key in LEADING_FILLERS) parts.removeAt(0)
        return parts.joinToString(" ") { it.text }
    }

    /** Removes filler words at the end of [words] (the side next to the price), and possessives. */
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

    /** Words for "price"; the word before them may carry a possessive ("বালতির দাম"). */
    private val PRICE_WORDS = keys("দাম", "দামে", "দামটা", "মূল্য", "মূল্যে")

    private val PER = keys("প্রতি", "প্রতিটা", "প্রতিটি")
    private val UNITS = keys("পিস", "পিছ", "ডজন", "সেট", "জোড়া", "জোড়া", "কেজি")

    private val TRAILING_FILLERS: Set<String> = PRICE_WORDS + PER + keys(
        "হলো", "হল", "হবে", "হচ্ছে", "বিক্রি", "বিক্রয়", "পিস", "পিছ", "করে", "মাত্র",
        "শুধু", "এর", "ও", "আর", "is", "price",
    )

    /** Allowed after a price at the end without a money word: "লাল বালতি একশো বিশ মাত্র". */
    private val TRAILING_AFTER_PRICE = keys("মাত্র", "করে")

    /** Words that link a price said first to the name after it. */
    private val AFTER_PRICE_LEADING = keys("দামের", "দামি", "দামী", "এর")

    private val LEADING_FILLERS = keys("একটা", "একটি", "নাম", "পণ্যের", "পণ্য")

    private val POSSESSIVE_AFTER_VOWEL = listOf("ির", "ীর", "ুর", "ূর")
}
