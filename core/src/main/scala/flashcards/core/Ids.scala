package flashcards.core

import scala.util.Random

/** Collision-resistant, roughly time-ordered identifiers that work on both the JVM and Scala.js. */
object Ids:
  private val rnd      = new Random()
  private val alphabet = "0123456789abcdefghijklmnopqrstuvwxyz"

  def next(): String =
    val time = java.lang.Long.toString(System.currentTimeMillis(), 36)
    val tail = (1 to 10).map(_ => alphabet.charAt(rnd.nextInt(alphabet.length))).mkString
    s"$time$tail"
