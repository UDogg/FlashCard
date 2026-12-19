package flashcards.core

class FsrsSuite extends munit.FunSuite:
  val s0  = Settings(fuzz = false)
  val t0  = 1_700_000_000_000L
  val day = Fsrs.DayMs

  test("new card rated Good enters learning step 2 (10m)") {
    val n = Fsrs.review(Schedule(), Rating.Good, t0, s0)
    assertEquals(n.state, CardState.Learning)
    assertEquals(n.step, 1)
    assertEquals(n.due, t0 + 10 * Fsrs.MinuteMs)
  }

  test("new card rated Easy graduates immediately") {
    val n = Fsrs.review(Schedule(), Rating.Easy, t0, s0)
    assertEquals(n.state, CardState.Review)
    assert(n.scheduledDays >= 2)
  }

  test("learning card graduates after final step") {
    val a = Fsrs.review(Schedule(), Rating.Good, t0, s0)
    val b = Fsrs.review(a, Rating.Good, a.due, s0)
    assertEquals(b.state, CardState.Review)
    assert(b.scheduledDays >= 1)
  }

  test("review intervals are strictly ordered hard < good < easy and grow over time") {
    val learnt = Fsrs.review(Fsrs.review(Schedule(), Rating.Good, t0, s0), Rating.Good, t0 + 600000, s0)
    val p      = Fsrs.preview(learnt, learnt.due, s0)
    assert(p(Rating.Hard).scheduledDays < p(Rating.Good).scheduledDays)
    assert(p(Rating.Good).scheduledDays < p(Rating.Easy).scheduledDays)
    val next = p(Rating.Good)
    val after = Fsrs.review(next, Rating.Good, next.due, s0)
    assert(after.scheduledDays > next.scheduledDays)
  }

  test("lapse moves review card to relearning and lowers stability") {
    val r  = Schedule(CardState.Review, t0, stability = 20, difficulty = 5, reps = 5, lastReview = t0 - 20 * day, scheduledDays = 20)
    val l  = Fsrs.review(r, Rating.Again, t0, s0)
    assertEquals(l.state, CardState.Relearning)
    assertEquals(l.lapses, 1)
    assert(l.stability < r.stability)
  }

  test("retrievability equals desired retention at the scheduled interval") {
    val s = 10.0
    val i = s / Fsrs.Factor * (math.pow(0.9, 1 / Fsrs.Decay) - 1)
    assertEqualsDouble(Fsrs.retrievability(i, s), 0.9, 1e-9)
  }

  test("interval formatting") {
    assertEquals(Fsrs.formatInterval(0, 30_000), "<1m")
    assertEquals(Fsrs.formatInterval(0, 10 * Fsrs.MinuteMs), "10m")
    assertEquals(Fsrs.formatInterval(0, 3 * day), "3d")
  }

class ClozeMarkupSuite extends munit.FunSuite:
  test("cloze numbers and rendering") {
    val t = "{{c1::Paris}} is the capital of {{c2::France::country}}"
    assertEquals(Cloze.numbers(t), List(1, 2))
    val q = Cloze.render(t, 2, revealed = false)
    assert(q.startsWith("Paris is the capital of "))
    assert(q.contains("[country]"))
    assertEquals(Cloze.answerFor(t, 1), "Paris")
    assertEquals(Card("x", "d", CardKind.Cloze, t).variants, List("c1", "c2"))
  }

  test("markup escapes html and renders formatting") {
    val html = Markup.toHtml("<script>alert(1)</script> **bold** *it* `x<y`")
    assert(!html.contains("<script>"))
    assert(html.contains("&lt;script&gt;"))
    assert(html.contains("<strong>bold</strong>"))
    assert(html.contains("<em>it</em>"))
    assert(html.contains("<code>x&lt;y</code>"))
  }

  test("markup only allows http(s) links") {
    assert(Markup.toHtml("[a](https://x.org)").contains("href=\"https://x.org\""))
    assert(!Markup.toHtml("[a](javascript:alert(1))").contains("href"))
    assert(Markup.toHtml("![x](data:image/png;base64,iVBORw0K=)").contains("src=\"data:image/png;base64,iVBORw0K=\""))
    assert(!Markup.toHtml("![x](data:text/html;base64,PHNjcmlwdD4=)").contains("<img"))
  }

  test("markup lists and code blocks") {
    val html = Markup.toHtml("- a\n- b\n\n```\nlet x = 1\n```")
    assert(html.contains("<ul><li>a</li><li>b</li></ul>"))
    assert(html.contains("<pre><code>let x = 1</code></pre>"))
  }

