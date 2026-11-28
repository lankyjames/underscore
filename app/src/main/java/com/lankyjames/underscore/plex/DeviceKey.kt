package com.lankyjames.underscore.plex

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.Base64

/**
 * This device's Plex signing key: RSA-2048 in the Android Keystore (hardware-backed on the
 * Shield; the private key can't be exported). Plex accepts `RS256` device JWTs as well as
 * `EdDSA`; Android 11 has no Ed25519 in the platform, so RSA keeps the key out of app memory.
 */
class DeviceKey {

    private val keyStore by lazy { KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) } }

    /** Public key as a JWK, with `kid` set to its RFC 7638 thumbprint. */
    suspend fun publicJwk(): JsonObject = withContext(Dispatchers.IO) {
        val (n, e) = publicParts(keys().second)
        buildJsonObject {
            put("kty", "RSA")
            put("n", n)
            put("e", e)
            put("kid", thumbprint(n, e))
            put("alg", ALG)
            put("use", "sig")
        }
    }

    /** Signs [claims] as a compact JWT with header `{kid, alg: RS256, typ: JWT}`. */
    suspend fun signJwt(claims: JsonObject): String = withContext(Dispatchers.IO) {
        val (privateKey, publicKey) = keys()
        val (n, e) = publicParts(publicKey)
        val header = buildJsonObject {
            put("kid", thumbprint(n, e))
            put("alg", ALG)
            put("typ", "JWT")
        }
        val signingInput = "${b64u(header.toString().toByteArray())}.${b64u(claims.toString().toByteArray())}"
        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign(privateKey)
            update(signingInput.toByteArray(Charsets.US_ASCII))
            sign()
        }
        "$signingInput.${b64u(signature)}"
    }

    /** Forget the key (on sign-out), so the next link registers a fresh one. */
    suspend fun delete() = withContext(Dispatchers.IO) {
        if (keyStore.containsAlias(ALIAS)) keyStore.deleteEntry(ALIAS)
    }

    private fun keys(): Pair<PrivateKey, RSAPublicKey> {
        (keyStore.getEntry(ALIAS, null) as? KeyStore.PrivateKeyEntry)?.let {
            return it.privateKey to (it.certificate.publicKey as RSAPublicKey)
        }
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, ANDROID_KEYSTORE)
        generator.initialize(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .build(),
        )
        val pair = generator.generateKeyPair()
        return pair.private to (pair.public as RSAPublicKey)
    }

    private fun publicParts(key: RSAPublicKey): Pair<String, String> =
        b64u(unsigned(key.modulus)) to b64u(unsigned(key.publicExponent))

    /** RFC 7638: SHA-256 over the required members in lexicographic order, no whitespace. */
    private fun thumbprint(n: String, e: String): String =
        b64u(MessageDigest.getInstance("SHA-256").digest("""{"e":"$e","kty":"RSA","n":"$n"}""".toByteArray()))

    /** BigInteger.toByteArray() adds a leading 0x00 sign byte that JWK encoding must omit. */
    private fun unsigned(value: BigInteger): ByteArray =
        value.toByteArray().let { if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "plex_device_rsa"
        const val ALG = "RS256"
    }
}

internal fun b64u(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

/** Claims for a device JWT: `aud`/`iss` always, plus `nonce` and `scope` when refreshing. */
internal fun deviceClaims(clientIdentifier: String, nonce: String? = null, scope: String? = null): JsonObject {
    val now = System.currentTimeMillis() / 1000
    return buildJsonObject {
        if (nonce != null) put("nonce", nonce)
        if (scope != null) put("scope", scope)
        put("aud", "plex.tv")
        put("iss", clientIdentifier)
        put("iat", now)
        put("exp", now + 300)
    }
}

/** Reads `exp` (epoch seconds) from a JWT payload without verifying it; null if not a JWT. */
internal fun jwtExpiry(token: String): Long? = runCatching {
    val payload = token.split('.').takeIf { it.size == 3 }?.get(1) ?: return null
    val json = PlexJson.parseToJsonElement(String(Base64.getUrlDecoder().decode(payload))) as JsonObject
    json["exp"]?.toString()?.toLongOrNull()
}.getOrNull()
