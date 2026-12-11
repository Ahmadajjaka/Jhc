package com.ahmadajjaka.sahheh.data

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-based authenticated encryption for portable local backups.
 * Format: 7-byte magic + 16-byte salt + 12-byte IV + AES-GCM ciphertext/tag.
 */
object BackupCipher {
    private val magic = byteArrayOf(0x53, 0x41, 0x48, 0x48, 0x45, 0x48, 0x31)
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val ITERATIONS = 210_000
    private const val TAG_BITS = 128

    fun encrypt(plainText: ByteArray, password: CharArray): ByteArray {
        require(password.size >= 8) { "كلمة المرور يجب ألا تقل عن 8 أحرف." }
        val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
        val iv = ByteArray(IV_BYTES).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt), GCMParameterSpec(TAG_BITS, iv))
        val encrypted = cipher.doFinal(plainText)
        return ByteBuffer.allocate(magic.size + salt.size + iv.size + encrypted.size)
            .put(magic).put(salt).put(iv).put(encrypted).array()
    }

    fun decrypt(payload: ByteArray, password: CharArray): ByteArray {
        require(password.isNotEmpty()) { "أدخل كلمة مرور النسخة الاحتياطية." }
        val headerSize = magic.size + SALT_BYTES + IV_BYTES
        require(payload.size > headerSize + 16) { "ملف النسخة غير صالح أو تالف." }
        val buffer = ByteBuffer.wrap(payload)
        val foundMagic = ByteArray(magic.size).also(buffer::get)
        require(foundMagic.contentEquals(magic)) { "صيغة الملف غير معروفة؛ اختر نسخة صَحّح المشفّرة." }
        val salt = ByteArray(SALT_BYTES).also(buffer::get)
        val iv = ByteArray(IV_BYTES).also(buffer::get)
        val encrypted = ByteArray(buffer.remaining()).also(buffer::get)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt), GCMParameterSpec(TAG_BITS, iv))
        return try {
            cipher.doFinal(encrypted)
        } catch (error: AEADBadTagException) {
            throw IllegalArgumentException("كلمة المرور غير صحيحة أو أن الملف تعرض للتعديل.", error)
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, ITERATIONS, KEY_BITS)
        return try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
            SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
