package com.chotodokan.app.domain.product

/** Units offered on the product form (docs/03-database-schema.md §3.2). The first is the default. */
object ProductUnits {
    val ALL: List<String> = listOf("পিস", "ডজন", "সেট", "জোড়া", "কেজি")

    val DEFAULT: String get() = ALL.first()

    /**
     * Units to show for a product whose saved unit is [current]: the standard list, plus
     * [current] at the end if it is something else (so an older value is never lost).
     */
    fun choicesFor(current: String?): List<String> {
        val unit = current?.trim().orEmpty()
        return if (unit.isEmpty() || unit in ALL) ALL else ALL + unit
    }
}
