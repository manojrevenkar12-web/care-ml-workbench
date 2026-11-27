package workbench.lab

/** Every assumption of the lab in one place; `backend/lab/lab.properties` overrides the defaults. */
data class LabConfig(
    val weeks: Int = 12,
    val daysPerWeek: Int = 5,
    val driftWeek: Int = 5,
    val itemsPerDay: Int = 800, // dictations entering the labelling pool per working day
    val productionPerDay: Int = 300, // dictations the deployed model sees per day (source of issue reports)
    val seedItems: Int = 120, // labelled before day 0; the first model is trained on them
    val testItems: Int = 500,
    val annotators: Int = 2,
    val typoRate: Double = 0.06, // per word, speech-recognition misrecognitions left in the transcript
    val typoRateAccent: Double = 0.15, // the facility with a strong regional accent
    val negatedShare: Double = 0.25, // pain and wound mentions that are denied or healed (not labelled)
    val hoursPerAnnotatorPerDay: Double = 4.0,
    val hourlyCostEur: Double = 30.0,
    val doubleAnnotationRate: Double = 0.15,
    val nurseReportRate: Double = 0.06, // share of model errors a nurse reports
    val phiReentryRate: Double = 0.006, // share of items where an annotator types a name over a placeholder
    val anchoring: Double = 0.30, // chance an annotator keeps a wrong suggestion
    val autoAcceptMargin: Double = 6.0, // model-alone design: items above this margin skip people
    val autoAcceptPerDay: Int = 120,
    val targetF1: Double = 0.90,
    val driftRecallTarget: Double = 0.80,
) {
    val days get() = weeks * daysPerWeek

    companion object {
        fun from(props: Map<String, String>): LabConfig {
            val d = LabConfig()
            fun i(k: String, v: Int) = props[k]?.trim()?.toInt() ?: v
            fun x(k: String, v: Double) = props[k]?.trim()?.toDouble() ?: v
            val known = setOf(
                "weeks", "daysPerWeek", "driftWeek", "itemsPerDay", "productionPerDay", "seedItems", "testItems", "annotators", "typoRate", "typoRateAccent", "negatedShare", "hoursPerAnnotatorPerDay",
                "hourlyCostEur", "doubleAnnotationRate", "nurseReportRate", "phiReentryRate", "anchoring", "autoAcceptMargin", "autoAcceptPerDay", "targetF1", "driftRecallTarget",
            )
            val unknown = props.keys.filter { it !in known && !it.startsWith("seeds.") && it != "threads" }
            require(unknown.isEmpty()) { "unknown lab settings: $unknown" }
            return LabConfig(
                i("weeks", d.weeks), i("daysPerWeek", d.daysPerWeek), i("driftWeek", d.driftWeek), i("itemsPerDay", d.itemsPerDay), i("productionPerDay", d.productionPerDay),
                i("seedItems", d.seedItems), i("testItems", d.testItems), i("annotators", d.annotators), x("typoRate", d.typoRate), x("typoRateAccent", d.typoRateAccent), x("negatedShare", d.negatedShare), x("hoursPerAnnotatorPerDay", d.hoursPerAnnotatorPerDay),
                x("hourlyCostEur", d.hourlyCostEur), x("doubleAnnotationRate", d.doubleAnnotationRate), x("nurseReportRate", d.nurseReportRate), x("phiReentryRate", d.phiReentryRate),
                x("anchoring", d.anchoring), x("autoAcceptMargin", d.autoAcceptMargin), i("autoAcceptPerDay", d.autoAcceptPerDay), x("targetF1", d.targetF1), x("driftRecallTarget", d.driftRecallTarget),
            )
        }
    }
}
