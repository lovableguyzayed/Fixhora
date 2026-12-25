package com.example.data.backup

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LockedFileTest {

  private val piece = LockedFile.PIECE_BYTES
  private val lockedPiece = piece + 16

  private fun bytes(size: Int) = ByteArray(size) { (it * 31 + it / 251).toByte() }

  private fun lock(content: ByteArray, password: String = "chai1234"): ByteArray {
    val out = ByteArrayOutputStream()
    LockedFile.lock(out, password, iterations = 10).use { it.write(content) }
    return out.toByteArray()
  }

  private fun unlock(file: ByteArray, password: String = "chai1234"): ByteArray =
    LockedFile.unlock(file.inputStream(), password).use { it.readBytes() }

  private fun assertDamaged(file: ByteArray) {
    assertThrows(CannotUnlockException::class.java) { unlock(file) }
  }

  @Test
  fun `the right password gives back exactly what went in, whatever its size`() {
    for (size in listOf(0, 1, piece - 1, piece, piece + 1, 3 * piece)) {
      assertArrayEquals("size $size", bytes(size), unlock(lock(bytes(size))))
    }
  }

  @Test
  fun `writing it a byte at a time makes no difference`() {
    val out = ByteArrayOutputStream()
    val content = bytes(piece + 5)
    LockedFile.lock(out, "chai1234", iterations = 10).use { locked -> content.forEach { locked.write(it.toInt()) } }
    assertArrayEquals(content, unlock(out.toByteArray()))
  }

  @Test
  fun `a wrong password opens nothing`() {
    val file = lock(bytes(100))
    assertThrows(CannotUnlockException::class.java) { unlock(file, "chai1235") }
    assertThrows(CannotUnlockException::class.java) { unlock(file, "") }
  }

  @Test
  fun `a password in Hindi works`() {
    assertArrayEquals(bytes(10), unlock(lock(bytes(10), "मेरी चाय 12"), "मेरी चाय 12"))
  }

  @Test
  fun `nothing readable is left in the file, and the same content never looks the same twice`() {
    val content = "9811122233 ".repeat(50).toByteArray()
    val file = lock(content)
    assertFalse("9811122233" in String(file, Charsets.ISO_8859_1))
    assertFalse(file.contentEquals(lock(content)))
  }

  @Test
  fun `a file that was cut short is refused, even where one piece ends`() {
    val file = lock(bytes(3 * piece))
    val header = LockedFile.HEADER_BYTES
    assertDamaged(file.copyOf(file.size - 1))
    assertDamaged(file.copyOf(header + 2 * lockedPiece))
    assertDamaged(file.copyOf(header + lockedPiece))
    assertDamaged(file.copyOf(header))
  }

  @Test
  fun `a file that was changed is refused, wherever the change is`() {
    val file = lock(bytes(2 * piece + 10))
    // The salt, the nonce, the first piece and the last byte.
    for (at in listOf(12, LockedFile.HEADER_BYTES - 1, LockedFile.HEADER_BYTES + 5, file.size - 1)) {
      assertDamaged(file.copyOf().also { it[at] = (it[at] + 1).toByte() })
    }
    assertDamaged(file + 0)
  }

  @Test
  fun `pieces that changed places are refused`() {
    val file = lock(bytes(3 * piece))
    val header = LockedFile.HEADER_BYTES
    val swapped = file.copyOf()
    file.copyInto(swapped, header, header + lockedPiece, header + 2 * lockedPiece)
    file.copyInto(swapped, header + lockedPiece, header, header + lockedPiece)
    assertDamaged(swapped)
  }

  @Test
  fun `what was written can be checked at once, and damage shows`() {
    val out = ByteArrayOutputStream()
    val content = bytes(piece + 9)
    val locked = LockedFile.lock(out, "chai1234", iterations = 10)
    locked.use { it.write(content) }
    val file = out.toByteArray()

    assertArrayEquals(content, locked.readBack(file.inputStream()).readBytes())
    for (at in listOf(12, file.size - 1)) {
      val damaged = file.copyOf().also { it[at] = (it[at] + 1).toByte() }
      assertThrows(CannotUnlockException::class.java) { locked.readBack(damaged.inputStream()).readBytes() }
    }
  }

  @Test
  fun `any other file is recognised as not ours`() {
    val absurd = lock(bytes(5)).also { it[8] = 0x7F }
    for (other in listOf(ByteArray(0), "FIXORAX1".toByteArray(), bytes(500), absurd)) {
      assertFalse(LockedFile.isLocked(other.inputStream()))
      assertThrows(NotLockedFileException::class.java) { unlock(other) }
    }
    assertTrue(LockedFile.isLocked(lock(bytes(5)).inputStream()))
  }
}
