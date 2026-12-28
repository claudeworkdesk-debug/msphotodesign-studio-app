package pl.msphotodesign.studio.ops

import java.security.MessageDigest
import java.security.SecureRandom

/** PIN trybu kiosk: 4 cyfry, przechowywane jako SHA-256 z losową solą (nigdy jawnie). */
object PinLock {
    fun isValid(pin: String) = pin.length == 4 && pin.all { it in '0'..'9' }

    fun newSalt(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.toHex()

    fun hash(pin: String, salt: String): String =
        MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray(Charsets.UTF_8)).toHex()

    fun verify(pin: String, salt: String?, hash: String?): Boolean {
        if (salt == null || hash == null) return false
        return MessageDigest.isEqual(hash(pin, salt).toByteArray(), hash.toByteArray())
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
