package com.chotodokan.app.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The step-by-step tips' settings (A20): on at first, kept, and on again means shown again. */
@RunWith(AndroidJUnit4::class)
class GuideStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun freshStore(): GuideStore {
        context.getSharedPreferences("choto_dokan_guide", Context.MODE_PRIVATE).edit().clear().commit()
        return GuideStore(context)
    }

    @Test
    fun tips_areOn_andUnseen_atFirst() {
        val store = freshStore()
        assertTrue(store.enabled.value)
        assertFalse(store.isSeen("home"))
    }

    @Test
    fun seenScreens_andTheSwitch_areKept() {
        val store = freshStore()
        store.markSeen("home")
        store.markSeen("products")
        store.setEnabled(false)
        val again = GuideStore(context)
        assertFalse(again.enabled.value)
        assertTrue(again.isSeen("home"))
        assertTrue(again.isSeen("products"))
        assertFalse(again.isSeen("settings"))
    }

    @Test
    fun turningTheTipsOnAgain_showsEveryScreenAgain() {
        val store = freshStore()
        store.markSeen("home")
        store.setEnabled(false)
        store.setEnabled(true)
        assertTrue(store.enabled.value)
        assertFalse(store.isSeen("home"))
    }
}
