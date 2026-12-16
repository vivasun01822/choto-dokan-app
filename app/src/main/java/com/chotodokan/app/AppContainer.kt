package com.chotodokan.app

import android.content.Context
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.local.ImageStore
import com.chotodokan.app.data.local.SettingsStore
import com.chotodokan.app.data.repository.CalculationRepository
import com.chotodokan.app.data.repository.CustomerRepository
import com.chotodokan.app.data.repository.InvoiceRepository
import com.chotodokan.app.data.repository.ProductRepository
import com.chotodokan.app.domain.auth.AuthValidator

/**
 * Holds the app's long-lived objects. Created once in [ChotoDokanApp] (ADR-03).
 * Everything is created lazily, so the database is opened only when a screen first needs it.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val settingsStore: SettingsStore by lazy { SettingsStore(appContext) }

    val authValidator: AuthValidator by lazy { AuthValidator() }

    val database: AppDatabase by lazy { AppDatabase.create(appContext) }

    val imageStore: ImageStore by lazy { ImageStore(appContext) }

    val productRepository: ProductRepository by lazy { ProductRepository(database.productDao(), imageStore) }

    val customerRepository: CustomerRepository by lazy { CustomerRepository(database) }

    val invoiceRepository: InvoiceRepository by lazy { InvoiceRepository(database) }

    val calculationRepository: CalculationRepository by lazy { CalculationRepository(database.calculationDao()) }
}
