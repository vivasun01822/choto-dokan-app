package com.chotodokan.app.domain.voice

import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.money.MoneyParseResult
import com.chotodokan.app.domain.money.MoneyParser
import java.text.Normalizer

/**
 * Reads a spoken Bengali number (Milestone 7, ADR-11, risk R2). Plain Kotlin.
 *
 * Accepts:
 * - Bengali or ASCII digits, with grouping commas and up to two decimals: "১২০", "1,200", "১২০.৫০";
 * - number words 0 to 99 with common spoken spellings: "বিশ", "কুড়ি", "পঁচিশ", "তিরিশ", "ষোল";
 * - শো / শ / শত (hundred), হাজার (thousand), লাখ / লক্ষ (lakh), also glued to the number
 *   ("একশো", "দুশো", "বারোশো", "দেড়শো", "তিনহাজার");
 * - দেড় (1½), আড়াই (2½), and সাড়ে (+½), সোয়া (+¼), পৌনে (−¼) before a number:
 *   "সাড়ে তিনশো" = 350, "সোয়া দুইশো" = 225, "পৌনে দুইশো" = 175, "সাড়ে তিন" = 3.50.
 *
 * Results are in hundredths ("সাড়ে তিন" = 350), so a taka amount is directly in paisa.
 * Words must follow the spoken order (lakh, thousand, hundred, units); anything else is not a number.
 */
object BanglaNumberParser {

    /** One piece of a spoken number. */
    sealed interface Piece {
        /** A number, in hundredths. */
        data class Value(val hundredths: Long) : Piece

        /** শো, হাজার or লাখ. [rank] orders them: a later scale must have a lower rank. */
        data class Scale(val units: Long, val rank: Int) : Piece

        /** সাড়ে, সোয়া or পৌনে: changes the whole number that follows by [hundredths]. */
        data class Modifier(val hundredths: Long) : Piece
    }

    /** Reads [text] as one whole number, or null when it is not one. */
    fun parse(text: String): Long? {
        val pieces = ArrayList<Piece>()
        for (word in VoiceText.words(text)) pieces += piecesOf(word) ?: return null
        return combine(pieces)
    }

    /**
     * The pieces of one word, or null when the word is not part of a number. Glued words such as
     * "একশো" give two pieces.
     */
    fun piecesOf(word: String): List<Piece>? {
        if (word.any(BanglaDigits::isAnyDigit)) {
            val parsed = MoneyParser.parse(word) as? MoneyParseResult.Success ?: return null
            return listOf(Piece.Value(parsed.paisa))
        }
        val key = VoiceText.key(word)
        if (key.isEmpty()) return null
        lookup(key)?.let { return listOf(it) }
        for ((suffix, scale) in GLUED_SCALES) {
            if (key.length > suffix.length && key.endsWith(suffix)) {
                val prefix = key.substring(0, key.length - suffix.length)
                val value = (lookup(prefix) as? Piece.Value) ?: GLUED_ONLY[prefix]?.let { Piece.Value(it * 100) }
                if (value != null) return listOf(value, scale)
            }
        }
        return null
    }

    /** Combines the pieces of one number (see the class comment), or null when they are not one. */
    fun combine(pieces: List<Piece>): Long? {
        if (pieces.isEmpty()) return null
        try {
            var total = 0L // finished lakh and thousand parts
            var group = 0L // the hundreds part
            var pending: Long? = null // the last number, not yet multiplied
            var modifier: Long? = null
            var lastRank = Int.MAX_VALUE
            var lastScaleHundredths = Long.MAX_VALUE // what the rest must stay below
            for ((index, piece) in pieces.withIndex()) {
                when (piece) {
                    is Piece.Modifier -> {
                        if (modifier != null || pending != null) return null
                        modifier = piece.hundredths
                    }
                    is Piece.Value -> {
                        if (pending != null) return null
                        var value = piece.hundredths
                        if (modifier != null) {
                            // "সাড়ে" goes with a whole number: "সাড়ে দেড়" is not a number.
                            if (value % 100 != 0L) return null
                            value += modifier
                            if (value <= 0) return null
                            modifier = null
                        }
                        pending = value
                    }
                    is Piece.Scale -> {
                        if (modifier != null || piece.rank >= lastRank) return null
                        val counted: Long? = when {
                            piece.rank == HUNDRED_RANK -> pending
                            pending == null && group == 0L -> null
                            else -> group + (pending ?: 0L)
                        }
                        // "শো" or "হাজার" with no number before it counts as one, but only first.
                        val base = counted ?: (if (index == 0) 100L else return null)
                        val value = Math.multiplyExact(base, piece.units)
                        if (value >= lastScaleHundredths) return null
                        if (piece.rank == HUNDRED_RANK) {
                            group = value
                        } else {
                            total = Math.addExact(total, value)
                            group = 0L
                        }
                        pending = null
                        lastRank = piece.rank
                        lastScaleHundredths = piece.units * 100
                    }
                }
            }
            if (modifier != null) return null
            val tail = group + (pending ?: 0L)
            // After a scale, the rest is smaller than it: "একশো বিশ", not "একশো দেড়শো".
            if (pending != null && lastRank != Int.MAX_VALUE && pending >= lastScaleHundredths) return null
            val result = Math.addExact(total, tail)
            return if (result > MoneyParser.MAX_PAISA) null else result
        } catch (overflow: ArithmeticException) {
            return null
        }
    }

