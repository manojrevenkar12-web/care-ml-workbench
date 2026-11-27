package workbench.triage

import workbench.annotation.Label
import workbench.phi.KnownIdentifiers
import workbench.phi.PhiDetector
import workbench.phi.PhiKind
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * ML-issue triage: nurses correct the app's output; each correction becomes a de-identified
 * issue report. Triage groups reports into clusters (same kind of error on the same term),
 * ranks them, and routes matching unlabelled items to the front of the annotation queue, so the
 * next model sees the failing cases. An optional language model writes the cluster summary for
 * the ML team; it never decides anything, and a summary that states facts the cluster does not
 * hold is replaced by the template.
 */
enum class IssueKind { MISSED, WRONG_LABEL, SPURIOUS }

data class IssueReport(
    val id: String,
    val facilityId: String,
    val modelVersion: String,
    val kind: IssueKind,
    val term: String, // the words the nurse marked, de-identified
    val label: Label?, // what the nurse says it is (null for SPURIOUS)
    val predicted: Label?, // what the model said (null for MISSED)
    val day: Int,
)

class RejectedReport(message: String) : RuntimeException(message)

data class Cluster(
    val key: String,
    val kind: IssueKind,
    val label: Label?,
    val term: String,
    val reports: Int,
    val facilities: Set<String>,
    val firstDay: Int,
    val lastDay: Int,
    val severity: Int,
) {
    /** Frequency × clinical severity, with a bonus when the error shows up in several facilities. */
    val priority: Double get() = reports * severity * (1.0 + 0.25 * (facilities.size - 1))
}

object IssueTriage {
    private val detector = PhiDetector()
    private val blocking = setOf(PhiKind.PERSON_NAME, PhiKind.INSURANCE_NUMBER, PhiKind.PHONE, PhiKind.EMAIL, PhiKind.ADDRESS, PhiKind.DATE_OF_BIRTH)

    /** Reports are stored and shown to the ML team, so a report that carries PHI is refused. */
    fun accept(report: IssueReport): IssueReport {
        if (report.term.isBlank() || report.term.length > 120) throw RejectedReport("report ${report.id}: term must be 1–120 characters")
        val hits = detector.detect(report.term, KnownIdentifiers()).filter { it.kind in blocking }
        if (hits.isNotEmpty()) throw RejectedReport("report ${report.id}: the marked words look like PHI (${hits.joinToString { it.kind.name.lowercase() }})")
        if (report.kind != IssueKind.SPURIOUS && report.label == null) throw RejectedReport("report ${report.id}: ${report.kind} needs the correct label")
        return report
    }

    /** Numbers vary between dictations ("RR 140/80", "RR 120/70"); the error is about the words. */
    fun normalise(term: String): String = term.lowercase().replace(Regex("\\d+([.,/]\\d+)*"), "#").replace(Regex("\\s+"), " ").trim()

    fun severity(label: Label?): Int = when (label) {
        Label.MEDICATION, Label.DOSAGE -> 3
        Label.VITAL_SIGN, Label.WOUND, Label.PAIN -> 2
        null -> 1
        else -> 1
    }

    fun cluster(reports: List<IssueReport>): List<Cluster> = reports
        .groupBy { Triple(it.kind, it.label ?: it.predicted, normalise(it.term)) }
        .map { (k, rs) ->
            val (kind, label, term) = k
            Cluster(
                key = "${kind.name.lowercase()}:${label?.name?.lowercase() ?: "none"}:$term",
                kind = kind, label = label, term = term, reports = rs.size,
                facilities = rs.map { it.facilityId }.toSortedSet(),
                firstDay = rs.minOf { it.day }, lastDay = rs.maxOf { it.day },
                severity = severity(label),
            )
        }
        .sortedWith(compareByDescending<Cluster> { it.priority }.thenBy { it.key })

    /**
     * Which unlabelled items to annotate next because of open clusters: items that contain a
     * cluster's term (number-normalised), at most [perCluster] each, highest priority first.
     */
    fun route(clusters: List<Cluster>, pool: List<Pair<String, String>>, perCluster: Int = 25, minReports: Int = 2): LinkedHashMap<String, String> {
        val out = linkedMapOf<String, String>()
        val normalisedPool = pool.map { (id, text) -> id to normalise(text) }
        for (c in clusters.filter { it.reports >= minReports }) {
            var n = 0
            for ((id, text) in normalisedPool) {
                if (n >= perCluster) break
                if (id in out) continue
                if (text.contains(c.term)) {
                    out[id] = c.key
                    n++
                }
            }
        }
        return out
    }
}

/** Writes the summary an ML engineer reads first. Implementations never decide anything. */
fun interface TriageExplainer {
    fun explain(c: Cluster): String
}

object TemplateExplainer : TriageExplainer {
    override fun explain(c: Cluster): String {
        val what = when (c.kind) {
            IssueKind.MISSED -> "The tagger missed \"${c.term}\" as ${c.label?.name?.lowercase()}"
            IssueKind.WRONG_LABEL -> "The tagger gave \"${c.term}\" the wrong label; nurses say ${c.label?.name?.lowercase()}"
            IssueKind.SPURIOUS -> "The tagger marked \"${c.term}\" although it is not care information"
        }
        return "$what in ${c.reports} reports from ${c.facilities.size} facilities, days ${c.firstDay}–${c.lastDay}."
    }
}

object Grounding {
    /**
     * A summary passes if every number in it is one of the cluster's numbers and it names the
     * cluster's term. Anything else (an invented count, another drug) fails.
     */
    fun problems(summary: String, c: Cluster): List<String> {
        val allowed = setOf(c.reports, c.facilities.size, c.firstDay, c.lastDay, c.severity).map { it.toString() }.toSet() + Regex("\\d+").findAll(c.term).map { it.value }
        val out = mutableListOf<String>()
        Regex("\\d+").findAll(summary).map { it.value }.filter { it !in allowed }.distinct().forEach { out += "number $it is not in the cluster" }
        if (!summary.lowercase().contains(c.term.replace("#", "").trim().split(" ").first())) out += "the summary does not name the term"
        return out
    }
}

/**
 * Optional: Claude writes the summary from the cluster's facts only. Used when ANTHROPIC_API_KEY
 * is set; any failure, or a summary that fails [Grounding], falls back to the template.
 */
class ClaudeExplainer(private val apiKey: String, private val model: String = "claude-sonnet-4-5", private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) : TriageExplainer {
    override fun explain(c: Cluster): String {
        val facts = TemplateExplainer.explain(c)
        val prompt = "You help an ML team triage errors of a care-documentation tagger. Rewrite these facts as two short sentences for an engineer, " +
            "then suggest what training data would fix it. Use only these facts; do not add numbers or terms.\nFacts: $facts"
        val body = """{"model":"${esc(model)}","max_tokens":200,"messages":[{"role":"user","content":"${esc(prompt)}"}]}"""
        return try {
            val req = HttpRequest.newBuilder(URI.create("https://api.anthropic.com/v1/messages"))
                .timeout(Duration.ofSeconds(20))
                .header("x-api-key", apiKey).header("anthropic-version", "2023-06-01").header("content-type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build()
            val res = http.send(req, HttpResponse.BodyHandlers.ofString())
            val text = Regex("\"text\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").find(res.body())?.groupValues?.get(1)?.let(::unesc)
            if (res.statusCode() != 200 || text == null || Grounding.problems(text, c).isNotEmpty()) facts else text
        } catch (e: Exception) {
            facts
        }
    }

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
    private fun unesc(s: String) = s.replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\")
}
