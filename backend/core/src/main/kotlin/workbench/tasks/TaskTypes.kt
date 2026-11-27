package workbench.tasks

import workbench.annotation.AnnotationRules
import workbench.annotation.EntitySpan
import workbench.annotation.InvalidAnnotation
import workbench.annotation.Item
import workbench.annotation.Label
import workbench.eval.Wer
import workbench.phi.KnownIdentifiers
import workbench.phi.PhiDetector
import workbench.phi.PhiKind

/**
 * Annotation task types as data. The UI renders a task from its [TaskTypeSpec] alone, so a new
 * kind of labelling work (a new classification, a model comparison, an issue triage) is one
 * registration here, not a new screen. Every type brings its own validation, which always
 * includes the PHI rules, and its own agreement measure for double annotation.
 */
enum class AnswerKind { SPANS, TRANSCRIPT, SINGLE_CHOICE }

enum class AgreementMetric { SPAN_F1, ONE_MINUS_WER, COHENS_KAPPA }

data class Choice(val key: String, val title: String, val hotkey: Char)

data class TaskTypeSpec(
    val id: String,
    val version: Int,
    val title: String,
    val instructions: String,
    val answer: AnswerKind,
    val choices: List<Choice> = emptyList(),
    val agreement: AgreementMetric,
    val doubleAnnotationRate: Double,
    val allowsNote: Boolean = false,
) {
    val key get() = "$id@$version"
}

sealed interface Answer {
    data class Spans(val transcript: String, val entities: List<EntitySpan>) : Answer
    data class Transcript(val transcript: String) : Answer
    data class Pick(val choice: String, val note: String? = null) : Answer
}

interface TaskType {
    val spec: TaskTypeSpec

    /** Throws [InvalidAnnotation] with a reason the annotator can act on. */
    fun validate(item: Item, answer: Answer)

    /** Agreement over doubly annotated items, 1.0 = identical. */
    fun agreement(pairs: List<Pair<Answer, Answer>>): Double
}

private val detector = PhiDetector()
private val NOTE_BLOCKING = setOf(PhiKind.PERSON_NAME, PhiKind.INSURANCE_NUMBER, PhiKind.PHONE, PhiKind.EMAIL, PhiKind.ADDRESS, PhiKind.DATE_OF_BIRTH)

/** Free-text notes go wherever task data goes, so they are held to the same PHI rule. */
internal fun checkNote(note: String?) {
    if (note == null) return
    if (note.length > 500) throw InvalidAnnotation("note too long (max 500 characters)")
    val hits = detector.detect(note, KnownIdentifiers()).filter { it.kind in NOTE_BLOCKING }
    if (hits.isNotEmpty()) throw InvalidAnnotation("the note looks like it contains PHI (${hits.joinToString { it.kind.name.lowercase() }}); describe the problem without identifiers")
}

class EntityTaskType : TaskType {
    override val spec = TaskTypeSpec(
        id = "care-entities", version = 1, title = "Care entities",
        instructions = "Correct the transcript, then mark care information. Keep [PLACEHOLDERS] as they are.",
        answer = AnswerKind.SPANS, agreement = AgreementMetric.SPAN_F1, doubleAnnotationRate = 0.15,
        choices = Label.entries.map { Choice(it.name, it.description, it.hotkey) },
    )

    override fun validate(item: Item, answer: Answer) {
        val a = answer as? Answer.Spans ?: throw InvalidAnnotation("${spec.key} expects spans")
        AnnotationRules.validate(item, a.transcript, a.entities)
    }

    override fun agreement(pairs: List<Pair<Answer, Answer>>): Double {
        var tp = 0
        var total = 0
        for ((x, y) in pairs) {
            val a = (x as Answer.Spans).entities
            val b = (y as Answer.Spans).entities
            tp += a.count { it in b }
            total += a.size + b.size
        }
        return if (total == 0) 1.0 else 2.0 * tp / total
    }
}

class TranscriptTaskType : TaskType {
    override val spec = TaskTypeSpec(
        id = "transcript-correction", version = 1, title = "Transcript correction",
        instructions = "Make the transcript say exactly what was dictated. Keep [PLACEHOLDERS] as they are.",
        answer = AnswerKind.TRANSCRIPT, agreement = AgreementMetric.ONE_MINUS_WER, doubleAnnotationRate = 0.10,
    )

    override fun validate(item: Item, answer: Answer) {
        val a = answer as? Answer.Transcript ?: throw InvalidAnnotation("${spec.key} expects a transcript")
        AnnotationRules.validate(item, a.transcript, emptyList())
    }

