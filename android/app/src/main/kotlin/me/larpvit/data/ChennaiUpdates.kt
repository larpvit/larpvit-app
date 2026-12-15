package me.larpvit.data

import android.content.Context
import android.util.AtomicFile
import me.larpvit.map.CampusMap
import me.larpvit.map.CampusMapParser
import me.larpvit.ui.map.CampusModels
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.net.ssl.HttpsURLConnection

/** Data only. A signed file list and atomic pointer keep the JSON and model table together. */
internal class ChennaiUpdates(private val context: Context) {
    companion object { const val BUNDLED = 3 }
    private val root = File(context.noBackupFilesDir, "chennai-preview")
    private val pointer = AtomicFile(File(root, "active"))
    private val names = listOf("campus.json", "geo.json", "structures.bin")
    private val origin = "https://larpvit-map.sirmedrid.workers.dev/maps/chennai/native/"
    private fun fetch(path: String, limit: Int): ByteArray {
        val c = URL(origin + path).openConnection() as HttpsURLConnection
        try {
            c.instanceFollowRedirects = false
            c.connectTimeout = 8000
            c.readTimeout = 12000
            c.useCaches = false
            require(c.responseCode == 200 && c.contentLength <= limit)
            val bytes = java.io.ByteArrayOutputStream()
            c.inputStream.use { input ->
                val block = ByteArray(16384)
                while (true) {
                    val n = input.read(block)
                    if (n < 0) break
                    require(bytes.size() + n <= limit)
                    bytes.write(block, 0, n)
                }
            }
            return bytes.toByteArray()
        } finally { c.disconnect() }
    }

    private fun verified(bytes: ByteArray): JSONObject {
        val envelope = JSONObject(bytes.decodeToString())
        val payload = envelope.getString("payload")
        val key = context.assets.open("campus-chennai/signing.der").use { it.readBytes() }
        val check = Signature.getInstance("SHA256withECDSA")
        check.initVerify(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(key)))
        check.update(payload.toByteArray())
        require(check.verify(Base64.getDecoder().decode(envelope.getString("signature"))))
        val data = JSONObject(payload)
        require(data.getString("campus") == "chennai" && data.getInt("version") > 0)
        return data
    }

    private fun hash(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        .joinToString("") { "%02x".format(it) }

    private fun parse(dir: File, data: JSONObject): CampusMap {
        val files = data.getJSONObject("files")
        for (name in names) require(hash(File(dir, name)) == files.getString(name))
        val map = CampusMapParser.parse(File(dir, names[0]).readText(), File(dir, names[1]).readText(), null)
        require(map.meta.name == "VIT Chennai" && map.buildings.isNotEmpty())
        File(dir, names[2]).inputStream().use { CampusModels.read(it, map.buildings.size) }
        return map
    }

    fun offline(): MapStore.State? = runCatching {
        val data = verified(pointer.readFully())
        val version = data.getInt("version")
        require(version > BUNDLED)
        val dir = File(root, version.toString())
        MapStore.State(parse(dir, data), version = version, models = File(dir, names[2]))
    }.getOrNull()

    fun refresh(current: MapStore.State): MapStore.State {
        val manifest = fetch("manifest.json", 16384)
        val data = verified(manifest)
        val v = data.getInt("version")
        if (v <= current.version) return current.copy(message = "Map v${current.version} is up to date.")
        val dir = File(root, v.toString())
        dir.mkdirs()
        for (name in names) {
            val file = File(dir, name)
            val previous = File(File(root, current.version.toString()), name)
            val expected = data.getJSONObject("files").getString(name)
            if (file.isFile && hash(file) == expected) continue
            if (previous.isFile && hash(previous) == expected) {
                previous.copyTo(file, overwrite = true)
            } else {
                val bundled = context.assets.open("campus-chennai/$name").use { it.readBytes() }
                file.writeBytes(bundled)
                if (hash(file) != expected) file.writeBytes(fetch("$v/$name", if (name.endsWith(".bin")) 16000000 else 2000000))
            }
        }
        val next = parse(dir, data)
        val out = pointer.startWrite()
        try { out.write(manifest); pointer.finishWrite(out) }
        catch (e: Exception) { pointer.failWrite(out); throw e }
        // Keep the version still being drawn until the next successful update.
        root.listFiles().orEmpty().filter { it.isDirectory && it.name.toIntOrNull()?.let { n -> n < v && n != current.version } == true }
            .forEach { it.deleteRecursively() }
        return MapStore.State(next, version = v, models = File(dir, names[2]), message = "Map v$v is ready offline.")
    }
}
