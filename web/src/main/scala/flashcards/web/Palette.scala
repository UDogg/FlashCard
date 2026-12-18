package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*
import org.scalajs.dom

import scala.concurrent.ExecutionContext.Implicits.global
import scala.util.{Failure, Success}

/** Command palette (Ctrl/⌘+K): jump anywhere, run any action, find any card. */
object Palette:
  final case class Item(group: String, label: String, hint: String, run: () => Unit)

  /** Subsequence match score (higher is better); None when the query does not match. */
  def score(query: String, text: String): Option[Int] =
    val q = query.toLowerCase.trim
    val t = text.toLowerCase
    if q.isEmpty then Some(0)
    else if t.contains(q) then Some(1000 - t.indexOf(q))
    else
      var ti = 0
      var gaps = 0
      val ok = q.forall { c =>
        val idx = t.indexOf(c.toInt, ti)
        if idx < 0 then false
        else
          gaps += idx - ti
          ti = idx + 1
          true
      }
      Option.when(ok)(500 - gaps)

  private def actions(s: Session): List[Item] =
    val v = s.now
    val nav = List(
      Item("Go to", "Dashboard", "", () => Router.go(Page.Dashboard)),
      Item("Go to", "Study all due cards", "", () => Router.go(Page.Study("all", "review"))),
      Item("Go to", "Browse cards", "/", () => Router.go(Page.Browse(""))),
      Item("Go to", "Outline editor (Org mode)", "", () => Router.go(Page.Outline("all"))),
      Item("Go to", "Mind map", "", () => Router.go(Page.MindMap("all"))),
      Item("Go to", "Scratch editor (Vim / Emacs, Org mode)", "Ctrl+`", () => Scratch.show()),
      Item("Go to", "Statistics", "", () => Router.go(Page.Stats)),
      Item("Go to", "Import / Export", "", () => Router.go(Page.Data)),
      Item("Go to", "Sync with GitHub", "", () => Router.go(Page.Sync)),
      Item("Go to", "Settings", "", () => Router.go(Page.Settings)),
      Item("Go to", "Audit log", "", () => Router.go(Page.Audit)),
      Item("Go to", "Help & shortcuts", "?", () => Router.go(Page.Help))
    )
    val acts = List(
      Item("Action", "New card", "n", () => Editor.openNew(None)),
      Item("Action", "New deck", "", () => Editor.openDeck(None)),
      Item("Action", "Undo last change", "Ctrl+Z", () => s.undo().foreach(l => Toasts.info(s"Undid: $l"))),
      Item("Action", "Toggle dark / light theme", "", () => Shell.cycleTheme(s)),
      Item("Action", "Focus mode (hide navigation)", "", () => App.focus.update(!_)),
      Item("Action", "Download encrypted backup", "", () => s.encryptedFile().foreach(c => Ui.download(s"${Ui.slug(v.name)}.vault.json", c, "application/json"))),
      Item("Action", "Push to GitHub", "", () => s.push().onComplete { case Success(_) => Toasts.success("Pushed"); case Failure(e) => Toasts.error(e.getMessage) }),
      Item("Action", "Pull from GitHub", "", () => s.pull().onComplete { case Success(_) => Toasts.success("Pulled"); case Failure(e) => Toasts.error(e.getMessage) }),
      Item("Action", "Lock vault", "Shift+L", () => App.lock("Vault locked"))
    ) ++ (if DesktopApi.enabled then List(Item("Action", if DesktopApi.isNative then "Share vault files" else "Show vault files on this computer", "", () => DesktopApi.reveal())) else Nil)
    val decks = v.decks.sortBy(_.name).flatMap { d =>
      List(
        Item("Study", s"Study ${d.name}", "", () => Router.go(Page.Study(d.id, "review"))),
        Item("Study", s"Cram ${d.name}", "", () => Router.go(Page.Study(d.id, "cram"))),
        Item("Deck", s"Outline of ${d.name}", "", () => Router.go(Page.Outline(d.id))),
        Item("Deck", s"Mind map of ${d.name}", "", () => Router.go(Page.MindMap(d.id))),
        Item("Study", s"Quiz ${d.name}", "", () => Router.go(Page.Study(d.id, "quiz"))),
        Item("Deck", s"Browse ${d.name}", "", () => Router.go(Page.Browse(s"\"deck:${d.name}\""))),
        Item("Deck", s"Add card to ${d.name}", "", () => Editor.openNew(Some(d.id)))
      )
    }
    val notes = v.notes.filterNot(_.id == flashcards.core.ed.Ed.ScratchId).sortBy(_.title.toLowerCase).map { n =>
      Item("Note", n.title, "", () => Scratch.openNote(n))
    }
    nav ++ acts ++ decks ++ notes

  def open(): Unit =
    val s       = App.current
    val query   = Var("")
    val active  = Var(0)
    val base    = actions(s)
    val results = query.signal.map { q =>
      val cmds = base.flatMap(i => score(q, s"${i.group} ${i.label}").map(_ -> i)).sortBy(-_._1).map(_._2).take(if q.isEmpty then 14 else 10)
      val cards =
        if q.trim.length < 2 then Nil
        else
          s.now.cards.iterator
            .flatMap(c => score(q, Markup.toPlain(c.front, 200) + " " + Markup.toPlain(c.back, 200)).filter(_ >= 900).map(_ -> c))
            .take(50).toList.sortBy(-_._1).take(6)
            .map { case (_, c) => Item("Card", Markup.toPlain(c.front, 70), s.now.deckName(c.deckId), () => Editor.openEdit(c)) }
      cmds ++ cards
    }
    var current: List[Item] = Nil

    def runAt(i: Int): Unit = current.lift(i).foreach { it =>
      Modal.close()
      it.run()
    }

    Modal.open(
      div(
        cls := "palette",
        results --> { r => current = r; active.set(0) },
        input(
          cls := "input palette-input",
          placeholder := "Type a command, deck or card…",
          aria.label := "Command palette",
          controlled(value <-- query, onInput.mapToValue --> query),
          onMountCallback(_.thisNode.ref.focus()),
          onKeyDown --> { (e: dom.KeyboardEvent) =>
            e.key match
              case "ArrowDown" => e.preventDefault(); active.update(i => math.min(i + 1, current.size - 1))
              case "ArrowUp"   => e.preventDefault(); active.update(i => math.max(i - 1, 0))
              case "Enter"     => e.preventDefault(); runAt(active.now())
              case _           => ()
          }
        ),
        div(
          cls := "palette-list",
          role := "listbox",
          children <-- results.combineWith(active.signal).map { case (items, act) =>
            if items.isEmpty then List(div(cls := "muted palette-empty", "No matches"))
            else
              items.zipWithIndex.map { case (it, i) =>
                div(
                  cls := "palette-item",
                  cls("active") := (i == act),
                  role := "option",
                  span(cls := "palette-group", it.group),
                  span(cls := "palette-label", it.label),
                  if it.hint.nonEmpty then span(cls := "palette-hint", it.hint) else emptyNode,
                  onMouseEnter --> { _ => active.set(i) },
                  onClick --> { _ => runAt(i) }
                )
              }
          }
        ),
        div(cls := "palette-foot muted", Ui.kbd("↑↓"), " move  ", Ui.kbd("Enter"), " run  ", Ui.kbd("Esc"), " close")
      )
    )
