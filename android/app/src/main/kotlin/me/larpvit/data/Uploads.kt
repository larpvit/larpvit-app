package me.larpvit.data

import me.larpvit.vtop.Offline
import android.util.Log
import me.larpvit.vtop.SessionExpired
import me.larpvit.vtop.UploadOutcome
import me.larpvit.vtop.UserConsent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A file picked for an assignment, read into memory (VTOP takes 4 MB at most); [note] says how it was made to fit. */
class PickedFile(val name: String, val mime: String, val bytes: ByteArray, val note: String? = null) {
    val size: Int get() = bytes.size
}

/** The assignment an upload is for: what [Uploads.send] needs, and what its confirm card says. */
data class UploadTarget(
    val classId: String,
    val code: String,
    val title: String,
    val course: String,
    val semesterId: String?,
    /** A file is already there, so VTOP will ask for its emailed code. */
    val replacing: Boolean,
    val updated: String?,
) {
    val key: String get() = "$classId|$code"
}

/** Where one assignment's upload is. Kept outside the screen, so leaving it doesn't lose an upload or its OTP step. */
sealed interface UploadState {
    /** Picked and checked; waiting for the confirm tap. */
    data class Ready(val file: PickedFile) : UploadState

    data class Sending(val stage: String, val fraction: Float?) : UploadState

    /** VTOP is holding the new file until the code emailed to [email] goes in. */
    data class Otp(val file: String, val email: String, val error: String?, val pending: UploadOutcome.NeedsOtp) : UploadState

    data class Done(val updated: String?, val replaced: Boolean) : UploadState

    data class Failed(val message: String) : UploadState
}

/**
 * The assignment upload, step by step: pick (checked here, before anything is sent),
 * confirm, send with progress; a replacement then asks for the emailed OTP, with Cancel.
 * Every VTOP write here starts from a confirm button's [UserConsent], never from sync.
 */
class Uploads(private val repo: Repo) {
    private val _state = MutableStateFlow<Map<String, UploadState>>(emptyMap())
    val state: StateFlow<Map<String, UploadState>> = _state

    private fun set(key: String, s: UploadState?) = _state.update { if (s == null) it - key else it + (key to s) }

    /** Checks the file the way VTOP's page does (type and size), so a wrong one never leaves the phone. */
    /** [size] is what the file says it is (null if unknown); [bytes] null when it wasn't read (too big, or unreadable). */
    @Synchronized fun pick(key: String, name: String, mime: String, size: Long?, bytes: ByteArray?, note: String? = null) {
        if (_state.value[key] is UploadState.Sending || _state.value[key] is UploadState.Otp) return
        val problem = problemWith(name, size ?: bytes?.size?.toLong(), bytes)
        val ext = name.substringAfterLast('.', "").lowercase()
        set(
            key,
            if (problem != null || bytes == null) UploadState.Failed(problem ?: "Couldn't read that file.")
            else UploadState.Ready(PickedFile(name, mime.ifBlank { MimeByExt[ext] ?: "application/octet-stream" }, bytes, note)),
        )
    }

    /** The confirm tap for [target]. */
    fun send(target: UploadTarget, consent: UserConsent) =
        send(target.key, consent, target.semesterId, target.classId, target.code, target.replacing)

    @Synchronized fun clear(key: String) { if (_state.value[key] !is UploadState.Sending) set(key, null) }

    /** The confirm tap: open VTOP's form for [code] and send the picked file through it. */
    @Synchronized fun send(key: String, consent: UserConsent, semesterId: String?, classId: String, code: String, replacing: Boolean) {
        val ready = _state.value[key] as? UploadState.Ready ?: return
        set(key, UploadState.Sending("Opening VTOP's upload form", null))
        repo.scope.launch {
            var sent = 0L
            val outcome = try {
                repo.onVtop { c ->
                    val form = c.openUpload(consent, semesterId, classId, code)
                    repo.dumpLast("upload_form")
                    // Field names and sizes only, never values: enough to see where an upload stalls.
                    Log.i("larpVIT", "upload form: fields=${form.fields.map { it.first }} file=${form.fileField} bytes=${ready.file.bytes.size} mime=${ready.file.mime}")
                    set(key, UploadState.Sending("Uploading ${ready.file.name}", 0f))
                    var logged = -1
                    val t0 = System.currentTimeMillis()
                    c.upload(consent, form, ready.file.name, ready.file.mime, ready.file.bytes) { done, total ->
                        sent = done
                        val tenth = if (total > 0) (done * 10 / total).toInt() else -1
                        if (tenth != logged) {
                            logged = tenth
                            Log.i("larpVIT", "upload sent $done of $total after ${System.currentTimeMillis() - t0} ms")
                        }
                        set(key, UploadState.Sending("Uploading ${ready.file.name}", if (total > 0) done.toFloat() / total else null))
                    }.also {
                        Log.i("larpVIT", "upload answered after ${System.currentTimeMillis() - t0} ms: ${it.javaClass.simpleName}")
                        repo.dumpLast("upload_reply")
                    }
                }
            } catch (e: Exception) {
                // What actually went wrong, for adb logcat; the screen gets the plain version.
                Log.w("larpVIT", "upload failed: " + generateSequence<Throwable>(e) { it.cause }.joinToString(" <- ") { "${it.javaClass.simpleName}: ${it.message}" })
                set(
                    key,
                    UploadState.Failed(
                        // Part of the file went and then VTOP stopped taking it: not your connection.
                        if (e is Offline && sent > 0) "VTOP stopped taking the file partway through, so nothing was uploaded. Try again in a while, or upload it on the VTOP website."
                        else repo.explain(e),
                    ),
                )
                return@launch
            }
            land(key, classId, ready.file.name, outcome, replacing)
        }
    }

