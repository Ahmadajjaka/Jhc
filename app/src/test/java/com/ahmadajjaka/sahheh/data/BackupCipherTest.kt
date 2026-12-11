package com.ahmadajjaka.sahheh.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupCipherTest {
    @Test
    fun encryptThenDecryptReturnsOriginalBytes() {
        val original = """{"students":[{"name":"اختبار"}]}""".toByteArray(Charsets.UTF_8)
        val encrypted = BackupCipher.encrypt(original, "correct horse battery".toCharArray())
        assertNotEquals(original.toList(), encrypted.toList())
        assertArrayEquals(original, BackupCipher.decrypt(encrypted, "correct horse battery".toCharArray()))
    }

    @Test
    fun wrongPasswordIsRejected() {
        val encrypted = BackupCipher.encrypt("private data".toByteArray(), "password-123".toCharArray())
        assertThrows(IllegalArgumentException::class.java) {
            BackupCipher.decrypt(encrypted, "wrong-password".toCharArray())
        }
    }

    @Test
    fun modifiedCiphertextIsRejected() {
        val encrypted = BackupCipher.encrypt("private data".toByteArray(), "password-123".toCharArray())
        encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 1).toByte()
        assertThrows(IllegalArgumentException::class.java) {
            BackupCipher.decrypt(encrypted, "password-123".toCharArray())
        }
    }

    @Test
    fun shortPasswordIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupCipher.encrypt(byteArrayOf(1, 2, 3), "short".toCharArray())
        }
    }
}
