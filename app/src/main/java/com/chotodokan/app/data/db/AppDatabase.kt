package com.chotodokan.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.chotodokan.app.data.dao.CalculationDao
import com.chotodokan.app.data.dao.CustomerDao
import com.chotodokan.app.data.dao.InvoiceDao
import com.chotodokan.app.data.dao.PaymentDao
import com.chotodokan.app.data.dao.ProductDao
import com.chotodokan.app.data.dao.ReportDao
import com.chotodokan.app.data.entity.CalculationEntity
import com.chotodokan.app.data.entity.CustomerEntity
import com.chotodokan.app.data.entity.CustomerPaymentEntity
import com.chotodokan.app.data.entity.InvoiceEntity
import com.chotodokan.app.data.entity.InvoiceItemEntity
import com.chotodokan.app.data.entity.ProductEntity

/**
 * The app's single SQLite database (ADR-05, docs/03-database-schema.md).
 *
 * Every schema change bumps [version], adds a migration to [ALL_MIGRATIONS] and commits the
 * new schema JSON from `app/schemas/`. Destructive migration is never used.
 */
@Database(
    entities = [
        ProductEntity::class,
        CustomerEntity::class,
        InvoiceEntity::class,
        InvoiceItemEntity::class,
        CustomerPaymentEntity::class,
        CalculationEntity::class,
    ],
    version = AppDatabase.VERSION,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun productDao(): ProductDao
    abstract fun customerDao(): CustomerDao
    abstract fun invoiceDao(): InvoiceDao
    abstract fun paymentDao(): PaymentDao
    abstract fun calculationDao(): CalculationDao
    abstract fun reportDao(): ReportDao

    companion object {
        const val VERSION = 1
        const val FILE_NAME = "choto_dokan.db"

        /** Opens the on-disk database. Called once, by `AppContainer`. */
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, FILE_NAME)
                .addMigrations(*ALL_MIGRATIONS)
                .build()
    }
}
