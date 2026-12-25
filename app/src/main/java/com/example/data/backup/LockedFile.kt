package com.example.data.backup

import com.example.data.security.PasswordHasher
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The password is wrong, or the file has been cut short or changed. The two look the same. */
class CannotUnlockException(cause: Throwable? = null) : IOException("Wrong password, or a damaged file", cause)

/** This was never written by [LockedFile]. */
class NotLockedFileException : IOException("Not a file locked by this app")

/**
 * A file that opens only with the password it was made with.
 *
 * AES-256-GCM over 64 KB pieces, with the key derived from the password. In pieces because Android
 * holds a whole GCM message in memory before giving any of it back, and a copy with photos can be
 * larger than that memory. Each piece is sealed with its place in the file and with whether it is the
 * last, so pieces cannot be swapped or dropped without it showing.
 *
 * Layout: magic, iterations, salt, nonce prefix, then the pieces. Free of Android imports, so it can
 * be tested on a plain JVM.
 */
object LockedFile {

  /** Three times a sign-in's: whoever gets hold of the file can guess at it for as long as they like. */
  const val ITERATIONS = 3 * PasswordHasher.ITERATIONS

  internal const val PIECE_BYTES = 64 * 1024
  private const val TAG_BYTES = 16
  private const val SALT_BYTES = 16
  private const val NONCE_PREFIX_BYTES = 7
  private val MAGIC = "FIXORAX1".toByteArray(Charsets.US_ASCII)
  internal val HEADER_BYTES = MAGIC.size + Int.SIZE_BYTES + SALT_BYTES + NONCE_PREFIX_BYTES

  /** A file that asks for more is not ours, and would keep the phone busy for minutes. */
  private const val MAX_ITERATIONS = 100 * PasswordHasher.ITERATIONS

  /** What is written to the result ends up locked in [out]. Closing it finishes the file. */
  fun lock(out: OutputStream, password: String, iterations: Int = ITERATIONS): LockingStream {
    val random = ByteArray(SALT_BYTES + NONCE_PREFIX_BYTES).also { SecureRandom().nextBytes(it) }
    val header = ByteBuffer.allocate(HEADER_BYTES).put(MAGIC).putInt(iterations).put(random).array()
    val key = keyFor(password, header)
    out.write(header)
    return LockingStream(out, header, key)
  }

  /**
   * What was locked in [input]. Reading throws [CannotUnlockException] when the password is wrong; the
   * content is only known to be complete once it has been read to the end.
   */
  fun unlock(input: InputStream, password: String): InputStream {
    val header = input.readUpTo(HEADER_BYTES)
    if (!isHeader(header)) throw NotLockedFileException()
    // No key can be made from nothing, and nothing is ever locked with it.
    if (password.isEmpty()) throw CannotUnlockException()
    return UnlockingStream(input, Pieces(header, keyFor(password, header)))
  }

  /** Whether [input] starts like a locked file. */
  fun isLocked(input: InputStream): Boolean = isHeader(input.readUpTo(HEADER_BYTES))

  private fun isHeader(bytes: ByteArray): Boolean =
    bytes.size == HEADER_BYTES &&
      bytes.copyOf(MAGIC.size).contentEquals(MAGIC) &&
      ByteBuffer.wrap(bytes, MAGIC.size, Int.SIZE_BYTES).int in 1..MAX_ITERATIONS

  /** Takes seconds on a slow phone, which is what makes guessing passwords expensive. */
  private fun keyFor(password: String, header: ByteArray): SecretKeySpec {
    val fields = ByteBuffer.wrap(header, MAGIC.size, header.size - MAGIC.size)
    val iterations = fields.int
    val salt = ByteArray(SALT_BYTES).also { fields.get(it) }
    return SecretKeySpec(PasswordHasher.deriveKey(password, salt, iterations), "AES")
  }

  private class Pieces(private val header: ByteArray, private val key: SecretKeySpec) {
    private val noncePrefix = header.copyOfRange(HEADER_BYTES - NONCE_PREFIX_BYTES, HEADER_BYTES)
    private var next = 0

    fun lock(piece: ByteArray, length: Int, last: Boolean): ByteArray = run(Cipher.ENCRYPT_MODE, piece, length, last)

    fun unlock(piece: ByteArray, last: Boolean): ByteArray = run(Cipher.DECRYPT_MODE, piece, piece.size, last)

    private fun run(mode: Int, piece: ByteArray, length: Int, last: Boolean): ByteArray {
      check(next >= 0) { "Too many pieces" }
      val nonce = ByteBuffer.allocate(12).put(noncePrefix).putInt(next++).put(if (last) 1 else 0).array()
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(mode, key, GCMParameterSpec(TAG_BYTES * 8, nonce))
      cipher.updateAAD(header)
      return cipher.doFinal(piece, 0, length)
    }
  }

  class LockingStream internal constructor(
    private val out: OutputStream,
    private val header: ByteArray,
    private val key: SecretKeySpec,
  ) : OutputStream() {
    private val pieces = Pieces(header, key)
    private val piece = ByteArray(PIECE_BYTES)
    private var filled = 0
    private var closed = false

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(b: ByteArray, off: Int, len: Int) {
      var from = off
      var left = len
      while (left > 0) {
        // Only once more is known to follow: the last piece has to be marked as the last.
        if (filled == PIECE_BYTES) finishPiece(last = false)
        val count = minOf(left, PIECE_BYTES - filled)
        b.copyInto(piece, filled, from, from + count)
        filled += count
        from += count
        left -= count
      }
    }

    private fun finishPiece(last: Boolean) {
      out.write(pieces.lock(piece, filled, last))
      filled = 0
    }

    override fun flush() = out.flush()

    override fun close() {
      if (closed) return
      closed = true
      out.use { finishPiece(last = true) }
    }

    /** The finished file opened again to check it, without working out the key a second time. */
    fun readBack(input: InputStream): InputStream {
      if (!input.readUpTo(HEADER_BYTES).contentEquals(header)) throw CannotUnlockException()
      return UnlockingStream(input, Pieces(header, key))
    }
  }

  private class UnlockingStream(private val source: InputStream, private val pieces: Pieces) : InputStream() {
    private var upcoming = source.readUpTo(PIECE_BYTES + TAG_BYTES)
    private var open = ByteArray(0)
    private var position = 0
    private var finished = false

    override fun read(): Int {
      val one = ByteArray(1)
      return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
      if (len == 0) return 0
      while (position == open.size) if (!openNext()) return -1
      val count = minOf(len, open.size - position)
      open.copyInto(b, off, position, position + count)
      position += count
      return count
    }

    private fun openNext(): Boolean {
      if (finished) return false
      val piece = upcoming
      upcoming = source.readUpTo(PIECE_BYTES + TAG_BYTES)
      finished = upcoming.isEmpty()
      open =
        try {
          pieces.unlock(piece, last = finished)
        } catch (e: GeneralSecurityException) {
          throw CannotUnlockException(e)
        }
      position = 0
      return true
    }

    override fun close() = source.close()
  }

  /** Up to [count] bytes; fewer only at the end of the stream. */
  private fun InputStream.readUpTo(count: Int): ByteArray {
    val bytes = ByteArray(count)
    var filled = 0
    while (filled < count) {
      val read = read(bytes, filled, count - filled)
      if (read < 0) break
      filled += read
    }
    return if (filled == count) bytes else bytes.copyOf(filled)
  }
}
