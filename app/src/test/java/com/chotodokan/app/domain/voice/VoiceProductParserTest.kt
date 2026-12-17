package com.chotodokan.app.domain.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Product name, sale price, cost price and unit from recognised speech (Milestone 7, A13).
 * Table-driven: each phrase is what a Bengali recogniser returns for things a shop owner might say.
 */
class VoiceProductParserTest {

    private data class Case(val heard: String, val name: String?, val paisa: Long?)

    private fun check(vararg cases: Case) {
        val failures = cases.mapNotNull { case ->
            val result = VoiceProductParser.parse(case.heard)
            if (result.name == case.name && result.pricePaisa == case.paisa) {
                null
            } else {
                "\"${case.heard}\": expected (${case.name}, ${case.paisa}), got (${result.name}, ${result.pricePaisa})"
            }
        }
        assertEquals(failures.joinToString("\n"), 0, failures.size)
    }

    private fun taka(value: Long) = value * 100

    /** All four fields; [paisa] is the sale price. */
    private data class Full(val heard: String, val name: String?, val paisa: Long?, val cost: Long?, val unit: String?)

    private fun checkAll(vararg cases: Full) {
        val failures = cases.mapNotNull { case ->
            val r = VoiceProductParser.parse(case.heard)
            val got = listOf(r.name, r.pricePaisa, r.costPaisa, r.unit)
            val expected = listOf(case.name, case.paisa, case.cost, case.unit)
            if (got == expected) null else "\"${case.heard}\": expected $expected, got $got"
        }
        assertEquals(failures.joinToString("\n"), 0, failures.size)
    }

    @Test
    fun costPrice_isFilledWhenSaidAsCost() = checkAll(
        Full("লাল বালতি একশো বিশ টাকা কেনা নব্বই টাকা", "লাল বালতি", taka(120), taka(90), null),
        Full("লাল বালতি একশো বিশ টাকা, কেনা দাম নব্বই টাকা", "লাল বালতি", taka(120), taka(90), null),
        Full("লাল বালতি বিক্রি একশো বিশ কেনা নব্বই", "লাল বালতি", taka(120), taka(90), null),
        Full("লাল বালতি কেনা নব্বই বিক্রি একশো বিশ", "লাল বালতি", taka(120), taka(90), null),
        Full("লাল বালতির কেনা দাম নব্বই টাকা বিক্রির দাম একশো বিশ টাকা", "লাল বালতি", taka(120), taka(90), null),
        Full("লাল বালতি নব্বই টাকায় কেনা একশো বিশ টাকায় বিক্রি", "লাল বালতি", taka(120), taka(90), null),
        Full("লাল বালতি নব্বই টাকা দিয়ে কিনেছি বিক্রি একশো বিশ টাকা", "লাল বালতি", taka(120), taka(90), null),
        Full("লাল বালতি ক্রয়মূল্য ৯০ টাকা বিক্রয়মূল্য ১২০ টাকা", "লাল বালতি", taka(120), taka(90), null),
        Full("লাল বালতি বিক্রি হবে একশো বিশ টাকায়, কেনা দাম ছিল নব্বই", "লাল বালতি", taka(120), taka(90), null),
        Full("লাল বালতি ১২০ টাকা খরচ ৯০ টাকা", "লাল বালতি", taka(120), taka(90), null),
        Full("লাল বালতি কেনা নব্বই টাকা", "লাল বালতি", null, taka(90), null),
        Full("কেনা দাম নব্বই টাকা", null, null, taka(90), null),
        Full("লাল বালতি একশো বিশ টাকা কেনা ৯০ টাকা ৫০ পয়সা", "লাল বালতি", taka(120), 9_050, null),
    )

    @Test
    fun aSecondPlainAmount_isNotGuessed() = checkAll(
        Full("লাল বালতি একশো বিশ টাকা নব্বই টাকা", "লাল বালতি", taka(120), null, null),
    )

