package com.chotodokan.app.domain.pdf

/** Paper the invoice PDF is drawn for (M11). A5 is half an A4 sheet. */
enum class PdfPaperSize { A4, A5 }

/**
 * How the owner wants new invoice PDFs to look (M11, ইনভয়েস PDF on সেটিংস). The defaults give
 * the PDF exactly as it was before these settings existed.
 */
data class PdfSettings(
    val paperSize: PdfPaperSize = PdfPaperSize.A4,
    /** The customer's mobile number under their name. */
    val showCustomerPhone: Boolean = true,
    /** জমা and বাকি (or later payments and এখন বাকি) under the total. */
    val showPaymentLines: Boolean = true,
    /**
     * The line at the bottom of an active invoice. Null means never changed: the app's own
     * "কেনাকাটার জন্য ধন্যবাদ". An empty text means no closing line at all.
     */
    val closingNote: String? = null,
) {
    companion object {
        /** Longest closing line, in characters. */
        const val CLOSING_NOTE_MAX = 100

        /**
         * The closing line as it will be saved: spaces and line breaks squeezed to single spaces,
         * at most [CLOSING_NOTE_MAX] characters. Blank becomes "" (no line).
         */
        fun cleanClosingNote(text: String): String =
            text.trim().replace(Regex("\\s+"), " ").take(CLOSING_NOTE_MAX).trim()
    }
}
