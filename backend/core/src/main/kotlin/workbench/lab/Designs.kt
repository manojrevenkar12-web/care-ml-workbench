package workbench.lab

/**
 * The ways of running annotation the lab compares, all on the same world, the same annotators
 * and the same luck. Only the workflow differs.
 */
enum class Queue { FIFO, UNCERTAINTY }

enum class Review { RANDOM, TARGETED }

data class Design(
    val name: String,
    val label: String,
    val suggestions: Boolean, // annotators start from the current model's prediction
    val queue: Queue,
    val triage: Boolean, // nurse-reported errors route matching items to the front
    val phiRules: Boolean, // submissions that put PHI back are refused (the workbench's rules)
    val review: Review,
    val retrainEveryDays: Int,
    val exportLagDays: Int, // labels reach training only after an export/import round trip
    val autoAccept: Boolean = false, // confident model predictions go to training without a person
)

object Designs {
    val GENERIC = Design(
        "generic-tool", "Generic labelling tool: no model in the loop, weekly export",
        suggestions = false, queue = Queue.FIFO, triage = false, phiRules = false, review = Review.RANDOM, retrainEveryDays = 5, exportLagDays = 5,
    )
    val AUTO_ACCEPT = Design(
        "model-autoaccept", "Model alone: confident predictions skip people",
        suggestions = true, queue = Queue.FIFO, triage = false, phiRules = true, review = Review.RANDOM, retrainEveryDays = 2, exportLagDays = 0, autoAccept = true,
    )
    val WORKBENCH = Design(
        "workbench", "Workbench: suggestions, uncertainty queue, issue triage, targeted review",
        suggestions = true, queue = Queue.UNCERTAINTY, triage = true, phiRules = true, review = Review.TARGETED, retrainEveryDays = 2, exportLagDays = 0,
    )
    val WORKBENCH_FIFO = WORKBENCH.copy(name = "workbench-fifo", label = "Ablation: workbench with a first-in-first-out queue", queue = Queue.FIFO)
    val WORKBENCH_NO_TRIAGE = WORKBENCH.copy(name = "workbench-no-triage", label = "Ablation: workbench without issue triage", triage = false)

    val ALL = listOf(GENERIC, AUTO_ACCEPT, WORKBENCH, WORKBENCH_FIFO, WORKBENCH_NO_TRIAGE)

    fun byName(name: String) = ALL.firstOrNull { it.name == name } ?: error("unknown design $name; known: ${ALL.joinToString { it.name }}")
}
