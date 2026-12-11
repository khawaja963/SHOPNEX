package com.shopnex.app.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.shopnex.app.data.local.ShopnexDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Google Drive appDataFolder backup transport. OAuth access tokens must be obtained
 * by the Android Google Identity flow with the drive.appdata scope; never hard-code tokens. */
class GoogleDriveBackupManager(private val context: Context) {
    data class DriveBackup(val id: String, val name: String, val createdTime: String, val size: String?)

    suspend fun createAndUpload(database: ShopnexDatabase, accessToken: String): DriveBackup = withContext(Dispatchers.IO) {
        require(accessToken.isNotBlank()) { "Google authorization is required." }
        // Flush Room's WAL before taking the database snapshot.
        database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").close()
        val dbFile = context.getDatabasePath("shopnex.db")
        check(dbFile.exists()) { "SHOPNEX database was not found." }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val zip = File(context.cacheDir, "SHOPNEX-backup-$stamp.zip")
        ZipOutputStream(BufferedOutputStream(zip.outputStream())).use { out ->
            fun addFile(source: File, entryName: String) {
                if (!source.isFile) return
                out.putNextEntry(ZipEntry(entryName))
                source.inputStream().buffered().use { it.copyTo(out) }
                out.closeEntry()
            }
            addFile(dbFile, "shopnex.db")
            // Preserve non-secret shop appearance/language settings and the invoice logo.
            addFile(File(context.applicationInfo.dataDir, "shared_prefs/shopnex_settings.xml"), "settings/shopnex_settings.xml")
            addFile(File(context.filesDir, "shopnex_invoice_logo"), "files/shopnex_invoice_logo")
            val meta = JSONObject().put("app", "SHOPNEX").put("schemaVersion", 3)
                .put("createdAt", System.currentTimeMillis()).put("includesSettings", true)
            out.putNextEntry(ZipEntry("backup.json")); out.write(meta.toString().toByteArray()); out.closeEntry()
        }
        try { uploadZip(zip, "SHOPNEX-backup-$stamp.zip", accessToken) } finally { zip.delete() }
    }

    suspend fun listBackups(accessToken: String): List<DriveBackup> = withContext(Dispatchers.IO) {
        val q = "'appDataFolder' in parents and trashed = false and name contains 'SHOPNEX-backup-'"
        val url = URL("https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&orderBy=createdTime%20desc&pageSize=100&fields=files(id,name,createdTime,size)&q=" + java.net.URLEncoder.encode(q, "UTF-8"))
        val json = JSONObject(request(url, "GET", accessToken).toString(Charsets.UTF_8))
        val files = json.optJSONArray("files") ?: JSONArray()
        (0 until files.length()).map { i -> files.getJSONObject(i).let { DriveBackup(it.getString("id"), it.getString("name"), it.optString("createdTime"), it.optString("size").ifBlank { null }) } }
    }

    suspend fun downloadBackup(backup: DriveBackup, accessToken: String): File = withContext(Dispatchers.IO) {
        val bytes = request(URL("https://www.googleapis.com/drive/v3/files/${backup.id}?alt=media"), "GET", accessToken)
        File(context.cacheDir, backup.name).also { it.writeBytes(bytes) }
    }

    /** Call only after closing Room and before reopening the app database. */
    fun restoreDownloadedBackup(zipFile: File) {
        val target = context.getDatabasePath("shopnex.db")
        val temp = File(context.cacheDir, "shopnex-restore.db")
        var found = false
        val settingsTemp = File(context.cacheDir, "shopnex_settings_restore.xml")
        val logoTemp = File(context.cacheDir, "shopnex_invoice_logo_restore")
        var hasSettings = false
        var hasLogo = false
        ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                when (entry.name) {
                    "shopnex.db" -> { temp.outputStream().use { input.copyTo(it) }; found = true }
                    "settings/shopnex_settings.xml" -> { settingsTemp.outputStream().use { input.copyTo(it) }; hasSettings = true }
                    "files/shopnex_invoice_logo" -> { logoTemp.outputStream().use { input.copyTo(it) }; hasLogo = true }
                }
                input.closeEntry()
            }
        }
        check(found && temp.exists() && temp.length() > 0) { "This file is not a valid SHOPNEX backup." }
        SQLiteDatabase.openDatabase(temp.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("PRAGMA quick_check", null).use { cursor -> check(cursor.moveToFirst() && cursor.getString(0) == "ok") { "Backup database integrity check failed." } }
            db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='products'", null).use { cursor -> check(cursor.moveToFirst()) { "Backup does not contain SHOPNEX data." } }
        }
        context.deleteDatabase("shopnex.db")
        target.parentFile?.mkdirs()
        check(temp.renameTo(target)) { "Could not install restored database. Restart SHOPNEX and try again." }
        File(target.path + "-wal").delete(); File(target.path + "-shm").delete()
        if (hasSettings) {
            val settings = File(context.applicationInfo.dataDir, "shared_prefs/shopnex_settings.xml")
            settings.parentFile?.mkdirs()
            check(settingsTemp.copyTo(settings, overwrite = true).exists()) { "Could not restore SHOPNEX settings." }
        }
        if (hasLogo) check(logoTemp.copyTo(File(context.filesDir, "shopnex_invoice_logo"), overwrite = true).exists()) { "Could not restore invoice logo." }
        settingsTemp.delete(); logoTemp.delete()
    }

    private fun uploadZip(file: File, name: String, token: String): DriveBackup {
        val boundary = "shopnex_${System.currentTimeMillis()}"
        val metadata = JSONObject().put("name", name).put("parents", JSONArray().put("appDataFolder"))
        val connection = URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,createdTime,size").openConnection() as HttpURLConnection
        connection.connectTimeout = 20_000; connection.readTimeout = 60_000
        connection.requestMethod = "POST"; connection.doOutput = true
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        connection.outputStream.use { out ->
            out.write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n${metadata}\r\n".toByteArray())
            out.write("--$boundary\r\nContent-Type: application/zip\r\n\r\n".toByteArray())
            file.inputStream().use { it.copyTo(out) }
            out.write("\r\n--$boundary--".toByteArray())
        }
        val response = readResponse(connection)
        val obj = JSONObject(response.toString(Charsets.UTF_8))
        return DriveBackup(obj.getString("id"), obj.getString("name"), obj.optString("createdTime"), obj.optString("size"))
    }

    private fun request(url: URL, method: String, token: String): ByteArray {
        val c = url.openConnection() as HttpURLConnection
        c.connectTimeout = 20_000; c.readTimeout = 60_000
        c.requestMethod = method; c.setRequestProperty("Authorization", "Bearer $token")
        return readResponse(c)
    }
    private fun readResponse(c: HttpURLConnection): ByteArray {
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val bytes = stream?.use { it.readBytes() } ?: byteArrayOf()
        if (code !in 200..299) throw IllegalStateException("Google Drive error ($code): ${bytes.toString(Charsets.UTF_8).take(500)}")
        c.disconnect(); return bytes
    }
}
