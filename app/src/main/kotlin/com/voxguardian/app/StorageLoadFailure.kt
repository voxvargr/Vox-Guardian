package com.voxguardian.app

import java.io.IOException
import java.security.InvalidKeyException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException

/** Safe diagnostic labels only; exception text can contain private data and is never returned. */
internal data class StorageLoadFailure(val stage: String, val code: String, val message: String) {
    companion object {
        fun classify(stage: String, error: Exception): StorageLoadFailure {
            val safeStage = stage.takeIf { it in setOf("READ", "VALIDATE", "RESTORE", "WRITE") } ?: "UNKNOWN"
            val causes = generateSequence<Throwable>(error) { it.cause }.take(8).toList()
            val complexity = causes.filterIsInstance<JsonComplexityException>().firstOrNull()
            val code = when {
                complexity?.limit == "NODES" -> "STATE_NODES_LIMIT"
                complexity?.limit == "DEPTH" -> "STATE_DEPTH_LIMIT"
                complexity != null -> "STATE_COMPLEXITY_LIMIT"
                causes.any { it is AEADBadTagException } -> "AUTHENTICATION_FAILED"
                causes.any { it is UnrecoverableKeyException || it is InvalidKeyException ||
                    it is IllegalStateException && it.message == "Encrypted history key is unavailable" } -> "KEY_UNAVAILABLE"
                causes.any { it is IOException } -> "IO_ERROR"
                safeStage == "VALIDATE" -> "STATE_INVALID"
                safeStage == "RESTORE" -> "RESTORE_FAILED"
                safeStage == "WRITE" -> "WRITE_FAILED"
                else -> "READ_FAILED"
            }
            val message = when (safeStage) {
                "VALIDATE" -> "Saved history was decrypted but could not be validated. Existing data was preserved."
                "RESTORE" -> "Saved history was decrypted but could not be restored into monitoring. Existing data was preserved."
                "WRITE" -> "Stored history could not be saved. Existing data was preserved; recent changes may not survive restart."
                else -> when (code) {
                    "AUTHENTICATION_FAILED" -> "Stored history could not be authenticated. Existing data was preserved."
                    "KEY_UNAVAILABLE" -> "The key for stored history is unavailable. Existing data was preserved."
                    else -> "Stored history could not be read. Existing data was preserved."
                }
            }
            return StorageLoadFailure(safeStage, code, message)
        }
    }
}
