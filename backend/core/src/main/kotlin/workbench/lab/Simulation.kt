package workbench.lab

import workbench.annotation.AnnotationRules
import workbench.annotation.Assignment
import workbench.annotation.EntitySpan
import workbench.annotation.InvalidAnnotation
import workbench.annotation.Item
import workbench.model.EntityTagger
import workbench.model.PerceptronTrainer
import workbench.triage.IssueKind
import workbench.triage.IssueReport
import workbench.triage.IssueTriage
import java.time.Instant
import kotlin.random.Random

/** What one design did with one seed. Every number is measured against the world's gold. */
data class RunResult(
    val design: String,
    val seed: Int,
    val daily: List<Day>,
    val finalF1: Double,
    val finalDriftRecall: Double,
    val daysToDriftRecovery: Int?, // working days after the drift until drift recall reached the target
    val hoursToTargetF1: Double?, // annotator hours until held-out F1 first reached the target
    val annotatorHours: Double,
    val itemsByPeople: Int,
    val itemsAutoAccepted: Int,
    val itemsPerHour: Double,
    val trainingLabelF1: Double, // training labels vs gold, items labelled during the run
    val trainingErrorsPer100: Double, // missed + wrong + spurious entities per 100 gold entities
    val phiLeaksInTraining: Int,
    val phiSubmissionsRefused: Int,
    val issueReports: Int,
    val itemsRoutedByTriage: Int,
    val costEur: Double,
    val costPerTrainingItemEur: Double,
) {
    data class Day(val day: Int, val f1: Double, val driftRecall: Double, val hours: Double, val trainingItems: Int)
}

class Simulation(private val config: LabConfig, private val design: Design, private val seed: Int) {
    private data class Labelled(val item: LabItem, val entities: List<EntitySpan>, val day: Int, val leak: Boolean, val byPeople: Boolean)

    private data class Pending(val item: LabItem, val first: LabAnnotator, val firstWork: LabAnnotator.Work)

