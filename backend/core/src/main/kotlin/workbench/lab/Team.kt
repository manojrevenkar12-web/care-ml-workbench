package workbench.lab

import workbench.annotation.EntitySpan
import workbench.annotation.Label
import workbench.model.Features
import kotlin.random.Random

/**
 * Simulated annotators. Working from scratch they are slower and miss, mislabel or cut short
 * some entities. Working from a model's suggestion they are faster, but they keep a wrong
 * suggestion with probability [LabConfig.anchoring] and look less hard for what the model
 * missed: the well-known anchoring effect of pre-labelling. Now and then one of them "fixes" a
 * placeholder back to a name they think they heard.
 */
class LabAnnotator(val id: String, private val speed: Double, private val miss: Double, private val labelErr: Double, private val boundary: Double) {
    data class Work(val entities: List<EntitySpan>, val seconds: Double, val typedName: Boolean)

    private fun ownErrors(e: EntitySpan, text: String, r: Random): EntitySpan? {
        var span = e
        if (r.nextDouble() < labelErr) span = span.copy(label = Label.entries[(e.label.ordinal + 1 + r.nextInt(Label.entries.size - 1)) % Label.entries.size])
        if (r.nextDouble() < boundary) {
            val lastSpace = text.lastIndexOf(' ', span.end - 1)
            if (lastSpace > span.start) span = span.copy(end = lastSpace)
        }
        return span
    }

    fun label(item: LabItem, suggestion: List<EntitySpan>?, config: LabConfig, r: Random): Work {
        val tokens = Features.tokens(item.text).size
        val out = mutableListOf<EntitySpan>()
        var seconds: Double
        if (suggestion == null) {
            seconds = 25 + 3.2 * tokens + 6.0 * item.gold.size
            for (g in item.gold) {
                if (r.nextDouble() < miss) continue
                ownErrors(g, item.text, r)?.let { out += it }
            }
        } else {
            seconds = 15 + 1.4 * tokens
            val used = mutableSetOf<EntitySpan>()
            for (g in item.gold) {
                val exact = suggestion.firstOrNull { it == g }
                val overlapping = suggestion.firstOrNull { it.start < g.end && g.start < it.end }
                when {
                    exact != null -> {
                        used += exact
                        seconds += 1.5
                        out += if (r.nextDouble() < 0.005) ownErrors(g, item.text, r)!! else g
                    }
                    overlapping != null -> {
                        used += overlapping
                        if (r.nextDouble() < config.anchoring) {
                            seconds += 1.5
                            out += overlapping
                        } else {
                            seconds += 9.0
                            ownErrors(g, item.text, r)?.let { out += it }
                        }
                    }
                    else -> if (r.nextDouble() >= (miss * 1.6).coerceAtMost(1.0)) {
                        seconds += 9.0
                        ownErrors(g, item.text, r)?.let { out += it }
                    }
                }
            }
            for (s in suggestion) {
                if (s in used) continue
                if (r.nextDouble() < config.anchoring * 0.8) out += s else seconds += 4.0
            }
        }
        val typedName = item.text.contains("[NAME]") && r.nextDouble() < config.phiReentryRate
        val jitter = 0.85 + 0.3 * r.nextDouble()
        val clean = out.sortedBy { it.start }.fold(mutableListOf<EntitySpan>()) { acc, e -> if (acc.isEmpty() || e.start >= acc.last().end) acc += e; acc }
        return Work(clean, seconds * speed * jitter, typedName)
    }

    companion object {
        fun team(n: Int): List<LabAnnotator> = listOf(
            LabAnnotator("anna", 0.95, 0.03, 0.02, 0.03),
            LabAnnotator("ben", 1.00, 0.05, 0.03, 0.04),
            LabAnnotator("chris", 1.10, 0.08, 0.04, 0.06),
            LabAnnotator("dana", 1.05, 0.06, 0.05, 0.05),
            LabAnnotator("emil", 0.90, 0.10, 0.04, 0.07),
        ).take(n)

        /** Names annotators type over a placeholder; each is as long as "[NAME]", so offsets stay valid. */
        val NAMES = listOf("Hansen", "Brandt", "Seidel", "Becker", "Krause", "Winkel")
    }
}