class QueryStudySuite extends munit.FunSuite:
  val now   = 1_700_000_000_000L
  val clock = DayClock(0, 4)

  def sample: Vault =
    val base = Vault.empty("t", now)
    val (v1, spanish) = VaultOps.addDeck(base, "Languages::Spanish", now)
    val d0 = v1.decks.head.id
    val cards = List(
      Card("a", d0, front = "Capital of France?", back = "Paris", tags = List("geo"), createdAt = 1),
      Card("b", d0, front = "2+2", back = "4", tags = List("math"), createdAt = 2, suspended = true),
      Card("c", spanish.id, kind = CardKind.Reversed, front = "perro", back = "dog", tags = List("animals"), createdAt = 3),
      Card("d", spanish.id, front = "gato", back = "cat", flag = 2, createdAt = 4,
        schedules = Map("0" -> Schedule(CardState.Review, now - 1000, 5, 5, 3, lastReview = now - 5 * Fsrs.DayMs, scheduledDays = 5)))
    )
    v1.copy(cards = cards)

  test("query language") {
    val v = sample
    def ids(q: String) = Query.run(v, q, now, clock.dayStart(now)).map(_.id).toSet
    assertEquals(ids("tag:geo"), Set("a"))
    assertEquals(ids("deck:languages"), Set("c", "d"))
    assertEquals(ids("is:suspended"), Set("b"))
    assertEquals(ids("is:due"), Set("d"))
    assertEquals(ids("flag:2"), Set("d"))
    assertEquals(ids("-deck:languages -is:suspended"), Set("a"))
    assertEquals(ids("paris OR dog"), Set("a", "c"))
    assertEquals(ids("\"capital of\""), Set("a"))
    assertEquals(ids("kind:reversed"), Set("c"))
  }

  test("queue contains learning/review/new, buries siblings and respects suspension") {
    val v = sample
    val q = Study.buildQueue(v, Set.empty, now, clock)
    assertEquals(q.reviews.map(_.card.id), List("d"))
    assertEquals(q.news.map(_.card.id), List("a", "c")) // only one variant of reversed card "c"
    assert(!q.news.exists(_.card.id == "b"))
  }

  test("answering records a review and buries the sibling for today") {
    var v = sample
    val item = Study.buildQueue(v, Set.empty, now, clock).news.find(_.card.id == "c").get
    v = Study.answer(v, item, Rating.Good, now, 1500)
    assertEquals(v.reviews.size, 1)
    val q = Study.buildQueue(v, Set.empty, now, clock)
    assert(!q.news.exists(_.card.id == "c"))
    assertEquals(q.learnAhead.map(_.key), List("c/0"))
  }

  test("daily new limit is enforced per deck") {
    val v  = sample
    val d0 = v.decks.head
    val limited = v.copy(decks = v.decks.map(d => if d.id == d0.id then d.copy(newPerDay = 0) else d))
    val q = Study.buildQueue(limited, Set.empty, now, clock)
    assertEquals(q.news.map(_.card.id), List("c"))
  }

  test("deck scope includes sub-decks") {
    val v       = sample
    val parent  = VaultOps.addDeck(v, "Languages", now)
    val scope   = Study.scopeDecks(parent._1, Set(parent._2.id))
    assert(scope.contains(v.decks.find(_.name == "Languages::Spanish").get.id))
  }

  test("typed answer diff") {
    assert(Diff.isCorrect("Paris", "  paris "))
    val segs = Diff.compare("Paris", "Pariss")
    assertEquals(segs.map(_.op), List(Diff.Op.Same, Diff.Op.Extra))
    assert(Diff.similarity("color", "colour") > 0.8)
  }

  test("day clock rolls over at the configured hour") {
    val c = DayClock(0, 4)
    val threeAm = 1_700_000_000_000L - (1_700_000_000_000L % Fsrs.DayMs) + 3 * 3600_000L
    assertEquals(c.dayIndex(threeAm), c.dayIndex(threeAm - 3600_000L * 10))
    assertEquals(c.dayIndex(threeAm + 3600_000L * 2), c.dayIndex(threeAm) + 1)
  }

  test("stats summary") {
    var v    = sample
    val item = Study.buildQueue(v, Set.empty, now, clock).reviews.head
    v = Study.answer(v, item, Rating.Good, now, 2000)
    val s = Stats.compute(v, Set.empty, now, clock)
    assertEquals(s.totalCards, 4)
    assertEquals(s.reviewsToday, 1)
    assertEquals(s.streakDays, 1)
    assertEquals(s.trueRetention30d, Some(1.0))
  }

