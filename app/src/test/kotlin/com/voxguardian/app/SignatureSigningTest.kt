package com.voxguardian.app

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class SignatureSigningTest {
    private val gson = Gson()
    private fun pair(curve: String = "secp256r1"): KeyPair = KeyPairGenerator.getInstance("EC").run { initialize(ECGenParameterSpec(curve)); generateKeyPair() }
    private fun key(pair: KeyPair) = Base64.getEncoder().encodeToString(pair.public.encoded)
    private fun sign(payload: ByteArray, pair: KeyPair): ByteArray = Signature.getInstance("SHA256withECDSA").run {
        initSign(pair.private); update(payload); sign()
    }
    private fun envelope(payload: ByteArray, pair: KeyPair, signature: ByteArray = sign(payload, pair)): String = gson.toJson(linkedMapOf(
        "version" to 1, "payloadBase64" to Base64.getEncoder().encodeToString(payload), "signatureBase64" to Base64.getEncoder().encodeToString(signature)))

    @Test fun authenticPayloadReturnsExactlySignedUtf8Bytes() {
        val pair = pair()
        val payload = "{\n  \"version\": 1, \"rules\": []\n}\n".toByteArray()
        assertArrayEquals(payload, SignedDatabase.verify(envelope(payload, pair), key(pair)).toByteArray())
    }

    @Test fun tamperedPayloadFailsBeforeRulesParsing() {
        val pair = pair()
        val original = "{\"version\":1,\"rules\":[]}".toByteArray()
        val tampered = "{\"version\":1,\"rules\":[{}]}".toByteArray()
        assertThrows(IllegalArgumentException::class.java) { SignedDatabase.verify(envelope(tampered, pair, sign(original, pair)), key(pair)) }
    }

    @Test fun wrongPinnedKeyCannotVerifyUpdate() {
        val pair = pair()
        assertThrows(IllegalArgumentException::class.java) { SignedDatabase.verify(envelope("{}".toByteArray(), pair), key(pair())) }
    }

    @Test fun updateCannotCarryOrReplaceSigningKey() {
        val pair = pair()
        val raw = envelope("{}".toByteArray(), pair).dropLast(1) + ",\"publicKey\":\"${key(pair)}\"}"
        assertThrows(IllegalArgumentException::class.java) { SignedDatabase.verify(raw, key(pair)) }
    }

    @Test fun duplicateEnvelopeFieldsAreRejected() {
        val pair = pair()
        val raw = envelope("{}".toByteArray(), pair).dropLast(1) + ",\"version\":1}"
        assertThrows(IllegalArgumentException::class.java) { SignedDatabase.verify(raw, key(pair)) }
    }

    @Test fun malformedAndTrailingJsonAreRejected() {
        val pair = pair()
        val raw = envelope("{}".toByteArray(), pair)
        for (bad in listOf(raw + "{}", raw.replace("\"version\":1", "\"version\":\"1\""), raw.replace("\"version\":1", "\"version\":1.0"), "[]", "{\"version\":1}")) {
            assertThrows(IllegalArgumentException::class.java) { SignedDatabase.verify(bad, key(pair)) }
        }
    }

    @Test fun oversizedPayloadAndSignatureAreRejected() {
        val pair = pair()
        val payload = ByteArray(SignedDatabase.MAX_PAYLOAD_BYTES + 1) { 0x20 }
        assertThrows(IllegalArgumentException::class.java) { SignedDatabase.verify(envelope(payload, pair), key(pair)) }
        assertThrows(IllegalArgumentException::class.java) { SignedDatabase.verify(envelope("{}".toByteArray(), pair, ByteArray(81)), key(pair)) }
    }

    @Test fun oversizedEnvelopeIsRejectedBeforeJsonParsing() {
        val pair = pair()
        assertThrows(IllegalArgumentException::class.java) { SignedDatabase.verify(" ".repeat(SignedDatabase.MAX_ENVELOPE_BYTES + 1), key(pair)) }
    }

    @Test fun malformedSignatureAndNoncanonicalBase64AreRejected() {
        val pair = pair()
        val payload = "{}".toByteArray()
        assertThrows(IllegalArgumentException::class.java) { SignedDatabase.verify(envelope(payload, pair, ByteArray(70)), key(pair)) }
        val raw = gson.toJson(mapOf("version" to 1, "payloadBase64" to "e30", "signatureBase64" to Base64.getEncoder().encodeToString(sign(payload, pair))))
        assertThrows(IllegalArgumentException::class.java) { SignedDatabase.verify(raw, key(pair)) }
    }

    @Test fun validSignatureOverMalformedUtf8IsRejected() {
        val pair = pair()
        assertThrows(IllegalArgumentException::class.java) { SignedDatabase.verify(envelope(byteArrayOf(0xc3.toByte(), 0x28), pair), key(pair)) }
    }

    @Test fun p384AndNonPublicKeysAreRejected() {
        val p384 = pair("secp384r1")
        assertThrows(IllegalArgumentException::class.java) { SignedDatabase.normalizePublicKey(key(p384)) }
        val pair = pair()
        assertThrows(IllegalArgumentException::class.java) { SignedDatabase.normalizePublicKey(Base64.getEncoder().encodeToString(pair.private.encoded)) }
    }

    @Test fun canonicalPemAndDerHaveIdenticalStableFingerprint() {
        val pair = pair()
        val der = key(pair)
        val pem = "-----BEGIN PUBLIC KEY-----\n" + der.chunked(64).joinToString("\n") + "\n-----END PUBLIC KEY-----\n"
        assertEquals(der, SignedDatabase.normalizePublicKey(pem))
        assertEquals(SignedDatabase.publicKeyFingerprint(der), SignedDatabase.publicKeyFingerprint(pem))
        assertTrue(SignedDatabase.publicKeyFingerprint(der).matches(Regex("[0-9a-f]{64}")))
    }

    @Test fun signatureAuthenticationDoesNotSkipRuleSchemaValidation() {
        val pair = pair()
        val authenticated = SignedDatabase.verify(envelope("{\"version\":1,\"rules\":[{\"code\":\"anything\"}]}".toByteArray(), pair), key(pair))
        assertThrows(IllegalArgumentException::class.java) { SignatureEnvelope.import(authenticated) }
    }
}

