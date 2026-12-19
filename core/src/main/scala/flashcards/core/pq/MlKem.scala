package flashcards.core.pq

/**
 * ML-KEM-768, the module-lattice key-encapsulation mechanism of NIST FIPS 203 (August 2024),
 * written from the standard's algorithms (numbers in the comments refer to it).
 *
 * Sizes: encapsulation key 1184 bytes, decapsulation key 2400 bytes, ciphertext 1088 bytes,
 * shared secret 32 bytes. A key pair is fully determined by its 64-byte seed `d ‖ z`, which is
 * what FlashVault stores (encrypted) instead of the 2400-byte decapsulation key.
 *
 * Callers supply randomness (`seed`, `m`) so the same code runs on the JVM and in the browser;
 * use a cryptographically secure generator.
 */
object MlKem:
  final val N   = 256
  final val Q   = 3329
  final val K   = 3
  final val Eta1 = 2
  final val Eta2 = 2
  final val Du  = 10
  final val Dv  = 4

  final val EncapsulationKeyBytes = 384 * K + 32          // 1184
  final val DecapsulationKeyBytes = 768 * K + 96          // 2400
  final val CiphertextBytes       = 32 * (Du * K + Dv)    // 1088
  final val SharedSecretBytes     = 32
  final val SeedBytes             = 64

  final case class KeyPair(encapsulationKey: Array[Byte], decapsulationKey: Array[Byte])

  // ---- 4.3 the number-theoretic transform -------------------------------------------------------

  private def bitRev7(i: Int): Int =
    var r = 0
    var x = i
    var b = 0
    while b < 7 do
      r = (r << 1) | (x & 1)
      x >>= 1
      b += 1
    r

  private def powMod(base: Int, e: Int): Int =
    var r = 1L
    var b = base.toLong
    var n = e
    while n > 0 do
      if (n & 1) == 1 then r = r * b % Q
      b = b * b % Q
      n >>= 1
    r.toInt

  /** ζ^BitRev7(i), ζ = 17 (Appendix A). */
  private val Zetas: Array[Int] = Array.tabulate(128)(i => powMod(17, bitRev7(i)))
  /** ζ^(2·BitRev7(i)+1), the base-case multiplication constants. */
  private val Gammas: Array[Int] = Array.tabulate(128)(i => powMod(17, 2 * bitRev7(i) + 1))

  private inline def red(x: Int): Int = { val r = x % Q; if r < 0 then r + Q else r }

  /** Algorithm 9. */
  private def ntt(f0: Array[Int]): Array[Int] =
    val f = f0.clone()
    var i = 1
    var len = 128
    while len >= 2 do
      var start = 0
      while start < N do
        val zeta = Zetas(i)
        i += 1
        var j = start
        while j < start + len do
          val t = red(zeta * f(j + len))
          f(j + len) = red(f(j) - t)
          f(j) = red(f(j) + t)
          j += 1
        start += 2 * len
      len >>= 1
    f

  /** Algorithm 10. */
  private def nttInv(f0: Array[Int]): Array[Int] =
    val f = f0.clone()
    var i = 127
    var len = 2
    while len <= 128 do
      var start = 0
      while start < N do
        val zeta = Zetas(i)
        i -= 1
        var j = start
        while j < start + len do
          val t = f(j)
          f(j) = red(t + f(j + len))
          f(j + len) = red(zeta * red(f(j + len) - t))
          j += 1
        start += 2 * len
      len <<= 1
    var j = 0
    while j < N do
      f(j) = red(f(j) * 3303)
      j += 1
    f

  /** Algorithms 11 and 12. */
  private def mulNtt(f: Array[Int], g: Array[Int]): Array[Int] =
    val h = new Array[Int](N)
    var i = 0
    while i < 128 do
      val a0 = f(2 * i); val a1 = f(2 * i + 1); val b0 = g(2 * i); val b1 = g(2 * i + 1)
      h(2 * i) = red(a0 * b0 + red(a1 * b1) * Gammas(i))
      h(2 * i + 1) = red(a0 * b1 + a1 * b0)
      i += 1
    h

  private def add(a: Array[Int], b: Array[Int]): Array[Int] = Array.tabulate(N)(i => red(a(i) + b(i)))
  private def sub(a: Array[Int], b: Array[Int]): Array[Int] = Array.tabulate(N)(i => red(a(i) - b(i)))

  // ---- 4.2.1 encoding, compression ---------------------------------------------------------------

  /** Algorithm 5: 256 d-bit integers, little-endian bit order. */
  private def byteEncode(d: Int, f: Array[Int]): Array[Byte] =
    val out = new Array[Byte](32 * d)
    var acc = 0L
    var bits = 0
    var o = 0
    var i = 0
    while i < N do
      acc |= (f(i).toLong & ((1L << d) - 1)) << bits
      bits += d
      while bits >= 8 do
        out(o) = acc.toByte
        o += 1
        acc >>>= 8
        bits -= 8
      i += 1
    out

  /** Algorithm 6 (for d = 12 the values are reduced mod q). */
  private def byteDecode(d: Int, b: Array[Byte], off: Int = 0): Array[Int] =
    val f = new Array[Int](N)
    var acc = 0L
    var bits = 0
    var p = off
    var i = 0
    val mask = (1L << d) - 1
    while i < N do
      while bits < d do
        acc |= (b(p) & 0xffL) << bits
        p += 1
        bits += 8
      val v = (acc & mask).toInt
      f(i) = if d == 12 then v % Q else v
      acc >>>= d
      bits -= d
      i += 1
    f

  /** Compress_d: round(2^d / q · x) mod 2^d (4.2.1). */
  private def compress(d: Int, f: Array[Int]): Array[Int] =
    Array.tabulate(N)(i => (((f(i).toLong << (d + 1)) + Q) / (2L * Q)).toInt & ((1 << d) - 1))

  /** Decompress_d: round(q / 2^d · y). */
  private def decompress(d: Int, f: Array[Int]): Array[Int] =
    Array.tabulate(N)(i => ((f(i).toLong * Q + (1L << (d - 1))) >> d).toInt)

  // ---- 4.2.2 sampling ----------------------------------------------------------------------------

  /** Algorithm 7: a uniform polynomial in NTT form from SHAKE128(ρ ‖ j ‖ i). */
  private def sampleNtt(rho: Array[Byte], j: Int, i: Int): Array[Int] =
    val xof = Keccak.shake128Stream(rho, Array(j.toByte, i.toByte))
    val a = new Array[Int](N)
    var n = 0
    while n < N do
      val c = xof.squeeze(3)
      val d1 = (c(0) & 0xff) + 256 * (c(1) & 0x0f)
      val d2 = ((c(1) & 0xff) >> 4) + 16 * (c(2) & 0xff)
      if d1 < Q then { a(n) = d1; n += 1 }
      if d2 < Q && n < N then { a(n) = d2; n += 1 }
    a

  /** Algorithm 8: centred binomial distribution from 64·η bytes. */
  private def sampleCbd(eta: Int, b: Array[Byte]): Array[Int] =
    def bit(k: Int): Int = (b(k >> 3) >> (k & 7)) & 1
    Array.tabulate(N) { i =>
      var x = 0
      var y = 0
      var j = 0
      while j < eta do
        x += bit(2 * i * eta + j)
        y += bit(2 * i * eta + eta + j)
        j += 1
      red(x - y)
    }

  private def prf(eta: Int, s: Array[Byte], n: Int): Array[Byte] = Keccak.shake256(64 * eta, s, Array(n.toByte))

  private def matrix(rho: Array[Byte]): Array[Array[Array[Int]]] =
    Array.tabulate(K, K)((i, j) => sampleNtt(rho, j, i))

  // ---- 5 K-PKE ----------------------------------------------------------------------------------

  /** Algorithm 13. */
  private def pkeKeyGen(d: Array[Byte]): (Array[Byte], Array[Byte]) =
    val g = Keccak.sha3_512(d, Array(K.toByte))
    val rho = g.take(32)
    val sigma = g.drop(32)
    val a = matrix(rho)
    var n = 0
    val s = Array.tabulate(K) { _ => val p = sampleCbd(Eta1, prf(Eta1, sigma, n)); n += 1; p }
    val e = Array.tabulate(K) { _ => val p = sampleCbd(Eta1, prf(Eta1, sigma, n)); n += 1; p }
    val sHat = s.map(ntt)
    val eHat = e.map(ntt)
    val tHat = Array.tabulate(K) { i =>
      var acc = eHat(i)
      var j = 0
      while j < K do
        acc = add(acc, mulNtt(a(i)(j), sHat(j)))
        j += 1
      acc
    }
    val ek = tHat.flatMap(byteEncode(12, _)) ++ rho
    val dk = sHat.flatMap(byteEncode(12, _))
    (ek, dk)

  /** Algorithm 14. */
  private def pkeEncrypt(ek: Array[Byte], m: Array[Byte], r: Array[Byte]): Array[Byte] =
    val tHat = Array.tabulate(K)(i => byteDecode(12, ek, 384 * i))
    val rho = ek.slice(384 * K, 384 * K + 32)
    val a = matrix(rho)
    var n = 0
    val y = Array.tabulate(K) { _ => val p = sampleCbd(Eta1, prf(Eta1, r, n)); n += 1; p }
    val e1 = Array.tabulate(K) { _ => val p = sampleCbd(Eta2, prf(Eta2, r, n)); n += 1; p }
    val e2 = sampleCbd(Eta2, prf(Eta2, r, n))
    val yHat = y.map(ntt)
    val u = Array.tabulate(K) { i =>
      var acc = new Array[Int](N)
      var j = 0
      while j < K do
        acc = add(acc, mulNtt(a(j)(i), yHat(j)))
        j += 1
      add(nttInv(acc), e1(i))
    }
    val mu = decompress(1, byteDecode(1, m))
    var tv = new Array[Int](N)
    var j = 0
    while j < K do
      tv = add(tv, mulNtt(tHat(j), yHat(j)))
      j += 1
    val v = add(add(nttInv(tv), e2), mu)
    u.flatMap(p => byteEncode(Du, compress(Du, p))) ++ byteEncode(Dv, compress(Dv, v))

  /** Algorithm 15. */
  private def pkeDecrypt(dk: Array[Byte], c: Array[Byte]): Array[Byte] =
    val u = Array.tabulate(K)(i => decompress(Du, byteDecode(Du, c, 32 * Du * i)))
    val v = decompress(Dv, byteDecode(Dv, c, 32 * Du * K))
    val sHat = Array.tabulate(K)(i => byteDecode(12, dk, 384 * i))
    var acc = new Array[Int](N)
    var i = 0
    while i < K do
      acc = add(acc, mulNtt(sHat(i), ntt(u(i))))
      i += 1
    val w = sub(v, nttInv(acc))
    byteEncode(1, compress(1, w))

  // ---- 6 ML-KEM ---------------------------------------------------------------------------------

  /** Algorithm 16, ML-KEM.KeyGen_internal(d, z). */
  def keyGenInternal(d: Array[Byte], z: Array[Byte]): KeyPair =
    require(d.length == 32 && z.length == 32, "d and z are 32 bytes each")
    val (ek, dkPke) = pkeKeyGen(d)
    KeyPair(ek, dkPke ++ ek ++ Keccak.sha3_256(ek) ++ z)

  /** A key pair from its 64-byte seed `d ‖ z` (the seed format of FIPS 203 §7.1). */
  def keyGen(seed: Array[Byte]): KeyPair =
    require(seed.length == SeedBytes, "the seed is 64 bytes")
    keyGenInternal(seed.take(32), seed.drop(32))

  /** The encapsulation-key check of §7.2: right length, and every coefficient already reduced mod q. */
  def checkEncapsulationKey(ek: Array[Byte]): Boolean =
    ek.length == EncapsulationKeyBytes && (0 until K).forall { i =>
      val part = ek.slice(384 * i, 384 * (i + 1))
      java.util.Arrays.equals(byteEncode(12, byteDecode(12, part)), part)
    }

  /** The decapsulation-key check of §7.3: right length, and the embedded hash matches the embedded key. */
  def checkDecapsulationKey(dk: Array[Byte]): Boolean =
    dk.length == DecapsulationKeyBytes &&
      constantTimeEquals(Keccak.sha3_256(dk.slice(384 * K, 768 * K + 32)), dk.slice(768 * K + 32, 768 * K + 64))

  /** Algorithm 17, ML-KEM.Encaps_internal(ek, m): (shared secret, ciphertext). */
  def encapsInternal(ek: Array[Byte], m: Array[Byte]): (Array[Byte], Array[Byte]) =
    require(m.length == 32, "m is 32 bytes")
    require(checkEncapsulationKey(ek), "invalid ML-KEM-768 encapsulation key")
    val g = Keccak.sha3_512(m, Keccak.sha3_256(ek))
    val key = g.take(32)
    val r = g.drop(32)
    (key, pkeEncrypt(ek, m, r))

  /** Algorithm 20 with the caller's 32 random bytes `m`. */
  def encaps(ek: Array[Byte], m: Array[Byte]): (Array[Byte], Array[Byte]) = encapsInternal(ek, m)

  /** Algorithm 18, ML-KEM.Decaps_internal(dk, c), with the input checks of §7.3. Never fails on a
   *  well-formed but wrong ciphertext: it returns the implicit-rejection key instead. */
  def decaps(dk: Array[Byte], c: Array[Byte]): Array[Byte] =
    require(c.length == CiphertextBytes, "invalid ML-KEM-768 ciphertext length")
    require(checkDecapsulationKey(dk), "invalid ML-KEM-768 decapsulation key")
    val dkPke = dk.slice(0, 384 * K)
    val ekPke = dk.slice(384 * K, 768 * K + 32)
    val h = dk.slice(768 * K + 32, 768 * K + 64)
    val z = dk.slice(768 * K + 64, 768 * K + 96)
    val m2 = pkeDecrypt(dkPke, c)
    val g = Keccak.sha3_512(m2, h)
    val k2 = g.take(32)
    val r2 = g.drop(32)
    val kBar = Keccak.shake256(32, z, c)
    val c2 = pkeEncrypt(ekPke, m2, r2)
    select(constantTimeEquals(c, c2), k2, kBar)

  /** Compares without stopping at the first difference. */
  def constantTimeEquals(a: Array[Byte], b: Array[Byte]): Boolean =
    if a.length != b.length then false
    else
      var d = 0
      var i = 0
      while i < a.length do
        d |= a(i) ^ b(i)
        i += 1
      d == 0

  private def select(useFirst: Boolean, a: Array[Byte], b: Array[Byte]): Array[Byte] =
    val mask = if useFirst then 0xff else 0
    Array.tabulate(a.length)(i => ((a(i) & mask) | (b(i) & ~mask)).toByte)