    /** The emailed code. Not retried after a re-login: VTOP holds the new file in the old session. */
    @Synchronized fun submitOtp(key: String, consent: UserConsent, classId: String, code: String, otp: String) {
        val wait = _state.value[key] as? UploadState.Otp ?: return
        set(key, UploadState.Sending("Checking the code", null))
        repo.scope.launch {
            val outcome = try {
                repo.onVtop(retry = false) { c -> c.submitUploadOtp(consent, wait.pending, otp, code) }
            } catch (e: SessionExpired) {
                set(key, UploadState.Failed("VTOP signed you out before the code went in, so nothing changed. Your old file is still there; upload again."))
                return@launch
            } catch (e: Exception) {
                // Back to the code field: the file may still be waiting on VTOP.
                set(key, wait.copy(error = repo.explain(e)))
                return@launch
            }
            land(key, classId, wait.file, outcome, replacing = true)
        }
    }

    /** Cancel on the OTP step: VTOP drops the new file and keeps the old one, as its own Cancel does. */
    @Synchronized fun cancel(key: String, classId: String) {
        val was = _state.value[key]
        if (was is UploadState.Sending) return
        set(key, null)
        if (was is UploadState.Otp) repo.scope.launch {
            runCatching {
                val items = repo.onVtop(retry = false) { c ->
                    c.cancelUpload(classId)
                    c.courseAssignments(classId)
                }
                repo.updateAssignments(classId, items)
            }
        }
    }

    private suspend fun land(key: String, classId: String, file: String, outcome: UploadOutcome, replacing: Boolean) {
        when (outcome) {
            is UploadOutcome.Uploaded -> {
                set(key, UploadState.Done(outcome.updated, replacing))
                runCatching { repo.updateAssignments(classId, repo.onVtop { c -> c.courseAssignments(classId) }) }
            }
            is UploadOutcome.NeedsOtp -> set(key, UploadState.Otp(file, outcome.email, outcome.error, outcome))
            is UploadOutcome.Refused -> set(key, UploadState.Failed(outcome.message))
        }
    }

    companion object {
        /** VTOP's own limit: 4194304 bytes. */
        const val MAX = 4 * 1024 * 1024

        /** What's wrong with [name] for VTOP (its type, or its size), or null if it can go. Same rules as VTOP's page. */
        fun problemWith(name: String, size: Long?, bytes: ByteArray?): String? {
            val ext = name.substringAfterLast('.', "").lowercase()
            val length = size ?: bytes?.size?.toLong()
            return when {
                ext !in Allowed -> "VTOP takes PDF, Word (doc, docx) or Excel (xls, xlsx) files. \"$name\" isn't one."
                length != null && length > MAX -> "\"$name\" is ${sizeText(length)}. VTOP takes 4 MB at most."
                (bytes?.size ?: 0) > MAX -> "\"$name\" is over 4 MB. VTOP takes 4 MB at most."
                bytes == null -> "Couldn't read that file."
                bytes.isEmpty() -> "\"$name\" is empty."
                else -> null
            }
        }
        val Allowed = setOf("pdf", "xls", "xlsx", "doc", "docx")
        private val MimeByExt = mapOf(
            "pdf" to "application/pdf",
            "doc" to "application/msword",
            "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "xls" to "application/vnd.ms-excel",
            "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        )
        /** For the system file picker. */
        val PickerTypes = MimeByExt.values.toTypedArray()
    }
}
