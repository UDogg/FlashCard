package flashcards.core.pq

import java.security.SecureRandom

/** ML-KEM-768 against NIST's ACVP vectors and, independently, against BouncyCastle. */
class MlKemVectorsSuite extends munit.FunSuite:
  private def hex(s: String): Array[Byte] = s.grouped(2).map(Integer.parseInt(_, 16).toByte).toArray
  private def toHex(b: Array[Byte]): String = b.map(x => f"${x & 0xff}%02X").mkString

  private lazy val vectors: List[Array[String]] =
    scala.io.Source.fromResource("mlkem768-acvp.txt").getLines().filterNot(_.startsWith("#")).map(_.split(' ')).toList
  private def cases(kind: String) = vectors.filter(_(0) == kind)

  test("NIST ACVP: 25 key generations") {
    val cs = cases("keygen")
    assertEquals(cs.size, 25)
    cs.foreach { case Array(_, id, d, z, ek, dk) =>
      val kp = MlKem.keyGenInternal(hex(d), hex(z))
      assertEquals(toHex(kp.encapsulationKey), ek.toUpperCase, s"tcId $id ek")
      assertEquals(toHex(kp.decapsulationKey), dk.toUpperCase, s"tcId $id dk")
    }
  }

  test("NIST ACVP: 25 encapsulations") {
    val cs = cases("encaps")
    assertEquals(cs.size, 25)
    cs.foreach { case Array(_, id, ek, m, c, k) =>
      val (key, ct) = MlKem.encapsInternal(hex(ek), hex(m))
      assertEquals(toHex(ct), c.toUpperCase, s"tcId $id c")
      assertEquals(toHex(key), k.toUpperCase, s"tcId $id k")
    }
  }

  test("NIST ACVP: 10 decapsulations, valid and implicitly rejected") {
    val cs = cases("decaps")
    assertEquals(cs.size, 10)
    cs.foreach { case Array(_, id, dk, c, k) =>
      assertEquals(toHex(MlKem.decaps(hex(dk), hex(c))), k.toUpperCase, s"tcId $id")
    }
  }

  test("NIST ACVP: encapsulation and decapsulation key checks") {
    cases("ekcheck").foreach { case Array(_, id, ok, ek) =>
      assertEquals(MlKem.checkEncapsulationKey(hex(ek)), ok == "true", s"tcId $id")
    }
    cases("dkcheck").foreach { case Array(_, id, ok, dk) =>
      assertEquals(MlKem.checkDecapsulationKey(hex(dk)), ok == "true", s"tcId $id")
    }
    assertEquals(cases("ekcheck").size + cases("dkcheck").size, 20)
  }

  test("interoperates with BouncyCastle in both directions") {
    import org.bouncycastle.pqc.crypto.mlkem.{MLKEMParameters, MLKEMPrivateKeyParameters, MLKEMPublicKeyParameters, MLKEMExtractor, MLKEMGenerator}
    val rnd = new SecureRandom()
    (1 to 10).foreach { _ =>
      val seed = new Array[Byte](64); rnd.nextBytes(seed)
      val ours = MlKem.keyGen(seed)
      val bcPriv = new MLKEMPrivateKeyParameters(MLKEMParameters.ml_kem_768, seed)
      assertEquals(toHex(bcPriv.getPublicKey), toHex(ours.encapsulationKey))
      // BouncyCastle encapsulates, we decapsulate
      val enc = new MLKEMGenerator(rnd).generateEncapsulated(new MLKEMPublicKeyParameters(MLKEMParameters.ml_kem_768, ours.encapsulationKey))
      assertEquals(toHex(MlKem.decaps(ours.decapsulationKey, enc.getEncapsulation)), toHex(enc.getSecret))
      // we encapsulate, BouncyCastle decapsulates
      val m = new Array[Byte](32); rnd.nextBytes(m)
      val (key, ct) = MlKem.encaps(ours.encapsulationKey, m)
      assertEquals(toHex(new MLKEMExtractor(bcPriv).extractSecret(ct)), toHex(key))
    }
  }
