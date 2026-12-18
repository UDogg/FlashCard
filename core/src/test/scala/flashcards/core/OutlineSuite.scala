package flashcards.core

class OutlineSuite extends munit.FunSuite:
  val now = 1_700_000_000_000L

  val org = """#+TITLE: Test
    |# a comment
    |* Languages
    |** Spanish
    |*** hola   :greeting:drill:
    |    :PROPERTIES:
    |    :KIND: reversed
    |    :END:
    |    hello
    |*** TODO [#A] {{c1::Madrid}} is the capital of Spain
    |*** What is 2+2?
    |    :NOTES:
    |    basic arithmetic
    |    :END:
    |    4
    |* Science
    |** Line one of a long front
    |   line two of the front
    |   -----
    |   the answer
    |   * a markdown bullet stays in the answer
    |* Empty   :deck:
    |""".stripMargin

  test("parse: decks, card kinds, tags, notes, multi-line fronts and TODO keywords") {
    val p = Outline.parse(org)
    assertEquals(p.problems, Nil)
    assertEquals(p.decks, List(List("Languages"), List("Languages", "Spanish"), List("Science"), List("Empty")))
    val List(hola, madrid, sum, long) = p.cards: @unchecked
    assertEquals(hola.kind, CardKind.Reversed)
    assertEquals(hola.tags, List("greeting"))
    assertEquals(hola.back, "hello")
    assertEquals(hola.deckPath, List("Languages", "Spanish"))
    assertEquals(madrid.kind, CardKind.Cloze)
    assertEquals(madrid.front, "{{c1::Madrid}} is the capital of Spain")
    assertEquals(sum.notes, "basic arithmetic")
    assertEquals(sum.back, "4")
    assertEquals(long.front, "Line one of a long front\nline two of the front")
    assertEquals(long.back, "the answer\n* a markdown bullet stays in the answer")
  }

  test("parse: reports cards outside decks and cards without an answer, with line numbers") {
    val p = Outline.parse("* lonely question\n* Deck\n** no answer here\n** fine\n   yes\n")
    assertEquals(p.cards.map(_.front), List("fine"))
    assertEquals(p.problems.map(_.line), List(1, 3))
  }

  test("apply: creates decks and cards, then round-trips through render without changes") {
    val (v1, s1) = Outline.applyTo(Vault.empty("t", now), org, Set.empty, now, deleteMissing = false)
    assertEquals((s1.added, s1.updated), (4, 0))
    assert(s1.decksCreated.contains("Languages::Spanish"))
    assert(v1.decks.exists(_.name == "Empty"))
    val text = Outline.render(v1, Set.empty)
    val (v2, s2) = Outline.applyTo(v1, text, Set.empty, now + 1, deleteMissing = true)
    assertEquals((s2.added, s2.updated, s2.deleted, s2.unchanged), (0, 0, 0, 4))
    assert(v2 eq v1, "an unchanged outline must not touch the vault")
  }

  test("apply: a sample vault round-trips unchanged, and grouping headings do not become decks") {
    val v = Samples.vault("s", now)
    assert(v.decks.exists(_.name.contains("::")), "samples should include a sub-deck")
    val (v2, sum) = Outline.applyTo(v, Outline.render(v, Set.empty), Set.empty, now, deleteMissing = true)
    assertEquals(sum.decksCreated, Nil)
    assertEquals(sum.changes, 0)
    assert(v2 eq v)
  }

  test("apply: edits keep the card id and its review history; removed cards are only deleted on request") {
    val base  = Samples.vault("s", now)
    val deck  = base.decks.filter(d => d.path.size == 1 && base.cards.count(_.deckId == d.id) > 1).head
    val card  = base.cards.find(c => c.deckId == deck.id && c.kind == CardKind.Basic).get
    val item  = StudyItem(card, "0", card.schedule("0"), QueueKind.New)
    val rated = Study.answer(base, item, Rating.Good, now, 1000)
    assert(Outline.render(rated, Set(deck.id)).contains(s":ID: ${card.id}"))
    // an outline with only this card, its answer changed
    val text = s"* ${deck.name}\n" + Outline.renderCard(rated.cardById(card.id).copy(back = "a brand new answer"), 2)
    val (_, preview) = Outline.applyTo(rated, text, Set(deck.id), now, deleteMissing = false)
    assertEquals(preview.missing, rated.cards.count(_.deckId == deck.id) - 1)
    assertEquals(preview.deleted, 0)
    val (after, s) = Outline.applyTo(rated, text, Set(deck.id), now, deleteMissing = true)
    assertEquals((s.updated, s.added), (1, 0))
    val c2 = after.cardById(card.id)
    assertEquals(c2.back, "a brand new answer")
    assertEquals(c2.schedules, rated.cardById(card.id).schedules)
    assert(c2.schedules("0").reps > 0)
    assertEquals(after.cards.count(_.deckId == deck.id), 1)
    assert(after.reviews.exists(_.cardId == card.id))
  }

