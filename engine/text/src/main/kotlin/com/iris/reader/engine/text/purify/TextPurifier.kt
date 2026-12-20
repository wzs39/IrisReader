package com.iris.reader.engine.text.purify

import java.util.regex.Matcher
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

typealias ReplaceRule = com.iris.reader.core.model.ReplaceRule

data class RuleError(
    val ruleId: String,
    val ruleName: String,
    val reason: String,
)

data class PurifyResult(
    val text: String,
    val appliedRuleCount: Int,
    val errors: List<RuleError>,
)

object TextPurifier {
    const val DEFAULT_TIMEOUT_MILLIS: Long = 150L
    const val DEFAULT_MAX_REGEX_STEPS: Int = 250_000

    private class RegexGuardExceededException(message: String) : RuntimeException(message)

    private class StepBudget(val maxSteps: Int, val deadlineNanos: Long) {
        var steps: Int = 0

        fun tick() {
            steps++
            if (steps > maxSteps) {
                throw RegexGuardExceededException("Regex step limit exceeded ($maxSteps)")
            }
            if ((steps and 0x3FF) == 0 && System.nanoTime() > deadlineNanos) {
                throw RegexGuardExceededException("Regex timeout exceeded")
            }
        }
    }

    private class GuardedCharSequence(
        private val delegate: CharSequence,
        private val budget: StepBudget,
    ) : CharSequence {
        override val length: Int
            get() = delegate.length

        override fun get(index: Int): Char {
            budget.tick()
            return delegate[index]
        }

        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence =
            GuardedCharSequence(delegate.subSequence(startIndex, endIndex), budget)

        override fun toString(): String = delegate.toString()
    }

    fun purify(
        text: String,
        rules: List<ReplaceRule>,
        bookId: String? = null,
        perRuleTimeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
        maxRegexSteps: Int = DEFAULT_MAX_REGEX_STEPS,
    ): PurifyResult {
        if (text.isEmpty() || rules.isEmpty()) {
            return PurifyResult(text = text, appliedRuleCount = 0, errors = emptyList())
        }

        // Apply enabled rules: book-scoped rules run BEFORE global rules, then higher priority first.
        val activeRules = rules
            .filter { rule ->
                rule.isEnabled &&
                    rule.pattern.isNotEmpty() &&
                    (rule.scopeBookId == null || rule.scopeBookId == bookId)
            }
            .sortedWith(
                compareByDescending<ReplaceRule> { it.scopeBookId != null && it.scopeBookId == bookId }
                    .thenByDescending { it.priority },
            )

        var current = text
        var appliedCount = 0
        val errors = ArrayList<RuleError>()

        for (rule in activeRules) {
            if (!rule.isRegex) {
                current = current.replace(rule.pattern, rule.replacement)
                appliedCount++
                continue
            }

            val compiled = try {
                Pattern.compile(rule.pattern)
            } catch (ex: PatternSyntaxException) {
                errors.add(
                    RuleError(
                        ruleId = rule.id,
                        ruleName = rule.name,
                        reason = "Invalid regex syntax: ${ex.description}",
                    ),
                )
                continue
            }

            val deadlineNanos = System.nanoTime() + perRuleTimeoutMillis * 1_000_000L
            val next = try {
                applyRegexByParagraph(
                    text = current,
                    pattern = compiled,
                    replacement = rule.replacement,
                    deadlineNanos = deadlineNanos,
                    maxSteps = maxRegexSteps,
                )
            } catch (ex: RegexGuardExceededException) {
                errors.add(
                    RuleError(
                        ruleId = rule.id,
                        ruleName = rule.name,
                        reason = ex.message ?: "Regex guard triggered",
                    ),
                )
                continue
            } catch (ex: IllegalArgumentException) {
                errors.add(
                    RuleError(
                        ruleId = rule.id,
                        ruleName = rule.name,
                        reason = "Invalid replacement syntax: ${ex.message}",
                    ),
                )
                continue
            } catch (ex: IndexOutOfBoundsException) {
                errors.add(
                    RuleError(
                        ruleId = rule.id,
                        ruleName = rule.name,
                        reason = "Replacement group out of bounds: ${ex.message}",
                    ),
                )
                continue
            }

            current = next
            appliedCount++
        }

        return PurifyResult(
            text = current,
            appliedRuleCount = appliedCount,
            errors = errors,
        )
    }

    private fun applyRegexByParagraph(
        text: String,
        pattern: Pattern,
        replacement: String,
        deadlineNanos: Long,
        maxSteps: Int,
    ): String {
        val parts = text.split('\n')
        val out = StringBuilder(text.length)
        val budget = StepBudget(maxSteps = maxSteps, deadlineNanos = deadlineNanos)
        for (i in parts.indices) {
            val guarded = GuardedCharSequence(parts[i], budget)
            val matcher: Matcher = pattern.matcher(guarded)
            val replaced = replaceAllSafely(matcher, replacement)
            out.append(replaced)
            if (i < parts.lastIndex) {
                out.append('\n')
            }
        }
        return out.toString()
    }

    private fun replaceAllSafely(matcher: Matcher, replacement: String): String {
        val sb = StringBuffer()
        while (matcher.find()) {
            matcher.appendReplacement(sb, replacement)
        }
        matcher.appendTail(sb)
        return sb.toString()
    }
}
