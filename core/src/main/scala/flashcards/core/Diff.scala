package flashcards.core

/** Character-level comparison of a typed answer against the expected answer (LCS based). */
object Diff:
  enum Op:
    case Same, Missing, Extra

  final case class Segment(op: Op, text: String)

  def normalize(s: String): String = s.trim.replaceAll("\\s+", " ")

  def isCorrect(expected: String, typed: String): Boolean =
    normalize(expected).equalsIgnoreCase(normalize(typed))

  def compare(expected: String, typed: String): List[Segment] =
    val a = normalize(expected)
    val b = normalize(typed)
    val n = a.length
    val m = b.length
    val lcs = Array.ofDim[Int](n + 1, m + 1)
    for i <- n - 1 to 0 by -1; j <- m - 1 to 0 by -1 do
      lcs(i)(j) =
        if a(i).toLower == b(j).toLower then lcs(i + 1)(j + 1) + 1
        else math.max(lcs(i + 1)(j), lcs(i)(j + 1))
    val out = scala.collection.mutable.ListBuffer.empty[(Op, Char)]
    var i = 0
    var j = 0
    while i < n || j < m do
      if i < n && j < m && a(i).toLower == b(j).toLower then { out += ((Op.Same, a(i))); i += 1; j += 1 }
      else if j < m && (i == n || lcs(i)(j + 1) >= lcs(i + 1)(j)) then { out += ((Op.Extra, b(j))); j += 1 }
      else { out += ((Op.Missing, a(i))); i += 1 }
    // merge consecutive characters with the same op
    out.foldLeft(List.empty[Segment]) {
      case (Segment(op, t) :: rest, (o, c)) if op == o => Segment(op, t + c) :: rest
      case (acc, (o, c))                               => Segment(o, c.toString) :: acc
    }.reverse

  /** Similarity in [0,1] (shared characters / longer length). */
  def similarity(expected: String, typed: String): Double =
    val segs  = compare(expected, typed)
    val same  = segs.filter(_.op == Op.Same).map(_.text.length).sum
    val longest = math.max(normalize(expected).length, normalize(typed).length)
    if longest == 0 then 1.0 else same.toDouble / longest
