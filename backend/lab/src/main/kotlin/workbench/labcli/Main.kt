package workbench.labcli

import workbench.lab.Design
import workbench.lab.Designs
import workbench.lab.LabConfig
import workbench.lab.RunResult
import workbench.lab.Simulation
import workbench.tasks.TaskTypeRegistry
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import java.util.Properties
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.math.sqrt
import kotlin.system.exitProcess

/**
 * lab dev                      run every design on the dev seeds (tune here)
 * lab heldout                  run the held-out seeds once; refuses a second run
 * lab heldout --force --reason=<ADR>   re-run, recorded in the lock
 * lab check                    verify the lock, the README block and the dashboard data
 */
fun main(args: Array<String>) {
    val root = findRoot()
    val props = Properties().apply { Files.newBufferedReader(root.resolve("backend/lab/lab.properties")).use { load(it) } }
        .entries.associate { it.key.toString() to it.value.toString() }
    val config = LabConfig.from(props)
    val threads = props["threads"]?.toInt() ?: 2
    val seeds = { k: String -> props.getValue(k).split(",").map { it.trim().toInt() } }
    val cmd = args.firstOrNull() ?: "dev"
    when (cmd) {
        "dev" -> {
            val results = runAll(config, Designs.ALL, seeds("seeds.dev"), threads)
            write(root, "dev", config, results)
        }
        "heldout" -> {
            val lock = root.resolve("backend/lab/heldout.lock")
            val reason = args.firstOrNull { it.startsWith("--reason=") }?.removePrefix("--reason=")
            if (lock.exists() && !("--force" in args && reason != null)) {
                System.err.println("held-out seeds already ran (${lock.readText().lines().first()}). Tune on dev seeds; a re-run needs --force --reason=<ADR>.")
                exitProcess(2)
            }
            val previous = if (lock.exists()) lock.readText().lines().filter { it.isNotBlank() }.map { "previous: $it" } else emptyList()
            val results = runAll(config, Designs.ALL, seeds("seeds.heldout"), threads)
            val json = write(root, "heldout", config, results)
            lock.writeText((listOf("run ${Instant.now()}", "sha256 ${sha256(json)}", "seeds ${seeds("seeds.heldout").joinToString(",")}") + listOfNotNull(reason?.let { "rerun because $it" }) + previous).joinToString("\n") + "\n")
            updateReadme(root, markdown("Held-out", config, results))
            Files.createDirectories(root.resolve("frontend/public/lab"))
            root.resolve("frontend/public/lab/results.json").writeText(json)
        }
        "check" -> {
            check(root)
            return
        }
        else -> {
            System.err.println("usage: lab dev | heldout [--force --reason=<ADR>] | check")
            exitProcess(64)
        }
    }
    // the task-type registry is part of the dashboard's data, generated so it can never drift from the code
    Files.createDirectories(root.resolve("frontend/public/lab"))
    root.resolve("frontend/public/lab/task-types.json").writeText(taskTypesJson())
}

private fun findRoot(): Path {
    var p: Path? = Path.of("").toAbsolutePath()
    while (p != null) {
        if (p.resolve("backend/lab/lab.properties").exists()) return p
        p = p.parent
    }
    error("run from inside the repository")
}

fun runAll(config: LabConfig, designs: List<Design>, seeds: List<Int>, threads: Int): List<RunResult> {
    val pool = Executors.newFixedThreadPool(threads)
    try {
        val jobs: List<Future<RunResult>> = seeds.flatMap { s -> designs.map { d -> pool.submit<RunResult> { Simulation(config, d, s).run() } } }
        return jobs.map { it.get() }.also { rs ->
            rs.forEach { r -> println("${r.design} seed ${r.seed}: F1 %.3f, drift recall %.2f, %d by people, %.0f h, %d PHI leaks".format(r.finalF1, r.finalDriftRecall, r.itemsByPeople, r.annotatorHours, r.phiLeaksInTraining)) }
        }
    } finally {
        pool.shutdown()
    }
}

/** A metric in the report: how to read it from a run, how to print it, and whether lower is better. */
private data class Metric(val key: String, val title: String, val digits: Int, val lowerIsBetter: Boolean, val of: (RunResult) -> Double?)

