package com.chotodokan.app.domain.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Spoken numbers (Milestone 7, risk R2). Values are in hundredths: 120 = 12_000. */
class BanglaNumberParserTest {

    private fun check(cases: List<Pair<String, Long?>>) {
        val failures = cases.mapNotNull { (text, expected) ->
            val actual = BanglaNumberParser.parse(text)
            if (actual == expected) null else "\"$text\": expected $expected, got $actual"
        }
        assertEquals(failures.joinToString("\n"), 0, failures.size)
    }

    private fun taka(value: Long) = value * 100

    @Test
    fun digits() = check(
        listOf(
            "১২০" to taka(120),
            "120" to taka(120),
            "১,২০০" to taka(1_200),
            "1,20,000" to taka(120_000),
            "১২০.৫০" to 12_050L,
            "০" to 0L,
            "১২০.৫৫৫" to null,
        ),
    )

    @Test
    fun wordsUpToNinetyNine() = check(
        listOf(
            "শূন্য" to 0L,
            "এক" to taka(1),
            "দুই" to taka(2),
            "পাঁচ" to taka(5),
            "পাচ" to taka(5), // no chandrabindu
            "ছয়" to taka(6),
            "নয়" to taka(9),
            "দশ" to taka(10),
            "এগারো" to taka(11),
            "ষোল" to taka(16),
            "উনিশ" to taka(19),
            "বিশ" to taka(20),
            "কুড়ি" to taka(20),
            "পঁচিশ" to taka(25),
            "ঊনত্রিশ" to taka(29),
            "উনত্রিশ" to taka(29),
            "তিরিশ" to taka(30),
            "পঁয়ত্রিশ" to taka(35),
            "চল্লিশ" to taka(40),
            "পঞ্চাশ" to taka(50),
            "বাহান্ন" to taka(52),
            "ষাট" to taka(60),
            "পঁয়ষট্টি" to taka(65),
            "সত্তর" to taka(70),
            "পঁচাত্তর" to taka(75),
            "আশি" to taka(80),
            "অষ্টাশি" to taka(88),
            "নব্বই" to taka(90),
            "নিরানব্বই" to taka(99),
        ),
    )

    @Test
    fun everyNumberFromZeroToNinetyNine_hasAWord() {
        val words = listOf(
            "শূন্য", "এক", "দুই", "তিন", "চার", "পাঁচ", "ছয়", "সাত", "আট", "নয়",
            "দশ", "এগারো", "বারো", "তেরো", "চৌদ্দ", "পনেরো", "ষোলো", "সতেরো", "আঠারো", "উনিশ",
            "বিশ", "একুশ", "বাইশ", "তেইশ", "চব্বিশ", "পঁচিশ", "ছাব্বিশ", "সাতাশ", "আঠাশ", "ঊনত্রিশ",
            "ত্রিশ", "একত্রিশ", "বত্রিশ", "তেত্রিশ", "চৌত্রিশ", "পঁয়ত্রিশ", "ছত্রিশ", "সাঁইত্রিশ", "আটত্রিশ", "ঊনচল্লিশ",
            "চল্লিশ", "একচল্লিশ", "বিয়াল্লিশ", "তেতাল্লিশ", "চুয়াল্লিশ", "পঁয়তাল্লিশ", "ছেচল্লিশ", "সাতচল্লিশ", "আটচল্লিশ", "ঊনপঞ্চাশ",
            "পঞ্চাশ", "একান্ন", "বাহান্ন", "তিপ্পান্ন", "চুয়ান্ন", "পঞ্চান্ন", "ছাপ্পান্ন", "সাতান্ন", "আটান্ন", "ঊনষাট",
            "ষাট", "একষট্টি", "বাষট্টি", "তেষট্টি", "চৌষট্টি", "পঁয়ষট্টি", "ছেষট্টি", "সাতষট্টি", "আটষট্টি", "ঊনসত্তর",
            "সত্তর", "একাত্তর", "বাহাত্তর", "তিয়াত্তর", "চুয়াত্তর", "পঁচাত্তর", "ছিয়াত্তর", "সাতাত্তর", "আটাত্তর", "ঊনআশি",
            "আশি", "একাশি", "বিরাশি", "তিরাশি", "চুরাশি", "পঁচাশি", "ছিয়াশি", "সাতাশি", "অষ্টাশি", "ঊননব্বই",
            "নব্বই", "একানব্বই", "বিরানব্বই", "তিরানব্বই", "চুরানব্বই", "পঁচানব্বই", "ছিয়ানব্বই", "সাতানব্বই", "আটানব্বই", "নিরানব্বই",
        )
        check(words.mapIndexed { value, word -> word to taka(value.toLong()) })
    }

