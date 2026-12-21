package com.iris.reader.feature.notes.dictionary

import java.util.Locale

object EnglishMorphologyFallback {

    private val IRREGULAR_LEMMAS: Map<String, String> = mapOf(
        "matrices" to "matrix",
        "vertices" to "vertex",
        "indices" to "index",
        "appendices" to "appendix",
        "axes" to "axis",
        "analyses" to "analysis",
        "bases" to "basis",
        "crises" to "crisis",
        "hypotheses" to "hypothesis",
        "theses" to "thesis",
        "phenomena" to "phenomenon",
        "criteria" to "criterion",
        "children" to "child",
        "men" to "man",
        "women" to "woman",
        "people" to "person",
        "mice" to "mouse",
        "teeth" to "tooth",
        "feet" to "foot",
        "geese" to "goose",
        "oxen" to "ox",
        "went" to "go",
        "gone" to "go",
        "was" to "be",
        "were" to "be",
        "been" to "be",
        "had" to "have",
        "did" to "do",
        "done" to "do",
        "saw" to "see",
        "seen" to "see",
        "took" to "take",
        "taken" to "take",
        "made" to "make",
        "gave" to "give",
        "given" to "give",
        "wrote" to "write",
        "written" to "write",
        "spoke" to "speak",
        "spoken" to "speak",
        "knew" to "know",
        "known" to "know",
        "thought" to "think",
        "brought" to "bring",
        "bought" to "buy",
        "caught" to "catch",
        "taught" to "teach",
        "found" to "find",
        "kept" to "keep",
        "left" to "leave",
        "felt" to "feel",
        "built" to "build",
        "sent" to "send",
        "spent" to "spend",
        "held" to "hold",
        "understood" to "understand",
        "began" to "begin",
        "begun" to "begin",
        "broke" to "break",
        "broken" to "break",
        "chose" to "choose",
        "chosen" to "choose",
        "drove" to "drive",
        "driven" to "drive",
        "ran" to "run",
        "better" to "good",
        "best" to "good",
        "worse" to "bad",
        "worst" to "bad",
        "further" to "far",
        "furthest" to "far",
    )

    private val SURROUNDING_PUNCT = charArrayOf(
        '.', ',', ';', ':', '!', '?', '"', '\'', '“', '”', '‘', '’',
        '(', ')', '[', ']', '{', '}', '—', '–', '-',
    )

    fun generateCandidates(rawWord: String): List<String> {
        val normalized = rawWord.trim()
            .trim(*SURROUNDING_PUNCT)
            .lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return emptyList()

        val candidates = LinkedHashSet<String>()

        fun add(stem: String) {
            val s = stem.trim()
            if (s.length >= 2 && s != normalized) {
                candidates.add(s)
            }
        }

        // 1. Irregular table
        IRREGULAR_LEMMAS[normalized]?.let { add(it) }

        // 2. Possessive strip
        val baseWord = when {
            normalized.endsWith("'s") || normalized.endsWith("’s") -> {
                val stripped = normalized.dropLast(2)
                add(stripped)
                stripped
            }
            else -> normalized
        }

        // 3. Plural / 3rd-person singular
        if (baseWord.length > 3) {
            when {
                baseWord.endsWith("ies") && baseWord.length > 4 -> {
                    add(baseWord.dropLast(3) + "y")
                }
                baseWord.endsWith("ves") && baseWord.length > 4 -> {
                    val stem = baseWord.dropLast(3)
                    add(stem + "f")
                    add(stem + "fe")
                }
                baseWord.endsWith("es") -> {
                    val withoutEs = baseWord.dropLast(2)
                    if (
                        withoutEs.endsWith("s") ||
                        withoutEs.endsWith("x") ||
                        withoutEs.endsWith("z") ||
                        withoutEs.endsWith("ch") ||
                        withoutEs.endsWith("sh") ||
                        withoutEs.endsWith("o")
                    ) {
                        add(withoutEs)
                    }
                    add(baseWord.dropLast(1))
                }
                baseWord.endsWith("s") &&
                    !baseWord.endsWith("ss") &&
                    !baseWord.endsWith("us") &&
                    !baseWord.endsWith("is") -> {
                    add(baseWord.dropLast(1))
                }
            }
        }

        // 4. Past tense / participle (-ied / -ed)
        if (baseWord.endsWith("ied") && baseWord.length > 4) {
            add(baseWord.dropLast(3) + "y")
        } else if (baseWord.endsWith("ed") && baseWord.length > 3) {
            val stem = baseWord.dropLast(2)
            if (stem.length >= 2 && stem.last() == stem[stem.lastIndex - 1] && isConsonant(stem.last())) {
                add(stem.dropLast(1))
            }
            add(stem)
            add(baseWord.dropLast(1))
        }

        // 5. Gerund / present participle (-ying / -ing)
        if (baseWord.endsWith("ying") && baseWord.length > 4) {
            add(baseWord.dropLast(4) + "ie")
        }
        if (baseWord.endsWith("ing") && baseWord.length > 4) {
            val stem = baseWord.dropLast(3)
            if (stem.length >= 2 && stem.last() == stem[stem.lastIndex - 1] && isConsonant(stem.last())) {
                add(stem.dropLast(1))
            }
            add(stem)
            add(stem + "e")
        }

        // 6. Comparative / superlative (-ier/-iest/-er/-est)
        if (baseWord.endsWith("ier") && baseWord.length > 4) {
            add(baseWord.dropLast(3) + "y")
        } else if (baseWord.endsWith("iest") && baseWord.length > 5) {
            add(baseWord.dropLast(4) + "y")
        } else if (baseWord.endsWith("er") && baseWord.length > 4) {
            val stem = baseWord.dropLast(2)
            if (stem.length >= 2 && stem.last() == stem[stem.lastIndex - 1] && isConsonant(stem.last())) {
                add(stem.dropLast(1))
            }
            add(stem)
            add(baseWord.dropLast(1))
        } else if (baseWord.endsWith("est") && baseWord.length > 5) {
            val stem = baseWord.dropLast(3)
            if (stem.length >= 2 && stem.last() == stem[stem.lastIndex - 1] && isConsonant(stem.last())) {
                add(stem.dropLast(1))
            }
            add(stem)
            add(baseWord.dropLast(2))
        }

        return candidates.toList()
    }

    private fun isConsonant(c: Char): Boolean = c in 'a'..'z' && c !in "aeiou"
}
