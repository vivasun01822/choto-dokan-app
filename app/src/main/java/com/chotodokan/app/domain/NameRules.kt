package com.chotodokan.app.domain

/** Text rules shared by product and customer names (docs/03-database-schema.md §3.2). */
object NameRules {
    /** Longest name allowed, counted after trimming. */
    const val MAX_LENGTH = 100
}
