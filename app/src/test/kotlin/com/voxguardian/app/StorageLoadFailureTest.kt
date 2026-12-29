package com.voxguardian.app

import java.io.IOException
import javax.crypto.AEADBadTagException
import org.junit.Assert.*
import org.junit.Test

class StorageLoadFailureTest {
    @Test fun decryptedStateValidationFailureIsNotReportedAsEncryptionFailure() {
        val failure = StorageLoadFailure.classify("VALIDATE", IllegalArgumentException("private device and setting payload"))
        assertEquals("VALIDATE", failure.stage)
        assertEquals("STATE_INVALID", failure.code)
        assertTrue(failure.message.contains("was decrypted"))
        assertFalse(failure.message.contains("private device"))
    }

    @Test fun complexityFailuresHaveFixedCodesWithoutPayloadDetails() {
        val nodes = StorageLoadFailure.classify("VALIDATE", JsonComplexityException("NODES"))
        val depth = StorageLoadFailure.classify("VALIDATE", JsonComplexityException("DEPTH"))
        assertEquals("STATE_NODES_LIMIT", nodes.code)
        assertEquals("STATE_DEPTH_LIMIT", depth.code)
        assertEquals("VALIDATE", nodes.stage)
    }

    @Test fun authenticationAndIoFailuresRemainDistinctAndPrivate() {
        val authentication = StorageLoadFailure.classify("READ", AEADBadTagException("private ciphertext details"))
        assertEquals("AUTHENTICATION_FAILED", authentication.code)
        assertTrue(authentication.message.contains("could not be authenticated"))
        assertFalse(authentication.message.contains("private ciphertext"))

        val io = StorageLoadFailure.classify("READ", IOException("private file path"))
        assertEquals("IO_ERROR", io.code)
        assertFalse(io.message.contains("private file path"))
    }

    @Test fun missingKeysWritesAndRestoreFailuresHaveFixedLabels() {
        val missing = StorageLoadFailure.classify("READ", IllegalStateException("Encrypted history key is unavailable"))
        assertEquals("KEY_UNAVAILABLE", missing.code)
        val write = StorageLoadFailure.classify("WRITE", IllegalStateException("private write detail"))
        assertEquals("WRITE_FAILED", write.code)
        assertTrue(write.message.contains("could not be saved"))
        val restore = StorageLoadFailure.classify("RESTORE", IllegalStateException("private restored record"))
        assertEquals("RESTORE_FAILED", restore.code)
        assertFalse(restore.message.contains("private restored record"))
    }
}
