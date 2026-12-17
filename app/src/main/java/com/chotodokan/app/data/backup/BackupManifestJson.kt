package com.chotodokan.app.data.backup

import com.chotodokan.app.domain.backup.BackupCounts
import com.chotodokan.app.domain.backup.BackupManifest
import com.chotodokan.app.domain.backup.BackupShop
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
        )
    } catch (e: JSONException) {
        null
    }

    private fun JSONObject.optText(key: String): String? =
        if (isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }
}
