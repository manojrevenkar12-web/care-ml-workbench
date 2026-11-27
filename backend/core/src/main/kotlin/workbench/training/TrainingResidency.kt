package workbench.training

import workbench.phi.Region
import workbench.phi.Residency
import workbench.phi.ResidencyViolation
import workbench.phi.TenantPolicy

/**
 * Where a dataset may be trained. Training on US customer data is training on PHI-derived data:
 * every tenant in the snapshot must be processable in the runner's region (US tenants need a
 * signed BAA), and a snapshot never mixes EU and US tenants, so a US job never reads EU data and
 * the other way round. Checked when a job is created and again by the runner before it submits.
 */
object TrainingResidency {
    fun check(snapshotTenants: Set<String>, policies: Map<String, TenantPolicy>, runnerRegion: Region) {
        if (snapshotTenants.isEmpty()) throw ResidencyViolation("the snapshot has no tenants")
        val ps = snapshotTenants.map { policies[it] ?: throw ResidencyViolation("tenant $it has no residency policy") }
        if (ps.map { it.region }.toSet().size > 1) throw ResidencyViolation("the snapshot mixes EU and US tenants; split it by region")
        ps.forEach { Residency.check(it, runnerRegion) }
    }
}
