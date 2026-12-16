package me.larpvit.data

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal fun cacheId(key: String) = MessageDigest.getInstance("SHA-256")
    .digest(key.toByteArray()).joinToString("") { "%02x".format(it) }

/** True for a [cacheId] folder or file stem: 64 lowercase hex digits. */
internal fun isCacheId(name: String): Boolean =
    name.length == 64 && name.all { it in '0'..'9' || it in 'a'..'f' }

internal fun File.publishText(text: String) {
    val tmp = File.createTempFile("save-", ".tmp", parentFile)
    try {
        tmp.outputStream().use { it.write(text.toByteArray()); it.fd.sync() }
        Files.move(tmp.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        tmp.delete()
    }
}

internal fun InputStream.copyNewFile(file: File, limit: Long) {
    check(file.createNewFile())
    try {
        file.outputStream().use { out ->
            val buf = ByteArray(65536)
            var total = 0L
            while (true) {
                val count = read(buf)
                if (count < 0) break
                total += count
                check(total <= limit) { "File too large" }
                out.write(buf, 0, count)
            }
            check(total > 0) { "Empty file" }
        }
    } catch (e: Throwable) {
        file.delete()
        throw e
    }
}

internal fun <T : Any> org.json.JSONArray.readItems(decode: (org.json.JSONObject) -> T?): List<T> =
    (0 until length()).mapNotNull { i -> runCatching { decode(getJSONObject(i)) }.getOrNull() }
