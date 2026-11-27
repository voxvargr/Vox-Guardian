package com.voxguardian.app

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.StringReader
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECFieldFp
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Offline data-only update authentication with a separately pinned P-256 public key.
 * The signature covers exactly the decoded payload bytes: no JSON reserialization, trimming,
 * newline conversion, Unicode normalization or rules parsing occurs before verification.
 * An envelope can never supply or replace the pinned public key.
 */
internal object SignedDatabase {
    const val MAX_PAYLOAD_BYTES = 256 * 1024
    const val MAX_ENVELOPE_BYTES = ((MAX_PAYLOAD_BYTES + 2) / 3) * 4 + 4096
    private const val MAX_SIGNATURE_BYTES = 80
    private const val MAX_KEY_TEXT = 4096
    private val fields = setOf("version", "payloadBase64", "signatureBase64")

    /** Returns the authenticated exact UTF-8 JSON payload; the caller must then validate its rule schema. */
    fun verify(envelopeJson: String, pinnedPublicKey: String): String {
        val key = parseKey(pinnedPublicKey)
        val envelope = readEnvelope(envelopeJson)
        val payload = decodeBase64(envelope.getValue("payloadBase64"), MAX_PAYLOAD_BYTES, "Payload")
        require(payload.isNotEmpty()) { "Signed payload is empty" }
        val signature = decodeBase64(envelope.getValue("signatureBase64"), MAX_SIGNATURE_BYTES, "Signature")
        require(signature.size in 8..MAX_SIGNATURE_BYTES) { "Invalid ECDSA signature length" }
        val verified = runCatching {
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(payload)
                verify(signature)
            }
        }.getOrDefault(false)
        require(verified) { "Signed database verification failed for the pinned key" }
        // Never silently replace malformed UTF-8; the returned text must represent the signed bytes.
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(payload)).toString()
        } catch (_: Exception) {
            throw IllegalArgumentException("Authenticated payload is not valid UTF-8")
        }
    }

    /** Canonical X.509 SubjectPublicKeyInfo Base64 for persistent user-confirmed pinning. */
    fun normalizePublicKey(input: String): String = Base64.getEncoder().encodeToString(parseKey(input).encoded)

    /** Fingerprint for out-of-band comparison. Never a key acquired from the signed update itself. */
    fun publicKeyFingerprint(input: String): String = MessageDigest.getInstance("SHA-256")
        .digest(parseKey(input).encoded).joinToString("") { "%02x".format(it) }

    private fun readEnvelope(json: String): Map<String, String> {
        require(json.length <= MAX_ENVELOPE_BYTES && json.toByteArray(Charsets.UTF_8).size <= MAX_ENVELOPE_BYTES) {
            "Signed database envelope exceeds its size limit"
        }
        try {
            JsonReader(StringReader(json)).use { reader ->
                reader.strictness = Strictness.STRICT
                require(reader.peek() == JsonToken.BEGIN_OBJECT) { "Signed database envelope must be an object" }
                reader.beginObject()
                val seen = mutableSetOf<String>()
                val result = mutableMapOf<String, String>()
                while (reader.hasNext()) {
                    val name = reader.nextName()
                    require(name in fields && seen.add(name)) { "Unknown or duplicate signed-envelope field" }
                    if (name == "version") {
                        require(reader.peek() == JsonToken.NUMBER && reader.nextString() == "1") { "Unsupported signed-envelope version" }
                    } else {
                        require(reader.peek() == JsonToken.STRING) { "Signed envelope fields must be Base64 strings" }
                        val value = reader.nextString()
                        val maximum = if (name == "payloadBase64") ((MAX_PAYLOAD_BYTES + 2) / 3) * 4 else ((MAX_SIGNATURE_BYTES + 2) / 3) * 4
                        require(value.length <= maximum) { "Signed envelope field exceeds its size limit" }
                        result[name] = value
                    }
                }
                reader.endObject()
                require(seen == fields && reader.peek() == JsonToken.END_DOCUMENT) { "Signed envelope requires exactly version, payloadBase64 and signatureBase64" }
                return result
            }
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (_: Exception) {
            throw IllegalArgumentException("Invalid signed database envelope JSON")
        }
    }

    private fun decodeBase64(text: String, maximum: Int, label: String): ByteArray {
        require(text.length <= ((maximum + 2) / 3) * 4) { "$label exceeds its size limit" }
        val bytes = try { Base64.getDecoder().decode(text) } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("$label is not canonical Base64")
        }
        require(bytes.size <= maximum && Base64.getEncoder().encodeToString(bytes) == text) { "$label is not canonical bounded Base64" }
        return bytes
    }

    private fun parseKey(input: String): ECPublicKey {
        require(input.length in 1..MAX_KEY_TEXT) { "Pinned public key is missing or too large" }
        val trimmed = input.trim()
        val base64 = if (trimmed.startsWith("-----BEGIN PUBLIC KEY-----")) {
            require(trimmed.endsWith("-----END PUBLIC KEY-----")) { "Expected an X.509 PUBLIC KEY PEM block" }
            trimmed.removePrefix("-----BEGIN PUBLIC KEY-----").removeSuffix("-----END PUBLIC KEY-----")
                .filterNot { it == '\r' || it == '\n' || it == ' ' || it == '\t' }
        } else trimmed
        val der = decodeBase64(base64, 1024, "Public key")
        val key = try { KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(der)) as? ECPublicKey } catch (_: Exception) { null }
        require(key != null) { "Pinned key must be an X.509 EC public key" }
        val expected = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
            .getParameterSpec(ECParameterSpec::class.java)
        val actual = key.params
        require(actual.curve == expected.curve && actual.generator == expected.generator && actual.order == expected.order && actual.cofactor == expected.cofactor) {
            "Pinned EC key must use the P-256 curve"
        }
        val prime = (actual.curve.field as ECFieldFp).p
        val x = key.w.affineX
        val y = key.w.affineY
        require(x != null && y != null && x >= BigInteger.ZERO && y >= BigInteger.ZERO && x < prime && y < prime &&
            y.multiply(y).mod(prime) == x.multiply(x).multiply(x).add(actual.curve.a.multiply(x)).add(actual.curve.b).mod(prime)) {
            "Pinned EC public point is invalid"
        }
        require(der.contentEquals(key.encoded)) { "Public key encoding must be canonical X.509 DER" }
        return key
    }
}