private fun metrics(c: LabConfig) = listOf(
    Metric("finalF1", "Tagger F1 on held-out gold, end of period", 3, false) { it.finalF1 },
    Metric("finalDriftRecall", "Recall on the new vocabulary, end of period", 2, false) { it.finalDriftRecall },
    Metric("daysToDriftRecovery", "Working days until new-vocabulary recall ≥ ${c.driftRecallTarget}", 1, true) { it.daysToDriftRecovery?.toDouble() },
    Metric("hoursToTargetF1", "Annotator hours until F1 ≥ ${c.targetF1}", 0, true) { it.hoursToTargetF1 },
    Metric("trainingErrorsPer100", "Label errors in training data per 100 entities", 1, true) { it.trainingErrorsPer100 },
    Metric("phiLeaksInTraining", "Names typed over placeholders that reached training", 1, true) { it.phiLeaksInTraining.toDouble() },
    Metric("phiSubmissionsRefused", "Submissions refused by the PHI rules", 1, false) { it.phiSubmissionsRefused.toDouble() },
    Metric("itemsRoutedByTriage", "Items labelled because nurses reported an error", 0, false) { it.itemsRoutedByTriage.toDouble() },
    Metric("itemsPerHour", "Items labelled per annotator hour", 1, false) { it.itemsPerHour },
    Metric("itemsByPeople", "Items labelled by people", 0, false) { it.itemsByPeople.toDouble() },
    Metric("itemsAutoAccepted", "Items accepted without a person", 0, false) { it.itemsAutoAccepted.toDouble() },
    Metric("costPerTrainingItemEur", "Annotation cost per training item (€)", 2, true) { it.costPerTrainingItemEur },
)

private data class Stat(val mean: Double?, val sd: Double?, val n: Int, val of: Int)

private fun stat(xs: List<Double?>): Stat {
    val v = xs.filterNotNull()
    if (v.isEmpty()) return Stat(null, null, 0, xs.size)
    val m = v.average()
    val sd = if (v.size < 2) 0.0 else sqrt(v.sumOf { (it - m) * (it - m) } / (v.size - 1))
    return Stat(m, sd, v.size, xs.size)
}

private fun write(root: Path, name: String, config: LabConfig, results: List<RunResult>): String {
    val json = resultsJson(name, config, results)
    Files.createDirectories(root.resolve("reports"))
    root.resolve("reports/lab-$name.json").writeText(json)
    root.resolve("reports/lab-$name.md").writeText(markdown(if (name == "dev") "Dev" else "Held-out", config, results) + "\n")
    return json
}

private fun fmt(x: Double?, digits: Int) = if (x == null) "–" else "%,.${digits}f".format(x)

fun markdown(title: String, config: LabConfig, results: List<RunResult>): String {
    val designs = Designs.ALL.filter { d -> results.any { it.design == d.name } }
    val seeds = results.map { it.seed }.distinct()
    val sb = StringBuilder()
    sb.append("$title run: ${seeds.size} seeds × ${config.weeks} weeks, ${config.annotators} annotators × ${config.hoursPerAnnotatorPerDay.toInt()} h a day, ${config.itemsPerDay} new dictations a day, new vocabulary from week ${config.driftWeek + 1}. Mean ± sd across seeds.\n\n")
    sb.append("| Metric | " + designs.joinToString(" | ") { it.label } + " |\n")
    sb.append("|---|" + designs.joinToString("|") { "---:" } + "|\n")
    for (m in metrics(config)) {
        sb.append("| ${m.title} | ")
        sb.append(designs.joinToString(" | ") { d ->
            val s = stat(results.filter { it.design == d.name }.map(m.of))
            when {
                s.mean == null -> "never"
                s.n < s.of -> "${fmt(s.mean, m.digits)} (${s.n} of ${s.of})"
                else -> "${fmt(s.mean, m.digits)} ± ${fmt(s.sd, m.digits)}"
            }
        })
        sb.append(" |\n")
    }
    val wb = results.filter { it.design == Designs.WORKBENCH.name }
    val gen = results.filter { it.design == Designs.GENERIC.name }
    if (wb.isNotEmpty() && gen.isNotEmpty()) {
        val f = { rs: List<RunResult>, g: (RunResult) -> Double -> rs.map(g).average() }
        val rec = { rs: List<RunResult> -> rs.mapNotNull { it.daysToDriftRecovery }.let { if (it.size < rs.size) "not in every seed" else "%.1f days".format(it.average()) } }
        sb.append("\nWorkbench vs generic tool, per seed on average: new vocabulary learned in %s vs %s, %.1f vs %.1f label errors per 100 entities, %.0f vs %.0f names in training data, F1 %.3f vs %.3f.".format(
            rec(wb), rec(gen), f(wb) { it.trainingErrorsPer100 }, f(gen) { it.trainingErrorsPer100 },
            f(wb) { it.phiLeaksInTraining.toDouble() }, f(gen) { it.phiLeaksInTraining.toDouble() }, f(wb) { it.finalF1 }, f(gen) { it.finalF1 },
        ))
    }
    return sb.toString()
}

