package flashcards.web

import com.raquo.laminar.api.L.*
import flashcards.core.*
import org.scalajs.dom

/**
 * Mind map of a vault or deck: decks branch out to both sides, cards are leaves, and `[[links]]`
 * between cards are drawn as dashed cross-links. Pan by dragging, zoom with the wheel or +/−.
 */
object MindMapView:
  private final case class View(tx: Double, ty: Double, k: Double)

  def apply(deckParam: String): HtmlElement =
    val s         = App.current
    val rootDeck  = Option(deckParam).filter(d => d != "all" && s.now.deckById.contains(d))
    val collapsed = Var(Set.empty[String])
    val showCards = Var(true)
    val showLinks = Var(true)
    val query     = Var("")
    val selection = Var(Option.empty[String])
    val view      = Var(View(0, 0, 1))
    var size      = (800.0, 600.0)
    var svgEl: Option[dom.Element] = None

    val map = s.vault.signal.combineWith(collapsed.signal, showCards.signal).map { case (v, c, sc) =>
      MindMap.build(v, rootDeck, Ui.now(), c, sc)
    }

    def fit(): Unit =
      val m = MindMap.build(s.now, rootDeck, Ui.now(), collapsed.now(), showCards.now())
      val (x0, y0, x1, y1) = m.bounds
      // room for the labels of the outermost nodes on each side (≈ 6.6 map units per character)
      def labelRoom(side: Int) =
        val outer = m.nodes.filter(n => n.side == side && (n.x - (if side < 0 then x0 else x1)).abs < 1)
        outer.map(n => n.label.length * 6.6 + 24).maxOption.getOrElse(80.0)
      val (bx0, bx1) = (x0 - labelRoom(-1), x1 + labelRoom(1))
      val (by0, by1) = (y0 - 40, y1 + 40)
      val (w, h) = size
      val k = math.max(0.15, math.min(1.4, math.min(w / (bx1 - bx0), h / (by1 - by0))))
      view.set(View(w / 2 - (bx0 + bx1) / 2 * k, h / 2 - (by0 + by1) / 2 * k, k))

    def zoomAt(factor: Double, mx: Double, my: Double): Unit = view.update { v =>
      val k = math.max(0.1, math.min(4.0, v.k * factor))
      View(mx - (mx - v.tx) * (k / v.k), my - (my - v.ty) * (k / v.k), k)
    }
    def zoomCenter(f: Double): Unit = zoomAt(f, size._1 / 2, size._2 / 2)

    def toggle(id: String): Unit = collapsed.update(c => if c.contains(id) then c - id else c + id)

    // drag to pan; a drag that moved does not count as a click on a node
    var drag: Option[(Double, Double, View)] = None
    var moved = false

    def localPoint(e: dom.MouseEvent): (Double, Double) =
      svgEl.map(_.getBoundingClientRect()).map(r => (e.clientX - r.left, e.clientY - r.top)).getOrElse((e.clientX, e.clientY))

    def current(): MindMap = MindMap.build(s.now, rootDeck, Ui.now(), collapsed.now(), showCards.now())

    /** Keep the selected node on screen. */
    def reveal(n: MapNode): Unit =
      val v = view.now()
      val (sx, sy) = (v.tx + n.x * v.k, v.ty + n.y * v.k)
      val (w, h) = size
      if sx < 60 || sx > w - 60 || sy < 40 || sy > h - 40 then view.set(v.copy(tx = w / 2 - n.x * v.k, ty = h / 2 - n.y * v.k))

    /** Arrow keys / h j k l: the nearest node in that direction (the root first). */
    def step(dx: Int, dy: Int): Unit =
      val m = current()
      val from = selection.now().flatMap(m.byId.get).orElse(m.nodes.headOption)
      from.foreach { a =>
        val next =
          if selection.now().isEmpty then Some(a)
          else
            m.nodes.filter(_.id != a.id).flatMap { b =>
              val (ox, oy) = (b.x - a.x, b.y - a.y)
              val along = ox * dx + oy * dy
              val across = (ox * dy - oy * dx).abs
              Option.when(along > 1)(b -> (along + 2.5 * across))
            }.minByOption(_._2).map(_._1)
        next.foreach { n => selection.set(Some(n.id)); reveal(n) }
      }

    def onKey(e: dom.KeyboardEvent): Unit =
      val tag = e.target.asInstanceOf[dom.Element].tagName
      if tag != "INPUT" && tag != "TEXTAREA" && tag != "SELECT" && !Modal.isOpen && !e.ctrlKey && !e.metaKey && !e.altKey && !Keyboard.busy then
        def nav(dx: Int, dy: Int): Unit = { e.preventDefault(); step(dx, dy) }
        e.key match
          case "+" | "=" => zoomCenter(1.25)
          case "-"       => zoomCenter(0.8)
          case "0"       => fit()
          case "Escape"  => selection.set(None)
          case "h" | "ArrowLeft"  => nav(-1, 0)
          case "l" | "ArrowRight" => nav(1, 0)
          case "k" | "ArrowUp"    => nav(0, -1)
          case "j" | "ArrowDown"  => nav(0, 1)
          case " " =>
            // expand / collapse the selected deck (the root and cards have nothing to fold)
            selection.now().flatMap(current().byId.get).filter(_.kind == MapNodeKind.Deck).foreach { n => e.preventDefault(); toggle(n.id) }
          case "Enter" | "e" =>
            selection.now().flatMap(current().byId.get).foreach { n =>
              n.kind match
                case MapNodeKind.Card => s.now.cards.find(_.id == n.id).foreach { c => e.preventDefault(); Editor.openEdit(c) }
                case MapNodeKind.Deck if e.key == "Enter" => e.preventDefault(); Router.go(Page.Study(n.id, "review"))
                case _ => ()
            }
          case _         => ()

    def nodeView(n: MapNode, m: MindMap, q: String, sel: Option[String], links: Boolean): SvgElement =
      val matches = q.isEmpty || n.label.toLowerCase.contains(q)
      val anchor  = if n.side < 0 then "end" else "start"
      val dx      = if n.side < 0 then -12 else 12
      val isSel   = sel.contains(n.id)
      val common  = Seq(
        svg.cls := s"mm-node mm-${n.kind.toString.toLowerCase}",
        svg.cls("dim") := !matches,
        svg.cls("selected") := isSel,
        svg.transform := s"translate(${n.x},${n.y})",
        onClick --> { e => e.stopPropagation(); if !moved then selection.set(Some(n.id)) }
      )
      n.kind match
        case MapNodeKind.Root =>
          val w = math.max(120, n.label.length * 9 + 36)
          svg.g(common,
            svg.rect(svg.x := (-w / 2).toString, svg.y := "-20", svg.width := w.toString, svg.height := "40", svg.rx := "20", svg.fill := n.color),
            svg.text(svg.cls := "mm-root-label", svg.textAnchor := "middle", svg.y := "5", n.label))
        case MapNodeKind.Deck =>
          val label = if n.label.length > 26 then n.label.take(25) + "…" else n.label
          svg.g(common,
            svg.circle(svg.r := "6", svg.fill := n.color, svg.cls := "mm-dot"),
            svg.text(svg.cls := "mm-deck-label", svg.textAnchor := anchor, svg.x := dx.toString, svg.y := "-8", label),
            if n.childCount > 0 then
              svg.g(svg.cls := "mm-badge", svg.transform := s"translate(${if n.side < 0 then -14 else 14},8)",
                svg.rect(svg.x := (if n.side < 0 then "-34" else "0"), svg.y := "-9", svg.width := "34", svg.height := "18", svg.rx := "9"),
                svg.text(svg.textAnchor := "middle", svg.x := (if n.side < 0 then "-17" else "17"), svg.y := "4", s"+${n.childCount}"))
            else emptyNode,
            svg.g(svg.cls := "mm-toggle", svg.transform := s"translate(0,0)",
              Tooltip.on(if n.childCount > 0 then "Expand" else "Collapse"),
              onClick --> { e => e.stopPropagation(); if !moved then toggle(n.id) },
              svg.circle(svg.r := "10", svg.fill := "transparent"))
          )
        case MapNodeKind.Card =>
          val (fill, opacity) = n.strength match
            case None    => ("var(--surface)", 1.0)
            case Some(r) => (n.color, 0.25 + 0.75 * r)
          svg.g(common,
            Tooltip.on(n.strength.fold(s"${n.label} · new")(r => f"${n.label} · recall ${r * 100}%.0f%%")),
            svg.circle(svg.r := "5", svg.fill := fill, svg.fillOpacity := opacity.toString, svg.stroke := n.color, svg.cls := "mm-dot"),
            svg.text(svg.cls := "mm-card-label", svg.textAnchor := anchor, svg.x := (dx * 0.75).toString, svg.y := "4", n.label))
        case MapNodeKind.More =>
          svg.g(common,
            svg.text(svg.cls := "mm-more-label", svg.textAnchor := anchor, svg.x := "0", svg.y := "4", n.label))

    def edgePath(a: MapNode, b: MapNode, link: Boolean): String =
      if !link then
        val mx = (a.x + b.x) / 2
        s"M${a.x},${a.y} C$mx,${a.y} $mx,${b.y} ${b.x},${b.y}"
      else
        // bow the link away from the tree so it stays readable
        val (mx, my) = ((a.x + b.x) / 2, (a.y + b.y) / 2)
        val bow      = math.max(40, math.abs(a.y - b.y) * 0.25 + math.abs(a.x - b.x) * 0.15)
        val dir      = if (a.side + b.side) < 0 then -1 else 1
        s"M${a.x},${a.y} Q${mx + dir * bow},$my ${b.x},${b.y}"

    val canvas = svg.svg(
      svg.cls := "mm-canvas",
      svg.role := "img",
      svg.svgAttr("aria-label", com.raquo.laminar.codecs.StringAsIsCodec, None) := "Mind map of decks and cards",
      onMountCallback { ctx =>
        svgEl = Some(ctx.thisNode.ref)
        val r = ctx.thisNode.ref.getBoundingClientRect()
        size = (r.width, r.height)
        fit()
      },
      onMouseDown --> { e =>
        if e.button == 0 then
          drag = Some((e.clientX, e.clientY, view.now())); moved = false
      },
      documentEvents(_.onMouseMove) --> { e =>
        drag.foreach { case (x0, y0, v0) =>
          val (dx, dy) = (e.clientX - x0, e.clientY - y0)
          if math.abs(dx) + math.abs(dy) > 4 then moved = true
          if moved then view.set(v0.copy(tx = v0.tx + dx, ty = v0.ty + dy))
        }
      },
      documentEvents(_.onMouseUp) --> { _ => drag = None; dom.window.setTimeout(() => moved = false, 0) },
      onWheel --> { e =>
        e.preventDefault()
        val (mx, my) = localPoint(e)
        zoomAt(math.exp(-e.deltaY * 0.0015), mx, my)
      },
      onClick --> { _ => if !moved then selection.set(None) },
      svg.g(
        svg.transform <-- view.signal.map(v => s"translate(${v.tx},${v.ty}) scale(${v.k})"),
        children <-- map.combineWith(query.signal, selection.signal, showLinks.signal).map { case (m, q0, sel, links) =>
          val q = q0.trim.toLowerCase
          val edges = m.edges.filter(e => links || !e.link).flatMap { e =>
            for a <- m.byId.get(e.from); b <- m.byId.get(e.to) yield
              val col = if e.link then "var(--accent)" else b.color
              svg.path(
                svg.cls := (if e.link then "mm-edge mm-link" else s"mm-edge d${math.min(b.depth, 3)}"),
                svg.cls("dim") := q.nonEmpty && !(a.label.toLowerCase.contains(q) || b.label.toLowerCase.contains(q)),
                svg.d := edgePath(a, b, e.link),
                svg.stroke := col
              )
          }
          edges ++ m.nodes.map(n => nodeView(n, m, q, sel, links))
        }
      )
    )

    div(
      cls := "page mindmap-page",
      documentEvents(_.onKeyDown) --> (e => onKey(e)),
      windowEvents(_.onResize) --> { _ => svgEl.foreach { el => val r = el.getBoundingClientRect(); size = (r.width, r.height) } },
      div(
        cls := "page-head",
        h1("Mind map"),
        select(
          cls := "input inline",
          aria.label := "Deck",
          option(value := "all", "All decks", selected := rootDeck.isEmpty),
          s.now.decks.sortBy(_.name.toLowerCase).map(d => option(value := d.id, d.name, selected := rootDeck.contains(d.id))),
          onChange.mapToValue --> { d => Router.go(Page.MindMap(d)) }
        ),
        input(cls := "input inline mm-search", tpe := "search", placeholder := "Highlight…", aria.label := "Highlight nodes", controlled(value <-- query, onInput.mapToValue --> query)),
        div(cls := "spacer"),
        label(cls := "check small", input(tpe := "checkbox", controlled(checked <-- showCards, onClick.mapToChecked --> { b => showCards.set(b); dom.window.setTimeout(() => fit(), 0) })), " Cards"),
        label(cls := "check small", input(tpe := "checkbox", controlled(checked <-- showLinks, onClick.mapToChecked --> showLinks)), " [[Links]]"),
        button(cls := "btn small ghost nowrap",
          child.text <-- collapsed.signal.map(c => if c.isEmpty then "Collapse all" else "Expand all"),
          onClick --> { _ =>
            collapsed.set(if collapsed.now().isEmpty then s.now.decks.map(_.id).toSet - rootDeck.getOrElse("") else Set.empty)
            dom.window.setTimeout(() => fit(), 0)
          }),
      ),
      div(
        cls := "mm-wrap",
        canvas,
        div(
          cls := "zoom",
          button(cls := "btn small", aria.label := "Zoom out", "−", onClick --> { _ => zoomCenter(0.8) }),
          button(cls := "btn small", aria.label := "Fit to screen", "Fit", onClick --> { _ => fit() }),
          button(cls := "btn small", aria.label := "Zoom in", "+", onClick --> { _ => zoomCenter(1.25) })
        ),
        div(
          cls := "mm-legend small muted",
          span(svg.svg(svg.width := "12", svg.height := "12", svg.circle(svg.cx := "6", svg.cy := "6", svg.r := "5", svg.cls := "mm-legend-strong"))), " remembered well ",
          span(svg.svg(svg.width := "12", svg.height := "12", svg.circle(svg.cx := "6", svg.cy := "6", svg.r := "5", svg.cls := "mm-legend-weak"))), " fading ",
          span(svg.svg(svg.width := "12", svg.height := "12", svg.circle(svg.cx := "6", svg.cy := "6", svg.r := "5", svg.cls := "mm-legend-new"))), " new · ",
          span(cls := "mm-legend-link", "- - -"), " [[link]] · drag to pan, wheel or +/− to zoom, 0 to fit"
        ),
        child.maybe <-- selection.signal.combineWith(s.vault.signal).map { case (sel, v) => sel.flatMap(id => detail(id, v, collapsed, toggle, () => selection.set(None))) }
      )
    )

  /** Side panel for the selected node. */
  private def detail(id: String, v: Vault, collapsed: Var[Set[String]], toggle: String => Unit, close: () => Unit): Option[HtmlElement] =
    def panel(content: Modifier[HtmlElement]*): HtmlElement =
      div(cls := "mm-detail panel", button(cls := "icon mm-close", aria.label := "Close", "×", onClick --> { _ => close() }), content)
    v.cardById.get(id).map { c =>
      val outgoing = Links.all(v).collect { case (f, t) if f == c.id => t }
      val back     = Links.backlinks(v, c.id)
      def linkList(ids: List[String]) = ul(cls := "mm-links", ids.flatMap(i => v.cardById.get(i).map(_.front).orElse(v.deckById.get(i).map(_.name))).map(t => li(Markup.toPlain(t, 60))))
      panel(
        div(cls := "card-meta", span(cls := "dot", backgroundColor := v.deckById.get(c.deckId).map(_.color).getOrElse("#888")), span(v.deckName(c.deckId))),
        Ui.markupStatic(c.front, "q mm-q"),
        hr(),
        Ui.markupStatic(c.back, "a mm-a"),
        if outgoing.nonEmpty then div(h4("Links to"), linkList(outgoing)) else emptyNode,
        if back.nonEmpty then div(h4("Linked from"), linkList(back.map(_.id))) else emptyNode,
        p(cls := "small muted", "Link cards by writing ", code("[[front of another card]]"), " in a card."),
        div(cls := "row",
          button(cls := "btn small primary", "Edit", onClick --> { _ => Editor.openEdit(c) }),
          button(cls := "btn small", "Study deck", onClick --> { _ => Router.go(Page.Study(c.deckId, "review")) }))
      )
    }.orElse(v.deckById.get(id).map { d =>
      val cards = v.cards.count(_.deckId == d.id)
      panel(
        div(cls := "card-meta", span(cls := "dot", backgroundColor := d.color), strong(d.name)),
        if d.description.nonEmpty then p(cls := "small", d.description) else emptyNode,
        p(cls := "small muted", s"$cards card(s)"),
        div(cls := "row",
          button(cls := "btn small primary", "Study", onClick --> { _ => Router.go(Page.Study(d.id, "review")) }),
          button(cls := "btn small", "+ Card", onClick --> { _ => Editor.openNew(Some(d.id)) }),
          button(cls := "btn small", if collapsed.now().contains(d.id) then "Expand" else "Collapse", onClick --> { _ => toggle(d.id); close() })),
        div(cls := "row",
          button(cls := "btn small ghost", "Outline", onClick --> { _ => Router.go(Page.Outline(d.id)) }),
          button(cls := "btn small ghost", "Map this deck", onClick --> { _ => Router.go(Page.MindMap(d.id)) }))
      )
    })
