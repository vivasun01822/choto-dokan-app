package com.chotodokan.app.domain.invoice

/**
 * Invoice numbers have the form `YYYY-NNNN` and restart at 1 every year (A6).
 * After 9999 invoices in a year the sequence simply gets longer (`2026-10000`).
 * Stored with ASCII digits; shown with Bengali digits.
 */
object InvoiceNumbers {

    /** SQL LIKE pattern matching every number of [year], for example "2026-%". */
    fun likePatternForYear(year: Int): String = "${yearPrefix(year)}%"

    /**
     * 1-based position where the sequence starts, for SQLite's SUBSTR
     * ("2026-0001": "2026-" takes 5 characters, so the sequence starts at 6).
     */
    const val SQL_SEQUENCE_START = 6

    fun format(year: Int, sequence: Int): String {
        require(year in 1000..9999) { "Year must have four digits: $year" }
        require(sequence >= 1) { "Sequence starts at 1: $sequence" }
        return yearPrefix(year) + sequence.toString().padStart(4, '0')
    }

    /** The next number after [maxSequenceThisYear] (null when the year has no invoice yet). */
    fun next(year: Int, maxSequenceThisYear: Int?): String = format(year, (maxSequenceThisYear ?: 0) + 1)

    private fun yearPrefix(year: Int) = "$year-"
}
