package flashcards.web

import flashcards.core.{Codec, Envelope, Vault}
import flashcards.core.pq.MlKem

import scala.concurrent.ExecutionContext.Implicits.global

/** Runs on Node's WebCrypto: proves browser and Java implementations are byte-compatible. */
class WebCryptoSuite extends munit.FunSuite:
  /** A version 1 file (passphrase only), written by the Java implementation before 2.2 (1,000 iterations to keep the test fast). */
  val javaVector: String =
    """{
      |  "format": "flashvault",
      |  "version": 1,
      |  "kdf": { "name": "PBKDF2-SHA256", "iterations": 1000, "salt": "r2BIas12he0v2VmRmVwl2A==" },
      |  "cipher": { "name": "AES-256-GCM", "iv": "uiiqWPh7CqUPKTTz" },
      |  "ciphertext": "vuIaBMgwkLOljMj+8uEZWV9byLHcJFECXl5QjYDpyEj2TZmKOaodg5bt2y09YEzU9Y6zLY3Anv7SEF3DOdSL9kdTWveoqVqu22XlWVAF+cuc65j5Uw5IcWRc0neZ/rE5ykpbWtnNu2MDM6k85Yc5xM7yHLYcszgRXQOMUO5QBC9eBuoEHnAu+XI=",
      |  "savedAt": "2026-12-18T08:39:34Z"
      |}""".stripMargin

  /** The same vault as version 2 (passphrase + ML-KEM-768), written by the desktop/CLI `VaultCipher`. */
  val javaV2Vector: String =
    """{
      |  "format": "flashvault",
      |  "version": 2,
      |  "kdf": {
      |    "name": "PBKDF2-SHA256",
      |    "iterations": 1000,
      |    "salt": "dtWsxfSUMrdVK5nq0/5Erw=="
      |  },
      |  "kem": {
      |    "name": "ML-KEM-768",
      |    "combiner": "HKDF-SHA256",
      |    "encapsulationKey": "06GkrGaNLPZQWzhEcncPZ6er0yQ/8qQHn7oLmRlJzQuj8aMvgSYs7pWDRmxiKAlYOMes+ICFMkGNIkZT8qMDylpOFAhh6wWYkeY43QufmHBvLPBhgJMrOAs9DLMBpCLHV3kt4Ye5oza9fbBiSTidsNA2Xqyy/+mDb0gtkdbDQDLIdkFVHsCs+FMm2Lq+ZQNDKsXLHexwanVtp9g8CHVHtPYNuYMNJCguE3YHCKenjedNyzjMruVlJqORoGQryDChyseTDEOjB7VV9nkp3nKiiolaBriyFYsIA/xyp9mKnmqQbQNhS8TCynuK+4hoIVKY3CK6rSZ2/eJBEJIPt8OzlJbJ54XGYNYZY7obhRSpUqM+DqGdPZUtq/aqoTio4omwbjJBvDlSqXzGcbGAKPahzGwi+1ou7JaLgfUGeEFl0Cwt10ZjG3s8e+kAwpW+BdrGLHtMqbKwRhRoNZe9/Ahl81SJ0pJDnlhG1MF919kDoOROUegIxTBlRYIRiJx9E9J50HEtqvR7nwGGMEaDM3hPDLI1GLoIZJxx6VlgiVKu9EY/SwA521ZBQXqLfmlmlZAi6VUeFCKZBSw0ZFSiLEE+TYFY7PK/4Fagb7SyslNse+cDzwg5S2KuO2iwc1Mq/NoIFsBAgaokmRFWV0inlKmk5wEmC4WnBVlt5tM0KOdmWFvA1Lict4xBAPwRaJNGZEiRfEF3JHLOW0CnhIhJPxxp93dngxdb5QtfCcs5hTOklcsUvgUhmuUqEzo8Cxep4TSMftE8/hdDhXKGtgSU1JC7g0CHfpId0YRDu8EHn5MWeKzNGzQcRwlj6+Be5jBKi7px4PEUx5G/onuKE9ubAztazjmHAgK35uVnyVse20apCYBjXGhtRzQhjsZCgBmStHUE7QI1/IVMFPRJ+rKJ/uGJDYWac6LLmbPIK3ILicCCtKFNuFgQkcugHwJi3yEg3CDN7METqjA4IpZ+djaqvUqO08TL//MYyHXPgILEyVMyHommFpNpRfKP/Sld8OsEXFpFk4XK5iUpN3QD2AicndYXU+KYKoCCF5UWBaZevqS/yVSJdeyZS+sLseWcR5Qq03sXr/SrFGQXUEJ7QpaV1epIWcF1ROmugBIpBnnNiaBYRtEWuJaqIGl7bsNtPibByLgZoXMskkg8y+E6f9dC2dY3E8cnsKADZtzAQZzNEyUpxiQVWBd3rmkHzkORWHfEIQBsUtN8t7d1KRABOirE47dGP9tD9vpwrEh+gHecOwmaSudO1RzBCcAwAlOflNdem6WZWTw6LCBFlWAYLmVX6dQGAiGXsye9y0UGfQdCQdtmThR34jJPlDRIDoFRrwMOLGTFZ9eK72FFfdKirysvmgcqOrmky3sfjHbCqagdy0G8L/p5VuG2xWXLhipY3LJWJuwihYa2ZqeuT3OM1jJzxeg7mypR2AOm+ESy5wcXgfx2nEuGgYhaULG4qoUkDIwYYdlKkwq7v0wobyNOD/Qc/Mcm9qAQPuU0JKajgnyY+XZVDaUGTIkEhLJ0MWwBktwRKlhDvh8lluEwSNlEn75CVJ8VuhL9DFO4brutJ1KK2AX9oC4=",
      |    "wrappedSeed": "1sdSDRv7wLfavwZcVyXppFsAR0tUZqKSAauRCGFrg1X/LBk+uXwAyN67u6lzHRlLloKvk7rWj5M5eDM0EyWUXc+jXnONfCRUAOwzG6/iq2uyeHrjP+CVFpQu7f8=",
      |    "ciphertext": "lBfVA665+HA/Onz86HEMF5uZvvvNbZX0UgjMUPXNWcJtbzQeR9ci31DREEqiTAweFXoERk4tLmgFHseDLLeNeHzbfJa85avyehcjFt4HLGuAVpypsa4hLZxNh04Pbc9nQZGHDJ9QDnUMY0rnOb/3voj0Zna4vk6KNjYrt7Rt6YUQ34SfwoJAyasX2/qWddxt7UMw1yYXKZp+t+BRaW3OH2SFGeIhBLPkRmeN1Fd5q3wPd4T/aYqR/xXD8LxtY7ZHp71uVXbAdRjTwMH8ZRzYkXh8AHXoBQgXO7GTNRkZMoV0p0qP8bH+S9q4zf+IPHPQnPl4CMjKf4KfUfYtKOvj8GwFqtGq6I8gIvAguxd4d2xsL0WYYSnVek+vVD5Yv6WySOnZO1rHoGw+A4OtuqGwbzQEllYwPGk4F+eRZI4v9yK9QMSgsM/B63uf5bzkBmJDGFK84isTRaA1gPdmr4ou9r4mfNxZygutWLfccPn0Z+rZxMA14NKe416Ctqavfpsxphq1YZZAEfAnUTwLCHRY6eakKOvHOA+aZJqWpFdrd7gmmE8c4bJdai8r/ibhqOoutM/ayev/jTGzs3q/0bIPEOiGaQF2gGMDvuVvlyMjbytYQZvu1npjGs8Y8mKFYLliT4J7RBnL9ISLupfQWt9JsX7GFi2Wjk0CkSKtSPrb3pp6cB2lEcMdOKSj/NQKFnleD1Uo3+Lm//Dpy7bN7gQETcm50+NLLOopftJxNQqJ9wNhd9t6BcJsvik+0U28NomyP4l3D2RmfaH3ZllmiONi83O2Rmc3Eeaqvl32RIIUi8/We0p8i/H7vkWvnAjZJJ22AamoflNyMBS1fA2Bc0IFf0SJ8EHQFMgYhOVN/HmIkszwW5Dsaylu7RCjTUo0YpwfBLiKuD67vA4rJrSkz43aO1c11YZjhn81nTwRddcpCduJ0IN4rx9s47D5pciKzWtPjjS2GxAgMwY2b0HDOaNzrwgT8l//Vbsf1EUWEzeit83r9L7jA7+QzWz4VgDTjbwVswc8ThRYA7aUB5T7OiEHdTrEACR7w0kQQ9xiScI4x7npEkhLLYSWSte4ahn4COoB+Z4eDQAztZeuuK25SwglV/OGRP4cm7e5TboNCJgVssOAd2NCwLWKG8k7z93AZshlpYESBkIjiqKvle0/50cGKzk+npFQmcjcEQNoXKS7Ww5RpMbUZTl2tWnRTHYD7Btll4PZ5eKZkE+eigkLP8yTcicLevSbKUjvjEebbG+Cx5FKheh0aVv2mgnazkSFoHSE4wu1+2jd7CRwjl7azSVvGbIbXZHMx0SwH15SdF6N7cg1C6jR+KNcAn5oaPWHG0+ZrP/tN1IeeTJDtqERmM1FfoqXGohoNlfVle0G9qmQ7fGK/KXpTKIuxAYpc6NE/ROTZ/BMbCU5VHLYzvWw4jsfw73NXJx8GJhCkN8C5Ih2WV0="
      |  },
      |  "cipher": {
      |    "name": "AES-256-GCM",
      |    "iv": "+LHfgDTdKIagt4Qd"
      |  },
      |  "ciphertext": "LVz7J+8dSE24tHfTP+8MUew9Bi4Hc2pA2I+SSbZxkMEmlihVOCejxr7eNV7itz632dV04wpTpsGGsjxMvzR8bEiRO9uizwISaVD3RXqCIk2o81ec3Lczbx1AuKfaWfP4oHk2AkyvP59QWQaj0WqZgrxMeV8niW+yu3k5JxqEb0zpRpFitDlAry8=",
      |  "savedAt": "2026-12-19T06:31:59.924131237Z"
      |}""".stripMargin

  test("decrypts a version 2 (ML-KEM-768 hybrid) vault written by the desktop app and CLI") {
    val env = Envelope.parse(javaV2Vector).toOption.get
    assertEquals(env.version, 2)
    WebCrypto.open("interop passphrase", env).map { case (key, json) =>
      assertEquals(Codec.vaultFromJson(json).toOption.get.name, "Interop ✓")
      // the session keeps the file's key pair, so every device saves to the same ML-KEM key
      assertEquals(WebCrypto.toBase64(WebCrypto.toU8(key.encapsulationKey)), env.kem.get.encapsulationKey)
    }
  }

  test("opening a version 1 vault prepares a new ML-KEM key pair, and the next save is version 2") {
    val env = Envelope.parse(javaVector).toOption.get
    for
      (key, json) <- WebCrypto.open("interop passphrase", env)
      saved       <- WebCrypto.encrypt(key, json)
      reopened    <- WebCrypto.open("interop passphrase", Envelope.parse(Envelope.toJson(saved)).toOption.get)
    yield
      assertEquals(key.encapsulationKey.length, MlKem.EncapsulationKeyBytes)
      assertEquals(saved.version, 2)
      assertEquals(saved.kdf.salt, env.kdf.salt)
      assertEquals(reopened._2, json)
  }

  test("a changed KEM ciphertext, sealed seed or public key fails like a wrong passphrase") {
    val env = Envelope.parse(javaV2Vector).toOption.get
    val k   = env.kem.get
    def flip(b64: String): String =
      val b = WebCrypto.fromBase64(b64); b(b.length / 2) = ((b(b.length / 2) ^ 1) & 0xff).toShort; WebCrypto.toBase64(b)
    val other = MlKem.keyGen(new Array[Byte](64)).encapsulationKey
    val changed = List(
      env.copy(kem = Some(k.copy(ciphertext = flip(k.ciphertext)))),
      env.copy(kem = Some(k.copy(wrappedSeed = flip(k.wrappedSeed)))),
      env.copy(kem = Some(k.copy(encapsulationKey = WebCrypto.toBase64(WebCrypto.toU8(other)))))
    )
    scala.concurrent.Future.traverse(changed)(e => WebCrypto.open("interop passphrase", e).failed).map { errs =>
      errs.foreach(e => assert(e.isInstanceOf[WrongPassphrase], e.toString))
    }
  }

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
      assertNotEquals(e1.kem.get.ciphertext, e2.kem.get.ciphertext, "every save encapsulates afresh")
      assertEquals(e1.kem.get.encapsulationKey, e2.kem.get.encapsulationKey)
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
