package com.chotodokan.app.data.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.entity.ProductEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The on-disk database the app uses keeps data after it is closed and opened again. */
@RunWith(AndroidJUnit4::class)
class AppDatabaseFileTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        context.deleteDatabase(AppDatabase.FILE_NAME)
    }

    @Test
    fun dataSurvivesReopening() = runTest {
        val first = AppDatabase.create(context)
        first.productDao().insert(
            ProductEntity(name = "বালতি", salePricePaisa = 12_000, costPricePaisa = 9_000, createdAt = 1, updatedAt = 1),
        )
        first.close()
        assertTrue(context.getDatabasePath(AppDatabase.FILE_NAME).isFile)

        val second = AppDatabase.create(context)
        assertEquals(1, second.productDao().count())
        second.close()
    }
}
