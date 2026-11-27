package workbench

import org.junit.jupiter.api.Test
import workbench.annotation.EntitySpan
import workbench.annotation.InvalidAnnotation
import workbench.annotation.Item
import workbench.annotation.Label
import workbench.tasks.AgreementMetric
import workbench.tasks.Answer
import workbench.tasks.AnswerKind
import workbench.tasks.Choice
import workbench.tasks.ChoiceTaskType
import workbench.tasks.TaskTypeRegistry
import workbench.tasks.TaskTypeSpec
import workbench.tasks.UnknownTaskType
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TaskTypesTest {
    private val registry = TaskTypeRegistry()
    private val item = Item("itm_1", "t1", "p1", "f1", "r_1", Instant.EPOCH, "asr-v1", "Frau [NAME] hat Schmerzen im Knie", emptyList())

    @Test
    fun `built-in types are registered with unique keys`() {
        val keys = registry.specs().map { it.key }
        assertEquals(listOf("care-entities@1", "transcript-correction@1", "dictation-intent@1", "model-preference@1", "ml-issue@1"), keys)
    }

    @Test
    fun `every type enforces the PHI rule on what it stores`() {
        assertFailsWith<InvalidAnnotation> { registry.get("care-entities@1").validate(item, Answer.Spans("Frau Hansen hat Schmerzen im Knie", emptyList())) }
        assertFailsWith<InvalidAnnotation> { registry.get("transcript-correction@1").validate(item, Answer.Transcript("Frau Hansen hat Schmerzen im Knie")) }
        assertFailsWith<InvalidAnnotation> { registry.get("ml-issue@1").validate(item, Answer.Pick("missed_entity", "Frau Gertrud Hansen, geb. 12.03.1931, wurde übersehen")) }
        registry.get("ml-issue@1").validate(item, Answer.Pick("missed_entity", "Knie-Schmerzen nicht als Schmerz erkannt"))
        registry.get("care-entities@1").validate(item, Answer.Spans(item.asrText, listOf(EntitySpan(16, 33, Label.PAIN))))
    }

    @Test
    fun `choice tasks reject unknown choices, notes where none are allowed, and wrong answer kinds`() {
        val intent = registry.get("dictation-intent@1")
        intent.validate(item, Answer.Pick("medication"))
        assertFailsWith<InvalidAnnotation> { intent.validate(item, Answer.Pick("weather")) }
        assertFailsWith<InvalidAnnotation> { intent.validate(item, Answer.Pick("medication", "a note")) }
        assertFailsWith<InvalidAnnotation> { intent.validate(item, Answer.Transcript("x")) }
    }

    @Test
    fun `a new task type is one registration, and bad specs are refused`() {
        val r = TaskTypeRegistry()
        r.register(ChoiceTaskType(TaskTypeSpec("fall-risk", 1, "Fall risk", "Is a fall risk mentioned?", AnswerKind.SINGLE_CHOICE, listOf(Choice("yes", "Yes", 'y'), Choice("no", "No", 'n')), AgreementMetric.COHENS_KAPPA, 0.1)))
        assertTrue(r.specs().any { it.key == "fall-risk@1" })
        assertFailsWith<IllegalArgumentException> { r.register(ChoiceTaskType(r.get("fall-risk@1").spec)) }
        assertFailsWith<IllegalArgumentException> { ChoiceTaskType(TaskTypeSpec("dup", 1, "Dup", "", AnswerKind.SINGLE_CHOICE, listOf(Choice("a", "A", 'a'), Choice("b", "B", 'a')), AgreementMetric.COHENS_KAPPA, 0.1)) }
        assertFailsWith<UnknownTaskType> { r.get("nope@1") }
    }

    @Test
    fun `agreement uses the type's own measure`() {
        val ent = registry.get("care-entities@1")
        val e = EntitySpan(16, 33, Label.PAIN)
        assertEquals(1.0, ent.agreement(listOf(Answer.Spans(item.asrText, listOf(e)) to Answer.Spans(item.asrText, listOf(e)))))
        val tr = registry.get("transcript-correction@1")
        assertEquals(1.0, tr.agreement(listOf(Answer.Transcript("a b c d") to Answer.Transcript("a b c d"))))
        assertEquals(0.75, tr.agreement(listOf(Answer.Transcript("a b c d") to Answer.Transcript("a b x d"))), 1e-9)
        val intent = registry.get("dictation-intent@1")
        val same = listOf("vitals", "wound", "vitals", "mobility").map { Answer.Pick(it) as Answer }
        assertEquals(1.0, intent.agreement(same.zip(same)), 1e-9)
    }
}