private fun esc(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
private fun num(x: Double?) = if (x == null || x.isNaN()) "null" else "%.4f".format(java.util.Locale.ROOT, x).trimEnd('0').trimEnd('.')

fun resultsJson(name: String, config: LabConfig, results: List<RunResult>): String {
    val designs = Designs.ALL.filter { d -> results.any { it.design == d.name } }
    val sb = StringBuilder("{\n")
    sb.append("  \"run\": ${esc(name)},\n  \"seeds\": [${results.map { it.seed }.distinct().joinToString(",")}],\n")
    sb.append("  \"config\": {\"weeks\": ${config.weeks}, \"daysPerWeek\": ${config.daysPerWeek}, \"driftWeek\": ${config.driftWeek}, \"itemsPerDay\": ${config.itemsPerDay}, \"annotators\": ${config.annotators}, \"hoursPerAnnotatorPerDay\": ${num(config.hoursPerAnnotatorPerDay)}, \"hourlyCostEur\": ${num(config.hourlyCostEur)}, \"targetF1\": ${num(config.targetF1)}, \"driftRecallTarget\": ${num(config.driftRecallTarget)}},\n")
    sb.append("  \"designs\": [\n")
    sb.append(designs.joinToString(",\n") { d ->
        val rs = results.filter { it.design == d.name }
        val metrics = metrics(config).joinToString(", ") { m -> val s = stat(rs.map(m.of)); "${esc(m.key)}: {\"mean\": ${num(s.mean)}, \"sd\": ${num(s.sd)}, \"n\": ${s.n}, \"of\": ${s.of}}" }
        // daily curves averaged across seeds
        val days = rs.first().daily.indices
        val curve = days.joinToString(",") { i -> "[${i},${num(rs.map { it.daily[i].f1 }.average())},${num(rs.map { it.daily[i].driftRecall }.average())},${num(rs.map { it.daily[i].hours }.average())}]" }
        "    {\"name\": ${esc(d.name)}, \"label\": ${esc(d.label)}, \"metrics\": {$metrics}, \"daily\": [$curve]}"
    })
    sb.append("\n  ],\n  \"metrics\": [")
    sb.append(metrics(config).joinToString(", ") { "{\"key\": ${esc(it.key)}, \"title\": ${esc(it.title)}, \"digits\": ${it.digits}, \"lowerIsBetter\": ${it.lowerIsBetter}}" })
    sb.append("]\n}\n")
    return sb.toString()
}

fun taskTypesJson(): String = TaskTypeRegistry().specs().joinToString(",\n", "[\n", "\n]\n") { s ->
    val choices = s.choices.joinToString(", ") { "{\"key\": ${esc(it.key)}, \"title\": ${esc(it.title)}, \"hotkey\": ${esc(it.hotkey.toString())}}" }
    "  {\"key\": ${esc(s.key)}, \"id\": ${esc(s.id)}, \"version\": ${s.version}, \"title\": ${esc(s.title)}, \"instructions\": ${esc(s.instructions)}, \"answer\": ${esc(s.answer.name)}, " +
        "\"agreement\": ${esc(s.agreement.name)}, \"doubleAnnotationRate\": ${num(s.doubleAnnotationRate)}, \"allowsNote\": ${s.allowsNote}, \"choices\": [$choices]}"
}

private const val BEGIN = "<!-- lab:begin (generated by the lab's heldout command; do not edit) -->"
private const val END = "<!-- lab:end -->"

private fun updateReadme(root: Path, block: String) {
    val p = root.resolve("README.md")
    val s = p.readText()
    val a = s.indexOf(BEGIN)
    val b = s.indexOf(END)
    require(a >= 0 && b > a) { "README.md has no lab markers" }
    p.writeText(s.substring(0, a + BEGIN.length) + "\n" + block + "\n" + s.substring(b))
}

fun sha256(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

private fun check(root: Path) {
    val lock = root.resolve("backend/lab/heldout.lock")
    val json = root.resolve("reports/lab-heldout.json")
    val problems = mutableListOf<String>()
    if (!lock.exists() || !json.exists()) problems += "held-out results are missing; run the lab's heldout command once"
    else {
        val want = lock.readText().lines().first { it.startsWith("sha256 ") }.removePrefix("sha256 ")
        val text = json.readText()
        if (sha256(text) != want) problems += "reports/lab-heldout.json does not match the lock (edited by hand?)"
        val dash = root.resolve("frontend/public/lab/results.json")
        if (!dash.exists() || dash.readText() != text) problems += "frontend/public/lab/results.json differs from the held-out report"
        val readme = root.resolve("README.md").readText()
        val md = root.resolve("reports/lab-heldout.md").readText().trim()
        if (!readme.contains(md)) problems += "the README block differs from reports/lab-heldout.md"
    }
    val tt = root.resolve("frontend/public/lab/task-types.json")
    if (!tt.exists() || tt.readText() != taskTypesJson()) problems += "frontend/public/lab/task-types.json is out of date with the registry"
    if (problems.isNotEmpty()) {
        problems.forEach { System.err.println("lab check: $it") }
        exitProcess(1)
    }
    println("lab check ok")
}
