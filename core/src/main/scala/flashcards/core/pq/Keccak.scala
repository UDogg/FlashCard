package flashcards.core.pq

/**
 * SHA-3 and SHAKE (NIST FIPS 202), the hash functions ML-KEM is built on.
 * Plain Scala so the browser, the desktop app and the command-line tool share one implementation.
 */
object Keccak:
  private val RC: Array[Long] = Array(
    0x0000000000000001L, 0x0000000000008082L, 0x800000000000808aL, 0x8000000080008000L,
    0x000000000000808bL, 0x0000000080000001L, 0x8000000080008081L, 0x8000000000008009L,
    0x000000000000008aL, 0x0000000000000088L, 0x0000000080008009L, 0x000000008000000aL,
    0x000000008000808bL, 0x800000000000008bL, 0x8000000000008089L, 0x8000000000008003L,
    0x8000000000008002L, 0x8000000000000080L, 0x000000000000800aL, 0x800000008000000aL,
    0x8000000080008081L, 0x8000000000008080L, 0x0000000080000001L, 0x8000000080008008L
  )
  // rotation offsets and lane permutation (pi) in the order the rho-pi step visits them
  private val Rot: Array[Int] = Array(1, 3, 6, 10, 15, 21, 28, 36, 45, 55, 2, 14, 27, 41, 56, 8, 25, 43, 62, 18, 39, 61, 20, 44)
  private val Pi: Array[Int]  = Array(10, 7, 11, 17, 18, 3, 5, 16, 8, 21, 24, 4, 15, 23, 19, 13, 12, 2, 20, 14, 22, 9, 6, 1)

  /** Keccak-f[1600] on 25 lanes, in place. */
  def permute(a: Array[Long]): Unit =
    val c = new Array[Long](5)
    var round = 0
    while round < 24 do
      // theta
      var x = 0
      while x < 5 do
        c(x) = a(x) ^ a(x + 5) ^ a(x + 10) ^ a(x + 15) ^ a(x + 20)
        x += 1
      x = 0
      while x < 5 do
        val d = c((x + 4) % 5) ^ java.lang.Long.rotateLeft(c((x + 1) % 5), 1)
        var y = 0
        while y < 25 do
          a(y + x) ^= d
          y += 5
        x += 1
      // rho and pi
      var cur = a(1)
      var i = 0
      while i < 24 do
        val j = Pi(i)
        val t = a(j)
        a(j) = java.lang.Long.rotateLeft(cur, Rot(i))
        cur = t
        i += 1
      // chi
      var y = 0
      while y < 25 do
        val a0 = a(y); val a1 = a(y + 1); val a2 = a(y + 2); val a3 = a(y + 3); val a4 = a(y + 4)
        a(y) = a0 ^ (~a1 & a2)
        a(y + 1) = a1 ^ (~a2 & a3)
        a(y + 2) = a2 ^ (~a3 & a4)
        a(y + 3) = a3 ^ (~a4 & a0)
        a(y + 4) = a4 ^ (~a0 & a1)
        y += 5
      // iota
      a(0) ^= RC(round)
      round += 1

  /** An absorbing-then-squeezing sponge. `rate` in bytes; `pad` is 0x06 for SHA-3, 0x1F for SHAKE. */
  final class Sponge(rate: Int, pad: Byte):
    private val state = new Array[Long](25)
    private val buf   = new Array[Byte](rate)
    private var pos   = 0
    private var squeezing = false

    private def xorBlock(): Unit =
      var i = 0
      while i < rate do
        state(i >> 3) ^= (buf(i) & 0xffL) << (8 * (i & 7))
        i += 1

    def absorb(data: Array[Byte]): this.type =
      require(!squeezing, "absorb after squeeze")
      var i = 0
      while i < data.length do
        buf(pos) = data(i)
        pos += 1
        i += 1
        if pos == rate then
          xorBlock(); permute(state); pos = 0
      this

    private def finish(): Unit =
      java.util.Arrays.fill(buf, pos, rate, 0.toByte)
      buf(pos) = (buf(pos) ^ pad).toByte
      buf(rate - 1) = (buf(rate - 1) ^ 0x80).toByte
      xorBlock()
      permute(state)
      pos = 0
      squeezing = true

    /** Next `n` output bytes (may be called repeatedly, as SampleNTT does). */
    def squeeze(n: Int): Array[Byte] =
      if !squeezing then finish()
      val out = new Array[Byte](n)
      var i = 0
      while i < n do
        if pos == rate then
          permute(state); pos = 0
        out(i) = (state(pos >> 3) >>> (8 * (pos & 7))).toByte
        pos += 1
        i += 1
      out

  def sha3_256(data: Array[Byte]*): Array[Byte] = { val s = new Sponge(136, 0x06); data.foreach(s.absorb); s.squeeze(32) }
  def sha3_512(data: Array[Byte]*): Array[Byte] = { val s = new Sponge(72, 0x06); data.foreach(s.absorb); s.squeeze(64) }
  def shake128(n: Int, data: Array[Byte]*): Array[Byte] = { val s = new Sponge(168, 0x1f); data.foreach(s.absorb); s.squeeze(n) }
  def shake256(n: Int, data: Array[Byte]*): Array[Byte] = { val s = new Sponge(136, 0x1f); data.foreach(s.absorb); s.squeeze(n) }
  def shake128Stream(data: Array[Byte]*): Sponge = { val s = new Sponge(168, 0x1f); data.foreach(s.absorb); s }