class ImportMergeCodecSuite extends munit.FunSuite:
  val now = 1_700_000_000_000L

  test("csv round trip with quotes, commas and newlines") {
    val rows = List(List("a,b", "say \"hi\"", "line1\nline2"), List("x", "", "z"))
    assertEquals(Csv.parse(Csv.write(rows, ','), ','), rows)
  }

  test("import with header, new decks and duplicate skipping") {
    val v   = Vault.empty("t", now)
    val csv = "question,answer,tags,deck\nWhat is 2+2?,4,math easy,Math\nCapital of Peru?,Lima,,\nWhat is 2+2?,4,,Math\n"
    val r   = Csv.importInto(v, csv, v.decks.head.id, now)
    assertEquals(r.added, 2)
    assertEquals(r.skipped, 1)
    assertEquals(r.decksCreated, 1)
    assertEquals(r.vault.cards.find(_.front == "What is 2+2?").map(_.tags), Some(List("math", "easy")))
  }

  test("tsv import auto-detects cloze") {
    val v = Vault.empty("t", now)
    val r = Csv.importInto(v, "{{c1::Oxygen}} has atomic number 8\t\n", v.decks.head.id, now)
    assertEquals(r.vault.cards.head.kind, CardKind.Cloze)
  }

  test("vault json round trip and forward compatibility") {
    val v    = Csv.importInto(Vault.empty("t", now), "a,b\nc,d\n", "", now).vault
    val back = Codec.vaultFromJson(Codec.vaultToJson(v))
    assertEquals(back, Right(v))
    assert(Codec.vaultFromJson("""{"schemaVersion":99,"id":"x","name":"y"}""").isLeft)
    // missing optional fields fall back to defaults
    assertEquals(Codec.vaultFromJson("""{"id":"x","name":"y"}""").map(_.settings.desiredRetention), Right(0.9))
  }

  test("merge is commutative, keeps newest edits and honours deletions") {
    val base = Vault.empty("t", now)
    val d    = base.decks.head.id
    val c1   = Card("c1", d, front = "q1", back = "a1", updatedAt = 1)
    val c2   = Card("c2", d, front = "q2", back = "a2", updatedAt = 1)
    val a    = base.copy(cards = List(c1.copy(back = "edited", updatedAt = 5), c2), updatedAt = 10)
    val b    = base.copy(cards = List(c1, Card("c3", d, front = "q3", back = "a3")), deletedIds = List("c2"), updatedAt = 11,
      reviews = List(ReviewLog("c1", "0", 3, 100, CardState.New)))
    val ab = Merge.merge(a, b)
    val ba = Merge.merge(b, a)
    assertEquals(ab.cards.map(_.id).toSet, Set("c1", "c3"))
    assertEquals(ab.cardById("c1").back, "edited")
    assertEquals(ab.cards.toSet, ba.cards.toSet)
    assertEquals(ab.reviews.size, 1)
    assertEquals(Merge.merge(ab, ab).cards.toSet, ab.cards.toSet)
  }

  test("envelope parsing validates the format") {
    val kem = KemParams(encapsulationKey = "EK", wrappedSeed = "WS", ciphertext = "KC")
    val e = Envelope(kdf = KdfParams(salt = "AAAA"), kem = Some(kem), cipher = CipherParams(iv = "BBBB"), ciphertext = "CCCC")
    assertEquals(Envelope.parse(Envelope.toJson(e)), Right(e))
    // every field must be written explicitly so the Java reader accepts browser-written files
    val json = Envelope.toJson(e)
    List("\"format\"", "\"version\": 2", "PBKDF2-SHA256", "AES-256-GCM", "\"iterations\"", "ML-KEM-768", "HKDF-SHA256", "\"encapsulationKey\"")
      .foreach(k => assert(json.contains(k), k))
    assert(Envelope.parse("""{"format":"other"}""").isLeft)
    // version 1 files still parse, and are written back without a "kem" key
    val v1 = e.copy(version = 1, kem = None)
    assertEquals(Envelope.parse(Envelope.toJson(v1)), Right(v1))
    assert(!Envelope.toJson(v1).contains("kem"))
    assert(Envelope.parse(Envelope.toJson(e.copy(kem = None))).isLeft, "version 2 needs ML-KEM parameters")
    assert(Envelope.parse(Envelope.toJson(e.copy(kem = Some(kem.copy(name = "ML-KEM-512"))))).isLeft)
    assert(Envelope.parse(Envelope.toJson(e.copy(version = 3))).isLeft)
  }

  test("validation and bulk operations") {
    val v  = Vault.empty("t", now)
    val d  = v.decks.head.id
    assert(VaultOps.validate(Card("", d, CardKind.Cloze, "no cloze here")).nonEmpty)
    assert(VaultOps.validate(Card("", d, front = "q", back = "a")).isEmpty)
    val v2 = VaultOps.addCard(v, Card("", d, front = "q", back = "a", tags = List("x, y")), now)
    val id = v2.cards.head.id
    assertEquals(v2.cards.head.tags, List("x", "y"))
    val v3 = VaultOps.setSuspended(VaultOps.addTags(v2, Set(id), List("z"), now), Set(id), true, now)
    assert(v3.cards.head.suspended)
    assertEquals(v3.cards.head.tags, List("x", "y", "z"))
    val v4 = VaultOps.deleteCards(v3, Set(id), now)
    assert(v4.cards.isEmpty)
    assert(v4.deletedIds.contains(id))
    assert(v4.audit.map(_.action).containsSlice(List("card.create", "cards.tag", "cards.suspend", "cards.delete")))
  }
