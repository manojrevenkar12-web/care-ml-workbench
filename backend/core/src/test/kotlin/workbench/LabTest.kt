package workbench

import org.junit.jupiter.api.Test
import workbench.lab.Designs
import workbench.lab.LabConfig
import workbench.lab.Simulation
import workbench.lab.World
import workbench.model.PerceptronTrainer
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LabTest {
    /** A small world so the whole loop runs in a few seconds. */
    private val small = LabConfig(weeks = 3, driftWeek = 1, itemsPerDay = 120, productionPerDay = 60, seedItems = 60, testItems = 120, annotators = 1, hoursPerAnnotatorPerDay = 2.0)

    @Test
    fun `the perceptron learns the served tagger's format and beats an untrained model`() {
        val world = World(small, 1)
        val tagger = PerceptronTrainer(buckets = 1 shl 14, epochs = 3).train("t", world.seedSet.map { PerceptronTrainer.Example(it.text, it.gold) })
        val (f1, _) = Simulation.evaluate(tagger, world.test)
        assertTrue(f1 > 0.6, "F1 $f1 on held-out gold after training on 60 items")
        val margins = tagger.margins(world.test.first().text)
        assertTrue(margins.all { it >= 0.0 })
    }

    @Test
    fun `the world is reproducible and the drift only starts at the drift week`() {
        val a = World(small, 3)
        val b = World(small, 3)
        assertEquals(a.arrivals.flatten().map { it.text }, b.arrivals.flatten().map { it.text })
        val beforeDrift = a.arrivals.take(small.driftWeek * small.daysPerWeek).flatten()
        assertTrue(beforeDrift.none { it.drift }, "no new vocabulary before the drift week")
        assertTrue(a.test.any { it.drift }, "the held-out gold contains the new vocabulary")
        // gold spans point at real text
        a.test.forEach { t -> t.gold.forEach { g -> assertTrue(g.end <= t.text.length && g.start < g.end) } }
    }

    @Test
    fun `a run is deterministic for a seed`() {
        val x = Simulation(small, Designs.WORKBENCH, 5).run()
        val y = Simulation(small, Designs.WORKBENCH, 5).run()
        assertEquals(x, y)
    }

    @Test
    fun `the workbench's PHI rules keep typed names out of training, a generic tool does not`() {
        val leaky = small.copy(phiReentryRate = 0.2)
        val wb = Simulation(leaky, Designs.WORKBENCH, 2).run()
        val gen = Simulation(leaky, Designs.GENERIC, 2).run()
        assertEquals(0, wb.phiLeaksInTraining)
        assertTrue(wb.phiSubmissionsRefused > 0, "the rules refused submissions")
        assertTrue(gen.phiLeaksInTraining > 0, "without the rules, names reach training")
    }

    @Test
    fun `the model-alone design accepts items without people and the others never do`() {
        val auto = Simulation(small.copy(autoAcceptMargin = 0.5), Designs.AUTO_ACCEPT, 4).run()
        val wb = Simulation(small, Designs.WORKBENCH, 4).run()
        assertTrue(auto.itemsAutoAccepted > 0)
        assertEquals(0, wb.itemsAutoAccepted)
    }

    @Test
    fun `settings are read from properties and unknown keys are refused`() {
        assertEquals(7, LabConfig.from(mapOf("weeks" to "7")).weeks)
        kotlin.test.assertFailsWith<IllegalArgumentException> { LabConfig.from(mapOf("wekes" to "7")) }
    }
}
