package workbench

import org.junit.jupiter.api.Test
import workbench.annotation.Label
import workbench.phi.Region
import workbench.phi.ResidencyViolation
import workbench.phi.TenantPolicy
import workbench.training.TrainingResidency
import workbench.triage.Cluster
import workbench.triage.Grounding
import workbench.triage.IssueKind
import workbench.triage.IssueReport
import workbench.triage.IssueTriage
import workbench.triage.RejectedReport
import workbench.triage.TemplateExplainer
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TriageTest {
    private fun report(id: Int, term: String, label: Label = Label.MEDICATION, facility: String = "f1", day: Int = 3) =
        IssueReport("r$id", facility, "m1", IssueKind.MISSED, term, label, null, day)

    @Test
    fun `reports cluster by kind, label and number-normalised term, ranked by severity and spread`() {
        val reports = listOf(
            report(1, "Apixaban"), report(2, "apixaban", facility = "f2"), report(3, "Apixaban"),
            report(4, "RR 140/80", Label.VITAL_SIGN), report(5, "RR 120/70", Label.VITAL_SIGN),
            report(6, "unruhig", Label.MOOD),
        )
        val c = IssueTriage.cluster(reports)
        assertEquals("missed:medication:apixaban", c.first().key)
        assertEquals(3, c.first().reports)
        assertEquals(setOf("f1", "f2"), c.first().facilities)
        assertEquals("rr #", c.first { it.label == Label.VITAL_SIGN }.term)
        assertEquals(2, c.first { it.label == Label.VITAL_SIGN }.reports)
        assertTrue(c.first().priority > c.last().priority)
    }

    @Test
    fun `routing sends matching unlabelled items to the front, capped per cluster`() {
        val c = IssueTriage.cluster(listOf(report(1, "Apixaban"), report(2, "Apixaban"), report(3, "unruhig", Label.MOOD)))
        val pool = (1..40).map { "i$it" to if (it % 2 == 0) "Apixaban 5 mg morgens gegeben." else "Wirkt unruhig." }
        val routed = IssueTriage.route(c, pool, perCluster = 5, minReports = 2)
        assertEquals(5, routed.size, "the single-report cluster is not routed, the other is capped at 5")
        assertTrue(routed.keys.all { it.removePrefix("i").toInt() % 2 == 0 })
    }

    @Test
    fun `a report that carries PHI is refused`() {
        assertFailsWith<RejectedReport> { IssueTriage.accept(report(1, "Frau Gertrud Hansen, geboren am 12.03.1931")) }
        assertFailsWith<RejectedReport> { IssueTriage.accept(IssueReport("r", "f", "m", IssueKind.MISSED, "Apixaban", null, null, 1)) }
        IssueTriage.accept(report(1, "Apixaban"))
    }

    @Test
    fun `the template summary is grounded and an invented number is caught`() {
        val c = Cluster("missed:medication:apixaban", IssueKind.MISSED, Label.MEDICATION, "apixaban", 7, setOf("f1", "f2"), 3, 9, 3)
        val s = TemplateExplainer.explain(c)
        assertEquals(emptyList(), Grounding.problems(s, c))
        assertTrue(Grounding.problems("The tagger missed apixaban in 40 reports.", c).isNotEmpty())
        assertTrue(Grounding.problems("The tagger missed a drug in 7 reports.", c).isNotEmpty())
    }

    @Test
    fun `US training needs a BAA, the US runner and a snapshot without EU tenants`() {
        val policies = mapOf(
            "eu" to TenantPolicy("eu", Region.EU, baaSigned = false),
            "us-baa" to TenantPolicy("us-baa", Region.US, baaSigned = true),
            "us-nobaa" to TenantPolicy("us-nobaa", Region.US, baaSigned = false),
        )
        TrainingResidency.check(setOf("us-baa"), policies, Region.US)
        TrainingResidency.check(setOf("eu"), policies, Region.EU)
        assertFailsWith<ResidencyViolation> { TrainingResidency.check(setOf("us-nobaa"), policies, Region.US) }
        assertFailsWith<ResidencyViolation> { TrainingResidency.check(setOf("us-baa"), policies, Region.EU) }
        assertFailsWith<ResidencyViolation> { TrainingResidency.check(setOf("us-baa", "eu"), policies, Region.US) }
        assertFailsWith<ResidencyViolation> { TrainingResidency.check(setOf("unknown"), policies, Region.US) }
        assertFailsWith<ResidencyViolation> { TrainingResidency.check(emptySet(), policies, Region.US) }
    }
}