    fun run(): RunResult {
        val world = World(config, seed)
        // one stream per purpose, so a design that labels more does not shift anyone else's luck
        val rWork = Random(seed * 31 + 1)
        val rProd = Random(seed * 31 + 2)
        val rReview = Random(seed * 31 + 3)
        val team = LabAnnotator.team(config.annotators)
        val trainer = PerceptronTrainer()

        val pool = LinkedHashMap<String, LabItem>()
        val training = mutableListOf<Labelled>()
        val pendingReview = ArrayDeque<Pending>()
        val issues = mutableListOf<IssueReport>()
        var routed = LinkedHashMap<String, String>()
        var itemsRouted = 0
        var model: EntityTagger = trainer.train("seed", world.seedSet.map { PerceptronTrainer.Example(it.text, it.gold) })
        var marginCache = HashMap<String, Double>()
        var hours = 0.0
        var leaks = 0
        var refused = 0
        var byPeople = 0
        var auto = 0
        var reports = 0
        val daily = mutableListOf<RunResult.Day>()
        var score = evaluate(model, world.test)

        for (day in 0 until config.days) {
            world.arrivals[day].forEach { pool[it.id] = it }
            // keep a ten-day window of fresh dictations; older unlabelled ones are no longer worth labelling
            pool.values.removeIf { it.day < day - 10 }

            // production: the deployed model runs, nurses correct it, some corrections are reported
            for (p in world.production(day, rProd)) {
                val pred = model.predict(p.text)
                for (g in p.gold) if (g !in pred && rProd.nextDouble() < config.nurseReportRate) {
                    val wrong = pred.firstOrNull { it.start == g.start && it.end == g.end }
                    val kind = if (wrong != null) IssueKind.WRONG_LABEL else IssueKind.MISSED
                    issues += IssueTriage.accept(IssueReport("r${issues.size}", p.facility, "m$day", kind, p.text.substring(g.start, g.end), g.label, wrong?.label, day))
                    reports++
                }
            }
            if (design.triage) {
                val recent = issues.filter { it.day >= day - 10 }
                val clusters = IssueTriage.cluster(recent)
                routed = IssueTriage.route(clusters, pool.values.map { it.id to it.text })
            }

            // model alone: confident predictions go to training without a person
            if (design.autoAccept) {
                val confident = pool.values.asSequence()
                    .map { it to marginCache.getOrPut(it.id) { model.itemMargin(it.text) } }
                    .filter { it.second >= config.autoAcceptMargin }
                    .take(config.autoAcceptPerDay).map { it.first }.toList()
                for (it in confident) {
                    training += Labelled(it, model.predict(it.text), day, leak = false, byPeople = false)
                    pool.remove(it.id)
                    auto++
                }
            }

            // routed items (triage) first, then the design's queue order
            val first = if (design.triage) routed.keys.mapNotNull { pool[it] } else emptyList()
            val rest = pool.values.filter { it.id !in routed || !design.triage }
            val order: List<LabItem> = first + when (design.queue) {
                Queue.FIFO -> rest.sortedWith(compareBy<LabItem> { it.day }.thenBy { it.id })
                Queue.UNCERTAINTY -> rest.sortedWith(compareBy<LabItem> { marginCache.getOrPut(it.id) { model.itemMargin(it.text) } }.thenBy { it.id })
            }
            val queue = ArrayDeque(order)
            val reviewedToday = mutableListOf<String>()
            var labelledToday = 0

            for (a in team) {
                var budget = config.hoursPerAnnotatorPerDay * 3600.0
                while (budget > 0) {
                    // second annotations first, never by the first annotator
                    val pi = pendingReview.indexOfFirst { it.first.id != a.id }
                    if (pi >= 0) {
                        val p = pendingReview.removeAt(pi)
                        val w = a.label(p.item, if (design.suggestions) model.predict(p.item.text) else null, config, rWork)
                        val secs = w.seconds + 60.0 // second pass plus adjudication
                        budget -= secs
                        hours += secs / 3600.0
                        val leak = handlePhi(p.item, p.firstWork) || handlePhi(p.item, w)
                        if (p.firstWork.typedName && design.phiRules) refused++
                        if (w.typedName && design.phiRules) refused++
                        training += Labelled(p.item, adjudicate(p.item, p.firstWork.entities, w.entities, rReview), day, leak, byPeople = true)
                        continue
                    }
                    val item = queue.removeFirstOrNull() ?: break
                    if (item.id !in pool) continue
                    val suggestion = if (design.suggestions) model.predict(item.text) else null
                    val w = a.label(item, suggestion, config, rWork)
                    var secs = w.seconds
                    if (w.typedName && design.phiRules) {
                        // the workbench refuses the submission (real validation); the annotator puts the placeholder back
                        secs += 40.0
                        refused++
                    }
                    if (secs > budget) {
                        // out of time today: the item stays in the pool
                        break
                    }
                    budget -= secs
                    hours += secs / 3600.0
                    pool.remove(item.id)
                    if (design.triage && item.id in routed) itemsRouted++
                    byPeople++
                    labelledToday++
                    val needsReview = when (design.review) {
                        Review.RANDOM -> Assignment.stableUnit(item.id) < config.doubleAnnotationRate
                        Review.TARGETED -> reviewedToday.size < (config.doubleAnnotationRate * labelledToday + 1) &&
                            suggestion != null && w.entities.toSet() != suggestion.toSet() && marginCache.getOrPut(item.id) { model.itemMargin(item.text) } >= 1.0
                    }
                    if (needsReview) {
                        pendingReview += Pending(item, a, w)
                        reviewedToday += item.id
                    } else {
                        training += Labelled(item, w.entities, day, handlePhi(item, w), byPeople = true)
                    }
                }
            }

            // retrain on what has reached the training store
            if (day % design.retrainEveryDays == design.retrainEveryDays - 1) {
                val visible = training.filter { it.day <= day - design.exportLagDays }
                val examples = world.seedSet.map { PerceptronTrainer.Example(it.text, it.gold) } +
                    visible.map { PerceptronTrainer.Example(if (it.leak) it.item.text.replaceFirst("[NAME]", "Hansen") else it.item.text, it.entities) }
                model = trainer.train("d$day", examples)
                marginCache = HashMap()
                score = evaluate(model, world.test)
            }
            leaks = training.count { it.leak }
            daily += RunResult.Day(day, score.first, score.second, hours, training.size)
        }

        val driftStart = config.driftWeek * config.daysPerWeek
        val recovery = daily.firstOrNull { it.day >= driftStart && it.driftRecall >= config.driftRecallTarget }?.let { it.day - driftStart }
        val reach = daily.firstOrNull { it.f1 >= config.targetF1 }?.hours
        val q = trainingQuality(training)
        val cost = hours * config.hourlyCostEur
        return RunResult(
            design = design.name, seed = seed, daily = daily,
            finalF1 = daily.last().f1, finalDriftRecall = daily.last().driftRecall,
            daysToDriftRecovery = recovery, hoursToTargetF1 = reach,
            annotatorHours = hours, itemsByPeople = byPeople, itemsAutoAccepted = auto,
            itemsPerHour = if (hours == 0.0) 0.0 else byPeople / hours,
            trainingLabelF1 = q.first, trainingErrorsPer100 = q.second,
            phiLeaksInTraining = leaks, phiSubmissionsRefused = refused,
            issueReports = reports, itemsRoutedByTriage = itemsRouted,
            costEur = cost, costPerTrainingItemEur = if (training.isEmpty()) 0.0 else cost / training.size,
        )
    }

