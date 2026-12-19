package flashcards.core.ed

/**
 * A small calculator for `C-x C-e`, `M-:`, `:echo` and the `bc` filter: + - * / % ^, parentheses,
 * decimals and a few functions. There is no Lisp: the editor is not extensible on purpose.
 */
object Calc:
  def eval(src: String): Either[String, Double] =
    val p = new P(src.trim.stripSuffix("=").trim)
    try
      val v = p.expr()
      p.ws()
      if p.i < p.s.length then Left(s"Unexpected '${p.s.charAt(p.i)}'") else Right(v)
    catch case e: IllegalArgumentException => Left(e.getMessage)

  def show(d: Double): String =
    if d.isNaN then "NaN"
    else if d.isInfinite then (if d > 0 then "Infinity" else "-Infinity")
    else if d == math.rint(d) && math.abs(d) < 1e15 then d.toLong.toString
    else
      BigDecimal(d).round(new java.math.MathContext(12)).bigDecimal.stripTrailingZeros.toPlainString

  /** Evaluate and format, or an error message. */
  def run(src: String): Either[String, String] = eval(src).map(show)

  private val funcs: Map[String, List[Double] => Double] = Map(
    "sqrt" -> (a => math.sqrt(a.head)), "abs" -> (a => math.abs(a.head)), "sin" -> (a => math.sin(a.head)),
    "cos" -> (a => math.cos(a.head)), "tan" -> (a => math.tan(a.head)), "ln" -> (a => math.log(a.head)),
    "log" -> (a => if a.length > 1 then math.log(a(1)) / math.log(a.head) else math.log10(a.head)),
    "log10" -> (a => math.log10(a.head)), "log2" -> (a => math.log(a.head) / math.log(2)), "exp" -> (a => math.exp(a.head)),
    "floor" -> (a => math.floor(a.head)), "ceil" -> (a => math.ceil(a.head)), "round" -> (a => math.rint(a.head)),
    "min" -> (_.min), "max" -> (_.max), "pow" -> (a => math.pow(a.head, a(1)))
  )

  private final class P(val s: String):
    var i = 0
    def ws(): Unit = while i < s.length && s.charAt(i).isWhitespace do i += 1
    private def peek: Char = { ws(); if i < s.length then s.charAt(i) else '\u0000' }
    private def eat(c: Char): Boolean = if peek == c then { i += 1; true } else false
    def expr(): Double =
      var v = term()
      var go = true
      while go do
        if eat('+') then v += term() else if eat('-') then v -= term() else go = false
      v
    private def term(): Double =
      var v = factor()
      var go = true
      while go do
        if eat('*') then v *= factor()
        else if eat('/') then v /= factor()
        else if eat('%') then v %= factor()
        else go = false
      v
    private def factor(): Double =
      val b = unary()
      if eat('^') then math.pow(b, factor()) else b
    private def unary(): Double =
      if eat('-') then -unary() else if eat('+') then unary() else primary()
    private def primary(): Double =
      ws()
      if eat('(') then
        val v = expr()
        if !eat(')') then throw IllegalArgumentException("Missing )")
        v
      else if i < s.length && (s.charAt(i).isDigit || s.charAt(i) == '.') then
        val st = i
        while i < s.length && (s.charAt(i).isDigit || s.charAt(i) == '.' || s.charAt(i) == '_') do i += 1
        if i < s.length && (s.charAt(i) == 'e' || s.charAt(i) == 'E') && i + 1 < s.length && (s.charAt(i + 1).isDigit || s.charAt(i + 1) == '-') then
          i += 2
          while i < s.length && s.charAt(i).isDigit do i += 1
        s.substring(st, i).replace("_", "").toDoubleOption.getOrElse(throw IllegalArgumentException("Bad number"))
      else if i < s.length && s.charAt(i).isLetter then
        val st = i
        while i < s.length && (s.charAt(i).isLetterOrDigit) do i += 1
        val name = s.substring(st, i).toLowerCase
        name match
          case "pi" => math.Pi
          case "e" if peek != '(' => math.E
          case f if funcs.contains(f) =>
            if !eat('(') then throw IllegalArgumentException(s"$f needs (…)")
            var args = List(expr())
            while eat(',') do args = args :+ expr()
            if !eat(')') then throw IllegalArgumentException("Missing )")
            funcs(f)(args)
          case other => throw IllegalArgumentException(s"Unknown name $other")
      else throw IllegalArgumentException(if i >= s.length then "Incomplete expression" else s"Unexpected '${s.charAt(i)}'")