    private fun lookup(key: String): Piece? =
        WORDS[key]?.let { Piece.Value(it * 100) }
            ?: FRACTIONS[key]?.let { Piece.Value(it) }
            ?: SCALES[key]
            ?: MODIFIERS[key]

    private const val HUNDRED_RANK = 1
    private val HUNDRED = Piece.Scale(100, HUNDRED_RANK)
    private val THOUSAND = Piece.Scale(1_000, 2)
    private val LAKH = Piece.Scale(100_000, 3)

    private val SCALES: Map<String, Piece.Scale> = keyed(
        "শো" to HUNDRED, "শ" to HUNDRED, "শত" to HUNDRED, "শতো" to HUNDRED,
        "হাজার" to THOUSAND,
        "লাখ" to LAKH, "লক্ষ" to LAKH,
    )

    /** Longest first, so "শত" is tried before "শ". */
    private val GLUED_SCALES: List<Pair<String, Piece.Scale>> =
        SCALES.entries.sortedByDescending { it.key.length }.map { it.key to it.value }

    private val MODIFIERS: Map<String, Piece.Modifier> = keyed(
        "সাড়ে" to Piece.Modifier(50),
        "সোয়া" to Piece.Modifier(25), "সওয়া" to Piece.Modifier(25),
        "পৌনে" to Piece.Modifier(-25), "পোনে" to Piece.Modifier(-25),
    )

    /** In hundredths. */
    private val FRACTIONS: Map<String, Long> = keyed("দেড়" to 150L, "আড়াই" to 250L)

    /** Short forms that are numbers only when glued to শো or হাজার: "দুশো", "ছশো", "নশো". */
    private val GLUED_ONLY: Map<String, Long> = keyed("দু" to 2L, "ছ" to 6L, "ন" to 9L)

    /** 0 to 99, with the spellings speech recognisers and people commonly use. */
    private val WORDS: Map<String, Long> = buildMap {
        fun put(value: Long, vararg spellings: String) = spellings.forEach { put(VoiceText.key(it), value) }
        put(0, "শূন্য", "শুন্য", "জিরো")
        put(1, "এক")
        put(2, "দুই", "দুয়ে")
        put(3, "তিন")
        put(4, "চার")
        put(5, "পাঁচ")
        put(6, "ছয়", "ছয়")
        put(7, "সাত")
        put(8, "আট")
        put(9, "নয়", "নয়")
        put(10, "দশ")
        put(11, "এগারো", "এগার")
        put(12, "বারো", "বার")
        put(13, "তেরো", "তের")
        put(14, "চৌদ্দ", "চোদ্দ", "চোদ্দো")
        put(15, "পনেরো", "পনের")
        put(16, "ষোলো", "ষোল")
        put(17, "সতেরো", "সতের")
        put(18, "আঠারো", "আঠার")
        put(19, "উনিশ")
        put(20, "বিশ", "কুড়ি", "বিস")
        put(21, "একুশ")
        put(22, "বাইশ")
        put(23, "তেইশ")
        put(24, "চব্বিশ")
        put(25, "পঁচিশ")
        put(26, "ছাব্বিশ")
        put(27, "সাতাশ")
        put(28, "আঠাশ")
        put(29, "ঊনত্রিশ", "উনতিরিশ")
        put(30, "ত্রিশ", "তিরিশ")
        put(31, "একত্রিশ", "একতিরিশ")
        put(32, "বত্রিশ", "বত্তিরিশ")
        put(33, "তেত্রিশ", "তেতিরিশ")
        put(34, "চৌত্রিশ", "চৌতিরিশ")
        put(35, "পঁয়ত্রিশ", "পঁয়তিরিশ")
        put(36, "ছত্রিশ", "ছত্তিরিশ")
        put(37, "সাঁইত্রিশ", "সাঁইতিরিশ")
        put(38, "আটত্রিশ", "আটতিরিশ")
        put(39, "ঊনচল্লিশ")
        put(40, "চল্লিশ")
        put(41, "একচল্লিশ")
        put(42, "বিয়াল্লিশ", "বেয়াল্লিশ")
        put(43, "তেতাল্লিশ")
        put(44, "চুয়াল্লিশ")
        put(45, "পঁয়তাল্লিশ")
        put(46, "ছেচল্লিশ", "ছেচল্লিশ")
        put(47, "সাতচল্লিশ")
        put(48, "আটচল্লিশ")
        put(49, "ঊনপঞ্চাশ")
        put(50, "পঞ্চাশ")
        put(51, "একান্ন")
        put(52, "বাহান্ন", "বায়ান্ন")
        put(53, "তিপ্পান্ন", "তেপ্পান্ন")
        put(54, "চুয়ান্ন")
        put(55, "পঞ্চান্ন")
        put(56, "ছাপ্পান্ন")
        put(57, "সাতান্ন")
        put(58, "আটান্ন")
        put(59, "ঊনষাট")
        put(60, "ষাট")
        put(61, "একষট্টি")
        put(62, "বাষট্টি")
        put(63, "তেষট্টি")
        put(64, "চৌষট্টি")
        put(65, "পঁয়ষট্টি")
        put(66, "ছেষট্টি")
        put(67, "সাতষট্টি")
        put(68, "আটষট্টি")
        put(69, "ঊনসত্তর")
        put(70, "সত্তর")
        put(71, "একাত্তর")
        put(72, "বাহাত্তর", "বায়াত্তর")
        put(73, "তিয়াত্তর", "তেয়াত্তর")
        put(74, "চুয়াত্তর")
        put(75, "পঁচাত্তর")
        put(76, "ছিয়াত্তর")
        put(77, "সাতাত্তর")
        put(78, "আটাত্তর")
        put(79, "ঊনআশি", "উনাশি")
        put(80, "আশি")
        put(81, "একাশি")
        put(82, "বিরাশি")
        put(83, "তিরাশি")
        put(84, "চুরাশি")
        put(85, "পঁচাশি")
        put(86, "ছিয়াশি")
        put(87, "সাতাশি")
        put(88, "অষ্টাশি", "আটাশি")
        put(89, "ঊননব্বই", "উননব্বুই")
        put(90, "নব্বই", "নব্বুই")
        put(91, "একানব্বই")
        put(92, "বিরানব্বই")
        put(93, "তিরানব্বই")
        put(94, "চুরানব্বই")
        put(95, "পঁচানব্বই")
        put(96, "ছিয়ানব্বই")
        put(97, "সাতানব্বই")
        put(98, "আটানব্বই")
        put(99, "নিরানব্বই")
    }