    @Test
    fun unit_isFilledWhenSaidWithAPrice() = checkAll(
        Full("চাল প্রতি কেজি ষাট টাকা", "চাল", taka(60), null, "কেজি"),
        Full("চাল ষাট টাকা কেজি", "চাল", taka(60), null, "কেজি"),
        Full("চাল কেজি ষাট টাকা", "চাল", taka(60), null, "কেজি"),
        Full("চাল এক কেজি ষাট টাকা", "চাল", taka(60), null, "কেজি"),
        Full("চাল কেজি প্রতি ষাট টাকা", "চাল", taka(60), null, "কেজি"),
        Full("চাল ষাট টাকা কিলো", "চাল", taka(60), null, "কেজি"),
        Full("ডিম একশো চল্লিশ টাকা ডজন", "ডিম", taka(140), null, "ডজন"),
        Full("মোজা প্রতি জোড়া পঞ্চাশ টাকা", "মোজা", taka(50), null, "জোড়া"),
        Full("কাপ প্লেট সেট পাঁচশো টাকা", "কাপ প্লেট", taka(500), null, "সেট"),
        Full("লাল বালতি প্রতি পিস একশো বিশ টাকা", "লাল বালতি", taka(120), null, "পিস"),
        Full("চাল একক কেজি", "চাল", null, null, "কেজি"),
        Full("লাল বালতি একশো বিশ টাকা, কেনা নব্বই টাকা, প্রতি ডজন", "লাল বালতি", taka(120), taka(90), "ডজন"),
        Full("চাল প্রতি কেজি বিক্রি ষাট টাকা কেনা পঞ্চান্ন টাকা", "চাল", taka(60), taka(55), "কেজি"),
    )

    @Test
    fun unitWordsInTheName_stayInTheName() = checkAll(
        Full("পাঁচ কেজি চালের বস্তা তিনশো টাকা", "পাঁচ কেজি চালের বস্তা", taka(300), null, null),
        Full("চাল পাঁচ কেজি তিনশো টাকা", "চাল পাঁচ কেজি", taka(300), null, null),
        Full("পাঁচ কেজি চালের বস্তা", "পাঁচ কেজি চালের বস্তা", null, null, null),
    )

    @Test
    fun nameThenPriceInWords() = check(
        Case("লাল বালতি একশো বিশ টাকা", "লাল বালতি", taka(120)),
        Case("লাল বালতি এক শো বিশ টাকা", "লাল বালতি", taka(120)),
        Case("প্লাস্টিকের মগ পঁচিশ টাকা", "প্লাস্টিকের মগ", taka(25)),
        Case("চায়ের কাপ দেড়শো টাকা", "চায়ের কাপ", taka(150)),
        Case("প্লেট আড়াইশো টাকা", "প্লেট", taka(250)),
        Case("বড় মগ সাড়ে তিনশো টাকা", "বড় মগ", taka(350)),
        Case("জগ সোয়া দুইশো টাকা", "জগ", taka(225)),
        Case("বাটি পৌনে দুইশো টাকা", "বাটি", taka(175)),
        Case("বড় ড্রাম বারোশো পঞ্চাশ টাকা", "বড় ড্রাম", taka(1_250)),
        Case("প্লাস্টিকের চেয়ার এক হাজার দুইশো টাকা", "প্লাস্টিকের চেয়ার", taka(1_200)),
        Case("টেবিল দেড় হাজার টাকা", "টেবিল", taka(1_500)),
        Case("আলমারি এক লাখ বিশ হাজার টাকা", "আলমারি", taka(120_000)),
        Case("চিরুনি দশ টাকা", "চিরুনি", taka(10)),
        Case("ঝুড়ি দুশো টাকা", "ঝুড়ি", taka(200)),
        Case("ছোট বালতি নব্বই টাকা", "ছোট বালতি", taka(90)),
    )

    @Test
    fun nameThenPriceInDigits() = check(
        Case("লাল বালতি ১২০ টাকা", "লাল বালতি", taka(120)),
        Case("লাল বালতি 120 টাকা", "লাল বালতি", taka(120)),
        Case("লাল বালতি ১২০টাকা", "লাল বালতি", taka(120)),
        Case("লাল বালতি ১,২০০ টাকা", "লাল বালতি", taka(1_200)),
        Case("লাল বালতি ১২০.৫০ টাকা", "লাল বালতি", 12_050),
        Case("লাল বালতি 120 tk", "লাল বালতি", taka(120)),
        Case("লাল বালতি ৳১২০", "লাল বালতি", taka(120)),
        Case("লাল বালতি ১২০/-", "লাল বালতি", taka(120)),
        Case("লাল বালতি, দাম ১২০ টাকা।", "লাল বালতি", taka(120)),
    )

    @Test
    fun takaAndPaisa() = check(
        Case("লাল বালতি একশো বিশ টাকা পঞ্চাশ পয়সা", "লাল বালতি", 12_050),
        Case("লাল বালতি ১২০ টাকা ৫০ পয়সা", "লাল বালতি", 12_050),
        Case("লজেন্স পঞ্চাশ পয়সা", "লজেন্স", 50),
        Case("চকলেট দুই টাকা", "চকলেট", taka(2)),
        Case("চকলেট সাড়ে তিন টাকা", "চকলেট", 350),
    )

