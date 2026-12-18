package flashcards.web

import flashcards.core.{Codec, Envelope, Vault}

import scala.concurrent.ExecutionContext.Implicits.global

/** Runs on Node's WebCrypto: proves browser and Java implementations are byte-compatible. */
class WebCryptoSuite extends munit.FunSuite:
  /** Produced by the Java `VaultCrypto.encrypt` (1,000 iterations to keep the test fast). */
  val javaVector: String =
    """{
      |  "format": "flashvault",
      |  "version": 1,
      |  "kdf": { "name": "PBKDF2-SHA256", "iterations": 1000, "salt": "r2BIas12he0v2VmRmVwl2A==" },
      |  "cipher": { "name": "AES-256-GCM", "iv": "uiiqWPh7CqUPKTTz" },
      |  "ciphertext": "vuIaBMgwkLOljMj+8uEZWV9byLHcJFECXl5QjYDpyEj2TZmKOaodg5bt2y09YEzU9Y6zLY3Anv7SEF3DOdSL9kdTWveoqVqu22XlWVAF+cuc65j5Uw5IcWRc0neZ/rE5ykpbWtnNu2MDM6k85Yc5xM7yHLYcszgRXQOMUO5QBC9eBuoEHnAu+XI=",
      |  "savedAt": "2026-12-18T08:39:34Z"
      |}""".stripMargin

  test("decrypts a vault encrypted by the Java implementation") {
    val env = Envelope.parse(javaVector).toOption.get
    WebCrypto.open("interop passphrase", env).map { case (_, json) =>
      val v = Codec.vaultFromJson(json).toOption.get
      assertEquals(v.name, "Interop ✓")
      assertEquals(v.cards.head.front, "Q")
    }
  }

  test("wrong passphrase is rejected") {
    val env = Envelope.parse(javaVector).toOption.get
    WebCrypto.open("not it", env).failed.map(e => assert(e.isInstanceOf[WrongPassphrase]))
  }

  test("encrypt → decrypt round trip with fresh IVs") {
    val v = Vault.empty("Round trip", 1L)
    for
      key <- WebCrypto.newKey("another passphrase", iterations = 1000)
      e1  <- WebCrypto.encrypt(key, Codec.vaultToJson(v))
      e2  <- WebCrypto.encrypt(key, Codec.vaultToJson(v))
      back <- WebCrypto.decrypt(key, Envelope.parse(Envelope.toJson(e1)).toOption.get)
    yield
      assertNotEquals(e1.cipher.iv, e2.cipher.iv)
      assertEquals(Codec.vaultFromJson(back).map(_.name), Right("Round trip"))
  }

  test("tampered ciphertext fails authentication") {
    for
      key <- WebCrypto.newKey("p", iterations = 1000)
      env <- WebCrypto.encrypt(key, "secret")
      bad = env.copy(ciphertext = (if env.ciphertext.head == 'A' then "B" else "A") + env.ciphertext.tail)
      res <- WebCrypto.decrypt(key, bad).failed
    yield assert(res.isInstanceOf[WrongPassphrase])
  }
