package com.chotodokan.app.testutil

import androidx.core.content.FileProvider
import java.lang.reflect.Modifier

/**
 * `FileProvider` keeps its folder roots in a static cache. Robolectric reuses classes between
 * tests but gives each test a new data folder, so a root cached by an earlier test points at a
 * folder that no longer exists. Call this before a test that asks for a `FileProvider` URI.
 * (In the app there is one process and one data folder, so the cache is correct.)
 */
fun resetFileProviderCache() {
    for (field in FileProvider::class.java.declaredFields) {
        if (Modifier.isStatic(field.modifiers) && Map::class.java.isAssignableFrom(field.type)) {
            field.isAccessible = true
            val cache = field.get(null) as MutableMap<*, *>
            synchronized(cache) { cache.clear() }
        }
    }
}