    @Test
    fun withoutTheWordTaka_aNumberAtTheEndIsThePrice() = check(
        Case("লাল বালতি একশো বিশ", "লাল বালতি", taka(120)),
        Case("লাল বালতি ১২০", "লাল বালতি", taka(120)),
        Case("লাল বালতি একশো বিশ মাত্র", "লাল বালতি", taka(120)),
        Case("বালতি তিন দুইশো", "বালতি তিন", taka(200)),
    )

    @Test
    fun fillerWordsAndPossessives_leaveTheName() = check(
        Case("লাল বালতির দাম একশো বিশ টাকা", "লাল বালতি", taka(120)),
        Case("কাপের দাম পঞ্চাশ টাকা", "কাপ", taka(50)),
        Case("চেয়ারের দাম পাঁচশো টাকা", "চেয়ার", taka(500)),
        Case("বালতি এর দাম একশো টাকা", "বালতি", taka(100)),
        Case("লাল বালতি দাম একশো বিশ টাকা", "লাল বালতি", taka(120)),
        Case("লাল বালতি একশো বিশ টাকা করে", "লাল বালতি", taka(120)),
        Case("লাল বালতি প্রতি পিস একশো বিশ টাকা", "লাল বালতি", taka(120)),
        Case("চাল প্রতি কেজি ষাট টাকা", "চাল", taka(60)),
        Case("একটা লাল বালতি একশো বিশ টাকা", "লাল বালতি", taka(120)),
        Case("পণ্যের নাম লাল বালতি দাম একশো বিশ টাকা", "লাল বালতি", taka(120)),
    )

    @Test
    fun priceFirst() = check(
        Case("একশো বিশ টাকা লাল বালতি", "লাল বালতি", taka(120)),
        Case("দশ টাকার চকলেট", "চকলেট", taka(10)),
        Case("৳১২০ লাল বালতি", "লাল বালতি", taka(120)),
        Case("একশো টাকা দামের মগ", "মগ", taka(100)),
    )

    @Test
    fun numbersInTheName_stayInTheName() = check(
        Case("পাঁচ লিটার বোতল পঞ্চাশ টাকা", "পাঁচ লিটার বোতল", taka(50)),
        Case("দুই লিটার বোতল ৪০ টাকা", "দুই লিটার বোতল", taka(40)),
        Case("বিশ লিটার বালতি একশো বিশ", "বিশ লিটার বালতি", taka(120)),
        Case("পাঁচ লিটার বোতল", "পাঁচ লিটার বোতল", null),
    )

    @Test
    fun onlyOnePartHeard() = check(
        Case("লাল বালতি", "লাল বালতি", null),
        Case("একশো বিশ টাকা", null, taka(120)),
        Case("১২০", null, taka(120)),
        Case("দাম একশো বিশ টাকা", null, taka(120)),
        Case("টাকা", null, null),
        Case("", null, null),
    )

    @Test
    fun nonsenseNumbers_areNotAPrice() = check(
        // "একশো দেড়শো" is not one number: the longest number at the end is taken.
        Case("মগ একশো দেড়শো টাকা", "মগ একশো", taka(150)),
        Case("বালতি টাকা", "বালতি", null),
    )

    @Test
    fun alternatives_preferOneWithNameAndPrice() {
        val result = VoiceProductParser.parse(listOf("লাল বালতি", "লাল বালতি একশো বিশ টাকা", "বালতি ১২০"))!!
        assertEquals("লাল বালতি", result.name)
        assertEquals(taka(120), result.pricePaisa)
        assertEquals("লাল বালতি একশো বিশ টাকা", result.heard)

        val priceOnly = VoiceProductParser.parse(listOf("হ্যালো", "একশো বিশ টাকা"))!!
        assertEquals(taka(120), priceOnly.pricePaisa)
        assertNull(priceOnly.name)

        val withCost = VoiceProductParser.parse(listOf("লাল বালতি", "লাল বালতি কেনা নব্বই টাকা"))!!
        assertEquals(taka(90), withCost.costPaisa)
        assertNull(withCost.pricePaisa)

        val nameOnly = VoiceProductParser.parse(listOf("লাল বালতি", "লাল বাটি"))!!
        assertEquals("লাল বালতি", nameOnly.name)
        assertNull(nameOnly.pricePaisa)

        assertNull(VoiceProductParser.parse(emptyList()))
        assertNull(VoiceProductParser.parse(listOf("", "  ")))
    }

    @Test
    fun heardText_isKept() {
        val result = VoiceProductParser.parse("  লাল বালতি একশো বিশ টাকা ")
        assertEquals("লাল বালতি একশো বিশ টাকা", result.heard)
        assertTrue(VoiceProductParser.parse("টাকা").isEmpty)
    }
}