    override fun agreement(pairs: List<Pair<Answer, Answer>>): Double {
        var err = 0
        var ref = 0
        for ((x, y) in pairs) {
            val c = Wer.errors((x as Answer.Transcript).transcript, (y as Answer.Transcript).transcript)
            err += c.errors
            ref += c.referenceWords
        }
        return if (ref == 0) 1.0 else (1.0 - err.toDouble() / ref).coerceAtLeast(0.0)
    }
}

/** Any single-choice task: dictation intent, model preference, issue triage, or a new one. */
class ChoiceTaskType(override val spec: TaskTypeSpec) : TaskType {
    init {
        require(spec.answer == AnswerKind.SINGLE_CHOICE) { "${spec.key}: a choice task needs SINGLE_CHOICE answers" }
        require(spec.choices.size >= 2) { "${spec.key}: at least two choices" }
        require(spec.choices.map { it.key }.toSet().size == spec.choices.size) { "${spec.key}: duplicate choice keys" }
        require(spec.choices.map { it.hotkey }.toSet().size == spec.choices.size) { "${spec.key}: duplicate hotkeys" }
    }

    override fun validate(item: Item, answer: Answer) {
        val a = answer as? Answer.Pick ?: throw InvalidAnnotation("${spec.key} expects a choice")
        if (spec.choices.none { it.key == a.choice }) throw InvalidAnnotation("'${a.choice}' is not a choice of ${spec.key}")
        if (a.note != null && !spec.allowsNote) throw InvalidAnnotation("${spec.key} takes no note")
        checkNote(a.note)
    }

    override fun agreement(pairs: List<Pair<Answer, Answer>>): Double =
        workbench.annotation.Agreement.cohensKappa(pairs.map { (it.first as Answer.Pick).choice }, pairs.map { (it.second as Answer.Pick).choice })
}

class UnknownTaskType(key: String) : RuntimeException("unknown task type $key")

/** The registry the API serves to the UI and the queue consults; ids and versions are unique. */
class TaskTypeRegistry(types: List<TaskType> = BUILT_IN) {
    private val byKey = linkedMapOf<String, TaskType>()

    init { types.forEach(::register) }

    fun register(type: TaskType) {
        require(type.spec.key !in byKey) { "${type.spec.key} is registered twice" }
        require(type.spec.doubleAnnotationRate in 0.0..1.0) { "${type.spec.key}: doubleAnnotationRate must be in [0, 1]" }
        byKey[type.spec.key] = type
    }

    fun get(key: String): TaskType = byKey[key] ?: throw UnknownTaskType(key)

    fun specs(): List<TaskTypeSpec> = byKey.values.map { it.spec }

    companion object {
        val INTENT = TaskTypeSpec(
            id = "dictation-intent", version = 1, title = "Dictation intent",
            instructions = "What is this dictation mainly about? Pick the closest.",
            answer = AnswerKind.SINGLE_CHOICE, agreement = AgreementMetric.COHENS_KAPPA, doubleAnnotationRate = 0.10,
            choices = listOf(
                Choice("vitals", "Vital signs", '1'), Choice("medication", "Medication", '2'), Choice("wound", "Wound care", '3'),
                Choice("mobility", "Mobility and falls", '4'), Choice("daily_report", "Daily report, several topics", '5'), Choice("not_care", "Not care documentation", '6'),
            ),
        )
        val MODEL_PREFERENCE = TaskTypeSpec(
            id = "model-preference", version = 1, title = "Which transcript is better?",
            instructions = "Two models transcribed the same dictation. Which output would a nurse rather correct?",
            answer = AnswerKind.SINGLE_CHOICE, agreement = AgreementMetric.COHENS_KAPPA, doubleAnnotationRate = 0.20,
            choices = listOf(Choice("a", "A is better", 'a'), Choice("b", "B is better", 'b'), Choice("tie", "About the same", 't'), Choice("both_wrong", "Both are unusable", 'x')),
        )
        val ML_ISSUE = TaskTypeSpec(
            id = "ml-issue", version = 1, title = "ML issue triage",
            instructions = "A nurse corrected the app's output. What went wrong?",
            answer = AnswerKind.SINGLE_CHOICE, agreement = AgreementMetric.COHENS_KAPPA, doubleAnnotationRate = 0.10, allowsNote = true,
            choices = listOf(
                Choice("asr_mishearing", "Speech model misheard", '1'), Choice("missed_entity", "Tagger missed care information", '2'),
                Choice("wrong_label", "Tagger used the wrong label", '3'), Choice("phi_in_output", "Identifier in the output", '4'),
                Choice("workflow", "App or workflow, not the model", '5'), Choice("no_issue", "Not an error", '6'),
            ),
        )
        val BUILT_IN: List<TaskType> = listOf(EntityTaskType(), TranscriptTaskType(), ChoiceTaskType(INTENT), ChoiceTaskType(MODEL_PREFERENCE), ChoiceTaskType(ML_ISSUE))
    }
}
