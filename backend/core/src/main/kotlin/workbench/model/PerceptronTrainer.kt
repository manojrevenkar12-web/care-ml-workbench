package workbench.model

import workbench.annotation.EntitySpan
import workbench.annotation.Label
import kotlin.random.Random

/**
 * Trains the served [EntityTagger] in-process: an averaged perceptron (per token, no transition model) over the
 * same hashed features and BIO tags. The weight layout (labels × buckets plus an intercept) is
 * exactly the tagger's, so a model trained here is served without conversion.
 *
 * Production training runs as a Kubernetes Job (`trainer/train.py`, logistic regression). This
 * trainer exists for the annotation lab, which retrains many times per simulated week and must
 * stay deterministic and dependency-free.
 */
class PerceptronTrainer(private val buckets: Int = 1 shl 16, private val epochs: Int = 4, private val seed: Int = 7) {
    data class Example(val text: String, val entities: List<EntitySpan>)

    val tags: List<String> = listOf("O") + Label.entries.flatMap { listOf("B-${it.name}", "I-${it.name}") }
    private val tagIndex = tags.withIndex().associate { it.value to it.index }

    fun bio(text: String, entities: List<EntitySpan>): Pair<List<Features.Token>, IntArray> {
        val toks = Features.tokens(text)
        val y = IntArray(toks.size) { 0 }
        for (e in entities) {
            var first = true
            for ((i, t) in toks.withIndex()) {
                if (t.start >= e.start && t.end <= e.end) {
                    y[i] = tagIndex.getValue((if (first) "B-" else "I-") + e.label.name)
                    first = false
                }
            }
        }
        return toks to y
    }

    fun train(name: String, examples: List<Example>): EntityTagger {
        val n = tags.size
        val w = FloatArray(n * buckets)
        val b = FloatArray(n)
        // averaging by the "lazy update" trick: u accumulates c * update, average = w - u / c
        val u = FloatArray(n * buckets)
        val ub = FloatArray(n)
        var c = 1f
        val data = examples.map { ex ->
            val (toks, y) = bio(ex.text, ex.entities)
            Triple(toks.indices.map { i -> Features.of(toks, i).map { Features.hash(it, buckets) }.toIntArray() }, y, toks.size)
        }
        val order = data.indices.toMutableList()
        val r = Random(seed)
        repeat(epochs) {
            order.shuffle(r)
            for (k in order) {
                val (feats, y, len) = data[k]
                for (i in 0 until len) {
                    val f = feats[i]
                    var best = 0
                    var bestScore = Float.NEGATIVE_INFINITY
                    for (l in 0 until n) {
                        var s = b[l]
                        val base = l * buckets
                        for (x in f) s += w[base + x]
                        if (s > bestScore) { bestScore = s; best = l }
                    }
                    val gold = y[i]
                    if (best != gold) {
                        val gb = gold * buckets
                        val pb = best * buckets
                        for (x in f) {
                            w[gb + x] += 1f; u[gb + x] += c
                            w[pb + x] -= 1f; u[pb + x] -= c
                        }
                        b[gold] += 1f; ub[gold] += c
                        b[best] -= 1f; ub[best] -= c
                    }
                    c += 1f
                }
            }
        }
        val avgW = FloatArray(w.size) { w[it] - u[it] / c }
        val avgB = FloatArray(n) { b[it] - ub[it] / c }
        return EntityTagger(name, tags, buckets, avgW, avgB)
    }
}
