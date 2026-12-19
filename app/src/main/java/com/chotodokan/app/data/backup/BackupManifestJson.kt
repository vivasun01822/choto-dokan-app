package com.chotodokan.app.data.backup

import com.chotodokan.app.domain.backup.BackupCounts
import com.chotodokan.app.domain.backup.BackupManifest
import com.chotodokan.app.domain.backup.BackupShop
import com.chotodokan.app.domain.pdf.PdfPaperSize
import com.chotodokan.app.domain.pdf.PdfSettings
import org.json.JSONException
import org.json.JSONObject

/** Reads and writes `manifest.json` (docs/07-backup-restore.md §7.1) with the platform's org.json. */
object BackupManifestJson {

    fun write(manifest: BackupManifest): String {
        val json = JSONObject()
            .put("format", manifest.format)
            .put("formatVersion", manifest.formatVersion)
            .put("appVersionCode", manifest.appVersionCode)
            .put("dbVersion", manifest.dbVersion)
            .put("createdAt", manifest.createdAt)
            .put(
                "counts",
                JSONObject()
                    .put("products", manifest.counts.products)
                    .put("customers", manifest.counts.customers)
                    .put("invoices", manifest.counts.invoices)
                    .put("images", manifest.counts.images),
            )
        manifest.shop?.let { shop ->
            val shopJson = JSONObject()
            shop.name?.let { shopJson.put("name", it) }
            shop.address?.let { shopJson.put("address", it) }
            shop.phone?.let { shopJson.put("phone", it) }
            json.put("shop", shopJson)
        }
        manifest.pdf?.let { pdf ->
            val pdfJson = JSONObject()
                .put("paperSize", pdf.paperSize.name)
                .put("showCustomerPhone", pdf.showCustomerPhone)
                .put("showPaymentLines", pdf.showPaymentLines)
            pdf.closingNote?.let { pdfJson.put("closingNote", it) }
            json.put("pdf", pdfJson)
        }
        return json.toString(2)
    }

    /** The manifest, or null when [text] is not a manifest (bad JSON, missing or wrong-typed fields). */
    fun read(text: String): BackupManifest? = try {
        val json = JSONObject(text)
        val counts = json.getJSONObject("counts")
        BackupManifest(
            format = json.getString("format"),
            formatVersion = json.getInt("formatVersion"),
            appVersionCode = json.getLong("appVersionCode"),
            dbVersion = json.getInt("dbVersion"),
            createdAt = json.getLong("createdAt"),
            counts = BackupCounts(
                products = counts.getInt("products"),
                customers = counts.getInt("customers"),
                invoices = counts.getInt("invoices"),
                images = counts.getInt("images"),
            ),
            shop = json.optJSONObject("shop")?.let { shop ->
                BackupShop(
                    name = shop.optText("name"),
                    address = shop.optText("address"),
                    phone = shop.optText("phone"),
                )
            },
            pdf = json.optJSONObject("pdf")?.let { pdf ->
                // Anything unknown or missing falls back to the default, so a later app's
                // backup still restores here.
                PdfSettings(
                    paperSize = PdfPaperSize.entries.firstOrNull { it.name == pdf.optString("paperSize") }
                        ?: PdfPaperSize.A4,
                    showCustomerPhone = pdf.optBoolean("showCustomerPhone", true),
                    showPaymentLines = pdf.optBoolean("showPaymentLines", true),
                    closingNote = if (pdf.has("closingNote") && !pdf.isNull("closingNote")) {
                        PdfSettings.cleanClosingNote(pdf.optString("closingNote"))
                    } else {
                        null
                    },
                )
            },
        )
    } catch (e: JSONException) {
        null
    }

    private fun JSONObject.optText(key: String): String? =
        if (isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }
}