class LinksAndMapSuite extends munit.FunSuite:
  val now = 1_700_000_000_000L

  test("wiki links render as search links and resolve to cards or decks") {
    val html = Markup.toHtml("See [[Photosynthesis]] and [[Mitochondria|the powerhouse]]")
    assert(html.contains("""<a class="wikilink" href="#/browse?q=%22Photosynthesis%22">Photosynthesis</a>"""), html)
    assert(html.contains(">the powerhouse</a>"))
    assertEquals(Markup.toPlain("see [[A|b]] and [[C]]"), "see b and C")
    assert(!Markup.toHtml("""[[x" onclick="y]]""").contains("onclick=\""), "attribute injection must be impossible")

    val v0 = Vault.empty("t", now)
    val d  = v0.decks.head
    val v1 = VaultOps.addCard(v0, Card("a", d.id, front = "Photosynthesis", back = "light → sugar"), now)
    val v2 = VaultOps.addCard(v1, Card("b", d.id, front = "Chlorophyll", back = "used in [[photosynthesis]], see [[" + d.name + "]] and [[nothing]]"), now)
    assertEquals(Links.all(v2).toSet, Set("b" -> "a", "b" -> d.id))
    assertEquals(Links.backlinks(v2, "a").map(_.id), List("b"))
  }

  test("mind map: both sides used, parents centred on children, collapsing and card limits") {
    val v = Samples.vault("s", now)
    val m = MindMap.build(v, None, now)
    val root = m.byId(MindMap.RootId)
    assertEquals((root.x, root.y), (0.0, 0.0))
    assert(m.nodes.exists(_.side == 1) && m.nodes.exists(_.side == -1))
    assertEquals(m.nodes.count(_.kind == MapNodeKind.Card), v.cards.count(!_.suspended))
    // every deck sits between its first and last child
    m.nodes.filter(_.kind == MapNodeKind.Deck).foreach { d =>
      val ys = m.edges.filter(e => !e.link && e.from == d.id).map(e => m.byId(e.to).y)
      if ys.nonEmpty then assertEqualsDouble(d.y, (ys.min + ys.max) / 2, 1e-9)
    }
    // no two nodes on the same side and column overlap
    m.nodes.groupBy(n => (n.side, n.depth)).values.foreach { col =>
      val ys = col.map(_.y).sorted
      ys.zip(ys.drop(1)).foreach { case (a, b) => assert(b - a >= MindMap.RowHeight - 1e-9) }
    }
    val deck = v.decks.maxBy(d => v.cards.count(_.deckId == d.id))
    val c = MindMap.build(v, None, now, collapsed = Set(deck.id))
    assertEquals(c.byId(deck.id).childCount, v.cards.count(c => c.deckId == deck.id && !c.suspended))
    val lim = MindMap.build(v, Some(deck.id), now, maxCards = 1)
    assert(lim.nodes.exists(_.kind == MapNodeKind.More))
    assertEquals(lim.nodes.head.id, deck.id)
  }
