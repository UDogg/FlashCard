package flashcards.core

/** Starter content: the five cards from the original desktop prototype plus examples of every card type. */
object Samples:
  def vault(name: String, now: Long): Vault =
    val general  = Deck(Ids.next(), "General Knowledge", "The original five flashcards from the first prototype", "#5b6cff", createdAt = now)
    val spanish  = Deck(Ids.next(), "Languages::Spanish", "Basic vocabulary, both directions", "#f47230", createdAt = now)
    val science  = Deck(Ids.next(), "Science", "Cloze deletions and formatting examples", "#00b894", createdAt = now)
    val cs       = Deck(Ids.next(), "Computer Science", "Type-in answers and code", "#6a4ce2", createdAt = now)
    var t        = now
    def card(d: Deck, kind: CardKind, front: String, back: String, tags: List[String], notes: String = ""): Card =
      t += 1
      Card(Ids.next(), d.id, kind, front, back, notes, tags, createdAt = t, updatedAt = t)

    val cards = List(
      card(general, CardKind.Basic, "What is the capital of France?", "Paris", List("geography")),
      card(general, CardKind.Basic, "Who wrote *To Kill a Mockingbird*?", "Harper Lee", List("literature")),
      card(general, CardKind.Basic, "What is the chemical symbol for gold?", "**Au** (from Latin *aurum*)", List("chemistry")),
      card(general, CardKind.Basic, "What planet is known as the Red Planet?", "Mars", List("astronomy")),
      card(general, CardKind.Basic, "In computing, what does **CPU** stand for?", "Central Processing Unit", List("computing")),
      card(spanish, CardKind.Reversed, "el perro", "the dog", List("animals")),
      card(spanish, CardKind.Reversed, "el gato", "the cat", List("animals")),
      card(spanish, CardKind.Reversed, "la biblioteca", "the library", List("places"), "False friend: *librería* means bookshop."),
      card(spanish, CardKind.Reversed, "hablar", "to speak", List("verbs")),
      card(science, CardKind.Cloze, "Water is made of {{c1::two}} hydrogen atoms and {{c2::one::number}} oxygen atom.", "H₂O", List("chemistry")),
      card(science, CardKind.Cloze, "The powerhouse of the cell is the {{c1::mitochondrion}}.", "", List("biology")),
      card(science, CardKind.Basic, "Newton's three laws of motion", "1. Inertia\n2. **F = m·a**\n3. Action = −reaction", List("physics")),
      card(cs, CardKind.TypeIn, "Which data structure is LIFO?", "stack", List("data-structures")),
      card(cs, CardKind.TypeIn, "Big-O of binary search?", "O(log n)", List("algorithms")),
      card(cs, CardKind.Basic, "Scala: call a Java static method `Math.max` on two ints", "```\nMath.max(1, 2)\n```\nJava statics are called directly from Scala.", List("scala", "java"))
    )
    Vault(
      id = Ids.next(),
      name = name,
      decks = List(general, spanish, science, cs),
      cards = cards,
      createdAt = now,
      updatedAt = now,
      audit = List(AuditEntry(now, "vault.create", s"$name (with sample cards)"))
    )