    @Test
    fun hundreds() = check(
        listOf(
            "একশো" to taka(100),
            "একশ" to taka(100),
            "এক শো" to taka(100),
            "একশত" to taka(100),
            "এক শত" to taka(100),
            "একশো বিশ" to taka(120),
            "এক শো বিশ" to taka(120),
            "দুইশো" to taka(200),
            "দুশো" to taka(200),
            "দু'শো" to taka(200),
            "তিনশো পঞ্চাশ" to taka(350),
            "পাঁচশ" to taka(500),
            "ছশো" to taka(600),
            "নশো নিরানব্বই" to taka(999),
            "বারোশো" to taka(1_200),
            "বারোশো পঞ্চাশ" to taka(1_250),
            "পনেরোশো" to taka(1_500),
            "শো" to taka(100),
        ),
    )

    @Test
    fun thousandsAndLakhs() = check(
        listOf(
            "এক হাজার" to taka(1_000),
            "হাজার" to taka(1_000),
            "এক হাজার দুইশো" to taka(1_200),
            "এক হাজার দুইশো পঞ্চাশ" to taka(1_250),
            "দুই হাজার পাঁচ" to taka(2_005),
            "তিনহাজার" to taka(3_000),
            "পঁচিশ হাজার" to taka(25_000),
            "নিরানব্বই হাজার নশো নিরানব্বই" to taka(99_999),
            "এক লাখ" to taka(100_000),
            "এক লক্ষ" to taka(100_000),
            "এক লাখ বিশ হাজার" to taka(120_000),
            "দুই লাখ পঞ্চাশ হাজার পাঁচশো" to taka(250_500),
            "এক হাজার ২০০" to taka(1_200),
            "৩ হাজার" to taka(3_000),
        ),
    )

    @Test
    fun halvesAndQuarters() = check(
        listOf(
            "দেড়" to 150L,
            "দেড়শো" to taka(150),
            "দেড় শো" to taka(150),
            "দেড় হাজার" to taka(1_500),
            "দেড় লাখ" to taka(150_000),
            "আড়াই" to 250L,
            "আড়াইশো" to taka(250),
            "আড়াই হাজার" to taka(2_500),
            "সাড়ে তিন" to 350L,
            "সাড়ে তিনশো" to taka(350),
            "সাড়ে তিন হাজার" to taka(3_500),
            "সাড়ে বারোশো" to taka(1_250),
            "সোয়া দুইশো" to taka(225),
            "পৌনে দুইশো" to taka(175),
            "পৌনে এক" to 75L,
            "এক হাজার সাড়ে তিনশো" to taka(1_350),
        ),
    )

    @Test
    fun spellingVariants_areTheSameNumber() {
        // "য়" as one code point (U+09DF) or as য + nukta (U+09AF U+09BC).
        check(
            listOf(
                "\u099B\u09DF" to taka(6),
                "\u099B\u09AF\u09BC" to taka(6),
                "দে\u09A1\u09BCশো" to taka(150),
                "দে\u09DCশো" to taka(150),
            ),
        )
    }

    @Test
    fun notNumbers() = check(
        listOf(
            "" to null,
            "বালতি" to null,
            "বিশ পাঁচ" to null, // two numbers in a row
            "একশো দেড়শো" to null,
            "একশো হাজার" to null, // scales out of order
            "এক হাজার বারোশো" to null,
            "শো বিশ শো" to null,
            "সাড়ে" to null,
            "সাড়ে শো" to null,
            "সাড়ে দেড়" to null,
            "পৌনে শূন্য" to null,
            "বাজার" to null, // ends like "হাজার" but is not a number
            "আকাশ" to null,
            "বিশ টাকা" to null, // the money word is the voice parser's job
        ),
    )

    @Test
    fun aboveTheLargestAmount_isNotANumber() {
        assertNull(BanglaNumberParser.parse("৯৯৯৯৯৯৯৯৯৯৯৯"))
        assertNull(BanglaNumberParser.parse("৯৯,৯৯,৯৯,৯৯,৯৯,৯৯৯ লাখ"))
    }
}
