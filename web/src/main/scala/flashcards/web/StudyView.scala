package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*
import org.scalajs.dom

/**
 * Study session. Modes:
 *  - review: spaced repetition (FSRS), answers update the schedule
 *  - type:   like review, but you type the answer first and get a diff
 *  - cram:   every card in the deck, shuffled, schedule untouched
 *  - quiz:   multiple choice from other cards' answers, schedule untouched
 */
object StudyView:
  def apply(deckParam: String, mode: String): HtmlElement =
    val s        = App.current
    val scope    = if deckParam == "all" then Set.empty[String] else Set(deckParam)
    val scoring  = mode == "review" || mode == "type"
    val deckName = if deckParam == "all" then "All decks" else s.now.deckName(deckParam)

    val current  = Var(Option.empty[StudyItem])
    val revealed = Var(false)
    val typed    = Var("")
    val picked   = Var(Option.empty[String])
    val done     = Var(0)
    val correct  = Var(0)
    var started  = Ui.now()
    val sessionStart = Ui.now()
    val deckLang = s.now.deckById.get(deckParam).map(_.speechLang).filter(_.nonEmpty)
    var history  = List.empty[StudyItem]
    // cram / quiz queue
    var practice = List.empty[StudyItem]
    val practiceLeft = Var(0)
    val seed     = Ui.now()
    val quizChoices = Var(List.empty[String])
    // in type mode, suggest a rating from how close the typed answer was
    val suggested = Var(Option.empty[Rating])

    def reset(item: Option[StudyItem]): Unit =
      quizChoices.set(item.filter(_ => mode == "quiz").map(i => Study.quizChoices(s.now, i, 4, seed + done.now())).getOrElse(Nil))
      suggested.set(None)
      current.set(item)
      revealed.set(false)
      typed.set("")
      picked.set(None)
      started = Ui.now()

    def advance(): Unit =
      if scoring then reset(Study.next(s.now, scope, Ui.now(), s.clock))
      else
        practiceLeft.set(practice.size)
        reset(practice.headOption.map(i => i.copy(card = s.now.cardById.getOrElse(i.card.id, i.card))))

    if !scoring then
      practice = Study.cramList(s.now, scope, "", Ui.now(), s.clock, seed)
    advance()

    def wantsTyping(item: StudyItem) = mode == "type" || item.card.kind == CardKind.TypeIn

    def reveal(): Unit = current.now().foreach { item =>
      if !revealed.now() then
        if wantsTyping(item) && mode != "quiz" then
          val expected = Study.expectedAnswer(item)
          val sim      = Diff.similarity(expected, typed.now())
          suggested.set(Some(if Diff.isCorrect(expected, typed.now()) then Rating.Good else if sim > 0.8 then Rating.Hard else Rating.Again))
        revealed.set(true)
    }

    def rate(r: Rating): Unit = current.now().foreach { item =>
      if revealed.now() then
        val elapsed = math.min(Ui.now() - started, 60000L)
        s.update("review")(v => Study.answer(v, item, r, Ui.now(), elapsed))
        history = item :: history
        done.update(_ + 1)
        if r != Rating.Again then correct.update(_ + 1)
        advance()
    }

    def practiceNext(gotIt: Boolean): Unit = current.now().foreach { item =>
      practice = practice.drop(1)
      if !gotIt then practice = practice :+ item // see it again later in this session
      done.update(_ + 1)
      if gotIt then correct.update(_ + 1)
      advance()
    }

    def undo(): Unit =
      if scoring then
        history match
          case item :: rest =>
            s.undo()
            history = rest
            done.update(n => math.max(0, n - 1))
            reset(Some(item.copy(card = s.now.cardById.getOrElse(item.card.id, item.card), schedule = s.now.cardById.get(item.card.id).map(_.schedule(item.variant)).getOrElse(item.schedule))))
            Toasts.info("Undid last answer")
          case Nil => Toasts.info("Nothing to undo")

    def withCard(label: String)(f: (Vault, String) => Vault): Unit = current.now().foreach { item =>
      s.update(label)(v => f(v, item.card.id))
      Toasts.undoable(label.capitalize, () => { s.undo(); advance() })
      advance()
    }

    def edit(): Unit = current.now().foreach { item =>
      Editor.openEdit(item.card, updated => current.set(Some(item.copy(card = updated))))
    }

    def cycleFlag(): Unit = current.now().foreach { item =>
      val next = (item.card.flag + 1) % 5
      s.update("flag")(v => VaultOps.setFlag(v, Set(item.card.id), next, Ui.now()))
      current.set(Some(item.copy(card = item.card.copy(flag = next))))
    }

    def speak(): Unit = current.now().foreach { item =>
      val (q, a) = Study.faces(item)
      val lang   = s.now.deckById.get(item.card.deckId).map(_.speechLang).filter(_.nonEmpty).orElse(deckLang)
      Speech.say(if revealed.now() then a else q, lang)
    }

    def onKey(e: dom.KeyboardEvent): Unit =
      val tag        = e.target.asInstanceOf[dom.Element].tagName
      val inTypeBox  = tag == "INPUT" || tag == "TEXTAREA"
      if Modal.isOpen || e.ctrlKey && e.key != "z" || e.metaKey || e.altKey then ()
      else if inTypeBox then
        if e.key == "Enter" then { e.preventDefault(); reveal() }
      else
        val rev = revealed.now()
        e.key match
          case " " | "Enter" =>
            e.preventDefault()
            if !rev then reveal()
            else if scoring then rate(suggested.now().getOrElse(Rating.Good))
            else practiceNext(mode == "quiz" && picked.now().contains(current.now().map(Study.expectedAnswer).getOrElse("")) || mode == "cram")
          case "1" | "2" | "3" | "4" if scoring && rev => rate(Rating.fromValue(e.key.toInt))
          case "1" if !scoring && rev                   => practiceNext(false)
          case "2" | "3" | "4" if !scoring && rev       => practiceNext(true)
          case "1" | "2" | "3" | "4" if mode == "quiz" && !rev =>
            quizChoices.now().lift(e.key.toInt - 1).foreach { c => picked.set(Some(c)); reveal() }
          case "u" | "z"  => undo()
          case "e"        => edit()
          case "t"        => speak()
          case "f"        => cycleFlag()
          case "s"        => withCard("suspended card")((v, id) => VaultOps.setSuspended(v, Set(id), true, Ui.now()))
          case "b"        => withCard("buried card until tomorrow")((v, id) => VaultOps.bury(v, Set(id), s.clock.nextDayStart(Ui.now()), Ui.now()))
          case "Escape"   => Router.go(Page.Dashboard)
          case _          => ()


    val counts = s.vault.signal.combineWith(current.signal).map { case (v, _) =>
      if scoring then Study.counts(v, scope, Ui.now(), s.clock) else QueueCounts(0, 0, practiceLeft.now())
    }

    div(
      cls := "page study",
      documentEvents(_.onKeyDown) --> (e => onKey(e)),
      div(
        cls := "study-head",
        button(cls := "btn small ghost", "← Done", onClick --> { _ => Router.go(Page.Dashboard) }),
        div(cls := "study-title", strong(deckName), span(cls := "badge", modeLabel(mode))),
        div(cls := "spacer"),
        div(
          cls := "counts",
          child <-- counts.map { c =>
            if scoring then span(span(cls := "new", title := "New", c.newCount.toString), " · ", span(cls := "learn", title := "Learning", c.learning.toString), " · ", span(cls := "due", title := "Review", c.review.toString))
            else span(s"${c.review} left")
          }
        ),
        modeSwitcher(deckParam, mode)
      ),
      div(
        cls := "study-progress",
        role := "progressbar",
        aria.label := "Session progress",
        div(cls := "bar", width <-- counts.combineWith(done.signal).map { case (c, d) =>
          val left = c.newCount + c.learning + c.review
          val pct  = if d + left == 0 then 100.0 else 100.0 * d / (d + left)
          f"$pct%.1f%%"
        })
      ),
      child <-- current.signal.map {
        case None =>
          div(
            cls := "study-done",
            h2("🎉 Session complete"),
            p(child.text <-- done.signal.combineWith(correct.signal).map { case (d, c) => if d == 0 then "Nothing is due in this deck right now." else s"You answered $d card(s), ${(100.0 * c / math.max(d, 1)).round}% correct." }),
            child.maybe <-- done.signal.map { d =>
              Option.when(d > 0) {
                val secs = ((Ui.now() - sessionStart) / 1000).max(1)
                val v    = s.now
                val today = Stats.today(v, Ui.now(), s.clock)
                val goal = v.settings.dailyGoal
                div(
                  cls := "summary-tiles",
                  div(cls := "tile", div(cls := "tile-num", f"${secs / 60}%d:${secs % 60}%02d"), div(cls := "tile-label", "time spent")),
                  div(cls := "tile", div(cls := "tile-num", f"${secs.toDouble / d}%.1fs"), div(cls := "tile-label", "per card")),
                  div(cls := "tile", div(cls := "tile-num", s"$today/$goal"), div(cls := "tile-label", "daily goal"))
                )
              }
            },
            div(
              cls := "row center",
              button(cls := "btn primary", "Back to dashboard", onClick --> { _ => Router.go(Page.Dashboard) }),
              button(cls := "btn", "Cram this deck", onClick --> { _ => Router.go(Page.Study(deckParam, "cram")) }),
              button(cls := "btn", "Add cards", onClick --> { _ => Editor.openNew(scope.headOption) })
            )
          )
        case Some(item) =>
          val (q, a)    = Study.faces(item)
          val expected  = Study.expectedAnswer(item)
          val typing    = wantsTyping(item) && mode != "quiz"
          div(
            cls := "card-stage",
            div(
              cls := "flashcard",
              cls("flipped") <-- revealed.signal,
              div(
                cls := "card-meta",
                span(cls := "dot", backgroundColor := s.now.deckById.get(item.card.deckId).map(_.color).getOrElse("#888")),
                span(s.now.deckName(item.card.deckId)),
                if item.kind == QueueKind.New && scoring then span(cls := "badge new", "new") else emptyNode,
                if item.schedule.isLearning && scoring then span(cls := "badge learn", "learning") else emptyNode,
                if item.card.flag > 0 then span(cls := "flag", backgroundColor := Ui.flagColor(item.card.flag), title := s"Flag ${item.card.flag}") else emptyNode,
                div(cls := "spacer"),
                item.card.tags.map(t => span(cls := "tag", t))
              ),
              Ui.markupStatic(q, "q"),
              if typing then
                div(
                  cls := "type-box",
                  input(
                    cls := "input",
                    placeholder := "Type your answer and press Enter",
                    disabled <-- revealed.signal,
                    controlled(value <-- typed, onInput.mapToValue --> typed),
                    onMountCallback(_.thisNode.ref.focus())
                  )
                )
              else emptyNode,
              if mode == "quiz" then
                div(
                  cls := "choices",
                  children <-- quizChoices.signal.combineWith(picked.signal, revealed.signal).map { case (cs, p, rev) =>
                    cs.zipWithIndex.map { case (c, i) =>
                      button(
                        cls := "choice",
                        cls("correct") := (rev && c == expected),
                        cls("wrong") := (rev && p.contains(c) && c != expected),
                        disabled := rev,
                        span(cls := "choice-key", (i + 1).toString),
                        c,
                        onClick --> { _ => picked.set(Some(c)); reveal() }
                      )
                    }
                  }
                )
              else emptyNode,
              child <-- revealed.signal.map {
                case false => emptyNode
                case true =>
                  div(
                    cls := "answer",
                    hr(),
                    if typing then
                      val segs = Diff.compare(expected, typed.now())
                      val ok   = Diff.isCorrect(expected, typed.now())
                      div(
                        cls := "diff",
                        cls(if ok then "ok" else "bad"),
                        if ok then span("✓ Correct") else span(segs.map(seg => span(cls := s"d-${seg.op.toString.toLowerCase}", seg.text)))
                      )
                    else emptyNode,
                    Ui.markupStatic(a, "a"),
                    if item.card.notes.nonEmpty then div(cls := "notes", Ui.markupStatic(item.card.notes)) else emptyNode
                  )
              }
            ),
            div(
              cls := "answer-bar",
              child <-- revealed.signal.map {
                case false =>
                  if mode == "quiz" then small(cls := "muted", "Pick an answer (1–4)")
                  else button(cls := "btn primary reveal", "Show answer", span(cls := "key", "Space"), onClick --> { _ => reveal() })
                case true if scoring =>
                  val preview = Study.preview(s.now, item, Ui.now())
                  div(
                    cls := "ratings",
                    Rating.values.toList.map { r =>
                      button(
                        cls := s"btn rate rate-${r.label.toLowerCase}",
                        cls("suggested") := suggested.now().contains(r),
                        div(cls := "rate-label", r.label),
                        if s.now.settings.showIntervalsOnButtons then div(cls := "rate-ivl", Fsrs.formatInterval(Ui.now(), preview(r).due)) else emptyNode,
                        span(cls := "key", r.key),
                        onClick --> { _ => rate(r) }
                      )
                    }
                  )
                case true =>
                  val gotIt = mode == "cram" || picked.now().contains(expected)
                  div(
                    cls := "ratings",
                    button(cls := "btn rate rate-again", div(cls := "rate-label", "Again"), div(cls := "rate-ivl", "later in session"), span(cls := "key", "1"), onClick --> { _ => practiceNext(false) }),
                    button(cls := "btn rate rate-good", cls("suggested") := gotIt, div(cls := "rate-label", if mode == "quiz" then "Next" else "Got it"), span(cls := "key", "Space"),
                      onClick --> { _ => practiceNext(mode == "cram" || picked.now().contains(expected)) })
                  )
              }
            ),
            div(
              cls := "study-tools",
              button(cls := "btn small ghost", "Edit", span(cls := "key", "e"), onClick --> { _ => edit() }),
              button(cls := "btn small ghost", "Flag", span(cls := "key", "f"), onClick --> { _ => cycleFlag() }),
              if Speech.available then button(cls := "btn small ghost", "🔊 Speak", span(cls := "key", "t"), onClick --> { _ => speak() }) else emptyNode,
              button(cls := "btn small ghost", "Bury", span(cls := "key", "b"), onClick --> { _ => withCard("buried card until tomorrow")((v, id) => VaultOps.bury(v, Set(id), s.clock.nextDayStart(Ui.now()), Ui.now())) }),
              button(cls := "btn small ghost", "Suspend", span(cls := "key", "s"), onClick --> { _ => withCard("suspended card")((v, id) => VaultOps.setSuspended(v, Set(id), true, Ui.now())) }),
              if scoring then button(cls := "btn small ghost", "Undo", span(cls := "key", "u"), onClick --> { _ => undo() }) else emptyNode,
              if scoring && item.schedule.state != CardState.New then
                small(cls := "muted", f"Stability ${item.schedule.stability}%.1fd · difficulty ${item.schedule.difficulty}%.1f · recall ${Fsrs.currentRetrievability(item.schedule, Ui.now()) * 100}%.0f%%")
              else emptyNode
            )
          )
      }
    )

  def modeLabel(m: String): String = m match
    case "type" => "type answers"
    case "cram" => "cram"
    case "quiz" => "quiz"
    case _      => "spaced review"

  private def modeSwitcher(deck: String, mode: String): HtmlElement =
    select(
      cls := "input inline",
      aria.label := "Study mode",
      List("review", "type", "cram", "quiz").map(m => option(value := m, modeLabel(m).capitalize, selected := (m == mode))),
      onChange.mapToValue --> { m => Router.go(Page.Study(deck, m)) }
    )
