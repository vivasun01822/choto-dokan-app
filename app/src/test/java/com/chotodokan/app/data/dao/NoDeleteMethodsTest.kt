package com.chotodokan.app.data.dao

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.reflect.KClass

/**
 * Rule 3 (docs/03-database-schema.md §3.3): protected tables have no delete methods.
 * Products and customers are archived; invoices, items and payments are permanent.
 * Only the calculator history may be cleared.
 */
class NoDeleteMethodsTest {

    private val protectedDaos: List<KClass<*>> =
        listOf(ProductDao::class, CustomerDao::class, InvoiceDao::class, PaymentDao::class)

    private val deleteWords = listOf("delete", "remove", "clear", "purge", "drop", "truncate", "upsert", "replace")

    @Test
    fun protectedDaos_haveNoDeleteLikeMethods() {
        for (dao in protectedDaos) {
            for (method in dao.java.declaredMethods) {
                val name = method.name.lowercase()
                assertFalse("${dao.simpleName}.${method.name} looks like a delete", deleteWords.any { it in name })
            }
        }
    }

    @Test
    fun protectedDaoSources_haveNoDeleteOrReplaceStatements() {
        for (dao in protectedDaos) {
            // Unit tests run with the module directory (app/) as working directory.
            val file = File("src/main/java/com/chotodokan/app/data/dao/${dao.simpleName}.kt")
            assertTrue("Missing ${file.path}", file.isFile)
            val code = file.readText()
            assertFalse("${dao.simpleName} uses @Delete", "@Delete" in code)
            assertFalse("${dao.simpleName} uses @Upsert", "@Upsert" in code)
            assertFalse("${dao.simpleName} has a DELETE statement", Regex("\\bDELETE\\b", RegexOption.IGNORE_CASE).containsMatchIn(code.substringAfter("interface")))
            // REPLACE would delete the old row and insert a new one.
            assertFalse("${dao.simpleName} uses OnConflictStrategy.REPLACE", "REPLACE" in code)
        }
    }

    @Test
    fun invoiceDao_hasNoGeneralUpdate() {
        val code = File("src/main/java/com/chotodokan/app/data/dao/InvoiceDao.kt").readText()
        assertFalse("InvoiceDao must not have @Update; only cancel() changes an invoice", "@Update" in code)
        // SQL is written in upper case; comments are ignored by looking only at SQL keywords.
        val updates = Regex("\\bUPDATE\\s+(\\w+)").findAll(code.substringAfter("interface")).map { it.groupValues[1] }.toList()
        assertTrue("Only the cancel statement may update invoices: $updates", updates == listOf("invoices"))
    }

    @Test
    fun calculationDao_mayClear() {
        assertTrue(CalculationDao::class.java.declaredMethods.any { it.name == "clearAll" })
    }
}