    /**
     * An annotator typed a name over a placeholder. With the workbench's rules the submission is
     * checked by the real [AnnotationRules] and refused, so nothing leaks; a generic tool stores it.
     */
    private fun handlePhi(item: LabItem, w: LabAnnotator.Work): Boolean {
        if (!w.typedName) return false
        if (!design.phiRules) return true
        val edited = item.text.replaceFirst("[NAME]", LabAnnotator.NAMES[(item.id.hashCode() and 0x7fffffff) % LabAnnotator.NAMES.size])
        val asItem = Item(item.id, "lab", "lab", item.facility, "r", Instant.EPOCH, "lab", item.text, emptyList())
        return try {
            AnnotationRules.validate(asItem, edited, w.entities.filter { it.end <= edited.length })
            true // the rules let it through: that would be a leak, and the lab counts it
        } catch (e: InvalidAnnotation) {
            false
        }
    }

    /** A reviewer sees both versions; where they differ, the reviewer usually picks the right one. */
    private fun adjudicate(item: LabItem, a: List<EntitySpan>, b: List<EntitySpan>, r: Random): List<EntitySpan> {
        val out = mutableListOf<EntitySpan>()
        for (g in item.gold) {
            val inA = g in a
            val inB = g in b
            when {
                inA && inB -> out += g
                inA || inB -> if (r.nextDouble() < 0.92) out += g else (a + b).firstOrNull { it != g && it.start < g.end && g.start < it.end }?.let { out += it }
                else -> (a.firstOrNull { it.start < g.end && g.start < it.end })?.let { out += it }
            }
        }
        for (s in (a + b).distinct()) {
            if (item.gold.any { it.start < s.end && s.start < it.end }) continue
            if (r.nextDouble() >= 0.9) out += s
        }
        return out.sortedBy { it.start }.fold(mutableListOf()) { acc, e -> if (acc.isEmpty() || e.start >= acc.last().end) acc += e; acc }
    }

    private fun trainingQuality(training: List<Labelled>): Pair<Double, Double> {
        var tp = 0
        var fp = 0
        var fn = 0
        for (t in training) {
            tp += t.entities.count { it in t.item.gold }
            fp += t.entities.count { it !in t.item.gold }
            fn += t.item.gold.count { it !in t.entities }
        }
        val gold = tp + fn
        val f1 = if (tp == 0) 0.0 else 2.0 * tp / (2 * tp + fp + fn)
        return f1 to if (gold == 0) 0.0 else 100.0 * (fp + fn) / gold
    }

    companion object {
        /** Exact-span F1 on the held-out gold, and recall on the entities that use post-drift vocabulary. */
        fun evaluate(model: EntityTagger, test: List<LabItem>): Pair<Double, Double> {
            var tp = 0
            var fp = 0
            var fn = 0
            var dHit = 0
            var dAll = 0
            for (t in test) {
                val pred = model.predict(t.text)
                tp += pred.count { it in t.gold }
                fp += pred.count { it !in t.gold }
                fn += t.gold.count { it !in pred }
                for (i in t.driftEntities) {
                    dAll++
                    if (t.gold[i] in pred) dHit++
                }
            }
            val f1 = if (tp == 0) 0.0 else 2.0 * tp / (2 * tp + fp + fn)
            return f1 to if (dAll == 0) 1.0 else dHit.toDouble() / dAll
        }
    }
}
