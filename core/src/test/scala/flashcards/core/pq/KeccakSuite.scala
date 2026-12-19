package flashcards.core.pq

/** Runs on the JVM and in JavaScript, so both platforms are checked against the same answers. */
class KeccakSuite extends munit.FunSuite:
  private def hex(b: Array[Byte]): String = b.map(x => f"${x & 0xff}%02x").mkString
  private def utf8(s: String) = s.getBytes("UTF-8")

  test("SHA-3 and SHAKE match the FIPS 202 examples") {
    assertEquals(hex(Keccak.sha3_256(Array.emptyByteArray)), "a7ffc6f8bf1ed76651c14756a061d662f580ff4de43b49fa82d80a4b80f8434a")
    assertEquals(hex(Keccak.sha3_256(utf8("abc"))), "3a985da74fe225b2045c172d6bd390bd855f086e3e9d525b46bfe24511431532")
    assertEquals(hex(Keccak.sha3_512(utf8("abc"))),
      "b751850b1a57168a5693cd924b6b096e08f621827444f70d884f5d0240d2712e10e116e9192af3c91a7ec57647e3934057340b4cf408d5a56592f8274eec53f0")
    assertEquals(hex(Keccak.shake128(32, Array.emptyByteArray)), "7f9c2ba4e88f827d616045507605853ed73b8093f6efbc88eb1a6eacfa66ef26")
    assertEquals(hex(Keccak.shake256(32, Array.emptyByteArray)), "46b9dd2b0ba88d13233b3feb743eeb243fcd52ea62b81b82b50c27646ed5762f")
    // 200 bytes crosses the SHA3-256 block boundary
    val long = Array.fill[Byte](200)(0xa3.toByte)
    assertEquals(hex(Keccak.sha3_256(long)), "79f38adec5c20307a98ef76e8324afbfd46cfd81b22e3973c65fa1bd9de31787")
    // absorbing in pieces equals absorbing at once; squeezing in pieces equals squeezing at once
    assertEquals(hex(Keccak.sha3_256(long.take(77), long.drop(77))), hex(Keccak.sha3_256(long)))
    val s = Keccak.shake128Stream(utf8("x"))
    assertEquals(hex(s.squeeze(100) ++ s.squeeze(300)), hex(Keccak.shake128(400, utf8("x"))))
  }

  test("ML-KEM-768 round trip, sizes and implicit rejection") {
    val seed = Array.tabulate[Byte](64)(i => i.toByte)
    val kp = MlKem.keyGen(seed)
    assertEquals(kp.encapsulationKey.length, 1184)
    assertEquals(kp.decapsulationKey.length, 2400)
    val m = Array.tabulate[Byte](32)(i => (255 - i).toByte)
    val (key, ct) = MlKem.encaps(kp.encapsulationKey, m)
    assertEquals(ct.length, 1088)
    assertEquals(hex(MlKem.decaps(kp.decapsulationKey, ct)), hex(key))
    val bad = ct.clone(); bad(5) = (bad(5) ^ 1).toByte
    val rejected = MlKem.decaps(kp.decapsulationKey, bad)
    assertNotEquals(hex(rejected), hex(key))
    assertEquals(hex(rejected), hex(Keccak.shake256(32, seed.drop(32), bad)), "implicit rejection returns J(z || c)")
    // the same answers on every platform (recorded from the JVM run, which passes NIST's vectors)
    assertEquals(hex(Keccak.sha3_256(kp.encapsulationKey, kp.decapsulationKey, ct, key)), "5912082caaa956c6d167faf9d3da4be4d3e2dd2934a3f746c33d54419b818efc")
  }