    private fun <T> keyed(vararg pairs: Pair<String, T>): Map<String, T> =
        pairs.associate { (word, value) -> VoiceText.key(word) to value }
}

/** Splitting and comparing recognised text (shared by the voice parsers). */
internal object VoiceText {

    /**
     * A form of [word] for comparing spellings: one Unicode form (so "য়" typed as one or two
     * code points is the same), no chandrabindu (recognisers drop it: "পাঁচ" = "পাচ"),
     * ঊ written as উ, no joiners or apostrophes ("দু'শো" = "দুশো"), lower-case Latin.
     */
    fun key(word: String): String {
        val normal = Normalizer.normalize(word, Normalizer.Form.NFC)
        return buildString(normal.length) {
            for (ch in normal) {
                when (ch) {
                    CHANDRABINDU, ZWJ, ZWNJ, '\'', '’', '‘' -> Unit
                    'ঊ' -> append('উ')
                    else -> append(ch.lowercaseChar())
                }
            }
        }
    }

    /**
     * Splits recognised text into words. Punctuation (also the danda "।") separates words; a
     * point or comma between two digits stays ("১,২০০", "১২০.৫০"); digits and letters written
     * together are split ("১২০টাকা"); "৳" is a word of its own.
     */
    fun words(text: String): List<String> {
        val result = ArrayList<String>()
        val current = StringBuilder()
        fun flush() {
            if (current.isNotEmpty()) result += current.toString()
            current.setLength(0)
        }
        for ((i, ch) in text.withIndex()) {
            val prev = text.getOrNull(i - 1)
            val next = text.getOrNull(i + 1)
            when {
                ch == TAKA_SIGN -> { flush(); result += TAKA_SIGN.toString() }
                (ch == '.' || ch == ',') && prev != null && next != null &&
                    BanglaDigits.isAnyDigit(prev) && BanglaDigits.isAnyDigit(next) -> current.append(ch)
                ch == '\'' || ch == '’' || ch == '‘' -> Unit // "দু'শো"
                ch.isWhitespace() || !(ch.isLetterOrDigit() || isBengaliMark(ch)) -> flush()
                else -> {
                    val last = current.lastOrNull()
                    if (last != null && BanglaDigits.isAnyDigit(last) != BanglaDigits.isAnyDigit(ch) &&
                        last != '.' && last != ','
                    ) {
                        flush()
                    }
                    current.append(ch)
                }
            }
        }
        flush()
        return result
    }

    /** Vowel signs, virama, nukta, chandrabindu and joiners, which are not "letters" to Java. */
    private fun isBengaliMark(ch: Char): Boolean =
        ch in '\u0980'..'\u09FF' || ch == ZWJ || ch == ZWNJ

    const val TAKA_SIGN = '৳'
    private const val CHANDRABINDU = '\u0981'
    private const val ZWJ = '\u200D'
    private const val ZWNJ = '\u200C'
}
