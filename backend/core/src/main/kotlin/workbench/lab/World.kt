package workbench.lab

import workbench.annotation.EntitySpan
import workbench.annotation.Label
import kotlin.random.Random

/**
 * The annotation lab's world: a stream of de-identified care dictations with known gold
 * entities, arriving week by week from five facilities. From [LabConfig.driftWeek] on, new
 * vocabulary appears (new anticoagulants, a new wound type, oxygen saturation), first in two
 * facilities, later everywhere, the way a new medication plan or a new customer changes what
 * nurses say. Placeholders such as [NAME] stand where the de-identifier replaced PHI.
 */
data class LabItem(
    val id: String,
    val facility: String,
    val day: Int,
    val text: String,
    val gold: List<EntitySpan>,
    val drift: Boolean, // contains vocabulary that only exists after the drift
    val driftEntities: Set<Int> = emptySet(), // indices into gold of entities that use that vocabulary
)

class World(private val config: LabConfig, seed: Int) {
    val facilities = listOf("hamburg-alster", "kiel-hafen", "luebeck-mitte", "muenchen-west", "augsburg-ost")
    private val driftFacilities = facilities.take(2)

    /** Speech-recognition typos: more in the facility with a strong regional accent. */
    private fun typoRate(facility: String) = if (facility == "luebeck-mitte") config.typoRateAccent else config.typoRate

    private inner class Builder(private val r: Random, private val typo: Double) {
        val sb = StringBuilder()
        val entities = mutableListOf<EntitySpan>()
        val driftEntities = mutableSetOf<Int>()
        var drift = false

        /** Words get the occasional misrecognition; placeholders, digits and punctuation stay intact. */
        private fun noisy(s: String): String = s.split(" ").joinToString(" ") { w ->
            if (w.length < 4 || w.startsWith("[") || w.any { it.isDigit() } || r.nextDouble() >= typo) w
            else {
                val i = 1 + r.nextInt(w.length - 2)
                when (r.nextInt(3)) {
                    0 -> w.substring(0, i) + w[i + 1] + w[i] + w.substring(i + 2) // swapped letters
                    1 -> w.removeRange(i, i + 1) // dropped letter
                    else -> w.substring(0, i) + w[i] + w.substring(i) // doubled letter
                }
            }
        }

        fun text(s: String) = apply { sb.append(noisy(s)) }
        fun entity(s: String, label: Label, isDrift: Boolean = false) = apply {
            val surface = noisy(s)
            if (isDrift) driftEntities += entities.size
            entities += EntitySpan(sb.length, sb.length + surface.length, label)
            sb.append(surface)
        }
    }

    private fun Random.pick(xs: List<String>) = xs[nextInt(xs.size)]

    /** Zipf-weighted pick: a few drugs are everywhere, many are rare (the long tail a model learns last). */
    private fun <T> Random.zipf(xs: List<T>): T {
        val weights = xs.indices.map { 1.0 / (it + 1) }
        var u = nextDouble() * weights.sum()
        for ((i, w) in weights.withIndex()) { u -= w; if (u <= 0) return xs[i] }
        return xs.last()
    }

    private val bodyParts = listOf("Knie", "Rücken", "Hüfte", "Schulter", "Bauch", "Kopf", "Unterschenkel", "Fuß", "Nacken", "Brustkorb")
    /** Generic drug names, most common first. Rare ones are what a model sees least and learns last. */
    private val meds = """
        Metamizol Ibuprofen Ramipril Metformin Pantoprazol Insulin Bisoprolol Simvastatin Furosemid Amlodipin
        Candesartan Levothyroxin Novaminsulfon Paracetamol Tilidin Mirtazapin Quetiapin Risperidon Donepezil Memantin
        Melperon Pipamperon Lorazepam Macrogol Lactulose Allopurinol Prednisolon Digitoxin Marcumar Atorvastatin
        Metoprolol Valsartan Hydrochlorothiazid Spironolacton Clopidogrel Acetylsalicylsäure Omeprazol Citalopram Sertralin Escitalopram
        Venlafaxin Duloxetin Amitriptylin Trimipramin Haloperidol Olanzapin Zopiclon Zolpidem Diazepam Oxazepam
        Tramadol Oxycodon Hydromorphon Morphin Fentanyl Buprenorphin Pregabalin Gabapentin Carbamazepin Valproinsäure
        Lamotrigin Levodopa Pramipexol Rasagilin Tamsulosin Finasterid Solifenacin Trospium Mirabegron Alendronsäure
        Colecalciferol Calciumcarbonat Eisensulfat Folsäure Cyanocobalamin Kaliumchlorid Magnesium Natriumpicosulfat Bisacodyl Loperamid
        Metoclopramid Domperidon Ondansetron Dimenhydrinat Cetirizin Loratadin Budesonid Salbutamol Tiotropium Formoterol
        Theophyllin Sitagliptin Glimepirid Empagliflozin Liraglutid Insulinglargin Nitrendipin Lercanidipin Moxonidin Doxazosin
        Verapamil Diltiazem Amiodaron Dronedaron Rivaroxaban Dabigatran Phenprocoumon Heparin Ciprofloxacin Amoxicillin
        Cefuroxim Nitrofurantoin Fosfomycin Clarithromycin Doxycyclin Fluconazol Aciclovir Hydrocortison Dexamethason Methotrexat
    """.trim().split(Regex("\\s+"))

    private val newMeds = listOf("Apixaban", "Enoxaparin", "Torasemid", "Levetiracetam", "Edoxaban", "Dapagliflozin")
    private val doses = listOf("500 mg", "400 mg", "5 mg", "1000 mg", "40 mg", "8 Einheiten", "2,5 mg", "20 mg", "1 Tablette", "20 Tropfen", "10 ml", "eine halbe Tablette")
    private val schedules = listOf("morgens", "abends", "zweimal täglich", "bei Bedarf", "mittags", "zur Nacht", "nach dem Frühstück")

    private fun medication(r: Random, b: Builder, name: String, isDrift: Boolean) {
        when (r.nextInt(3)) {
            0 -> b.entity(name, Label.MEDICATION, isDrift).text(" ").entity("${r.pick(doses)} ${r.pick(schedules)}", Label.DOSAGE).text(r.pick(listOf(" verabreicht. ", " gegeben. ", " eingenommen. ")))
            1 -> b.text(r.pick(listOf("Hat ", "Erhielt "))).entity(r.pick(doses), Label.DOSAGE).text(" ").entity(name, Label.MEDICATION, isDrift).text(" ").entity(r.pick(schedules), Label.DOSAGE).text(". ")
            else -> b.text("Bedarfsmedikation ").entity(name, Label.MEDICATION, isDrift).text(r.pick(listOf(" wegen Unruhe gegeben. ", " angeboten, abgelehnt. ")))
        }
    }

    private fun clinical(r: Random, b: Builder, driftShare: Double) {
        if (r.nextDouble() < driftShare) {
            b.drift = true
            when (r.nextInt(4)) {
                0, 1 -> medication(r, b, r.zipf(newMeds), true)
                2 -> b.entity("Ulcus cruris am Unterschenkel ${r.pick(listOf("links", "rechts"))}", Label.WOUND, true).text(r.pick(listOf(" neu verbunden. ", ", Wundauflage gewechselt. ")))
                else -> b.text(r.pick(listOf("Die ", "Gemessene "))).entity("Sauerstoffsättigung ${r.pick(listOf("lag bei ", "von ", ""))}${r.nextInt(86, 99)} Prozent", Label.VITAL_SIGN, true).text(". ")
            }
            return
        }
        when (r.nextInt(12)) {
            0 -> b.text(r.pick(listOf("Vitalzeichen: ", "Gemessen: ", ""))).entity("RR ${r.nextInt(105, 165)}/${r.nextInt(60, 95)}", Label.VITAL_SIGN).text(", ").entity("${r.pick(listOf("Puls", "Herzfrequenz", "HF"))} ${r.nextInt(55, 105)}", Label.VITAL_SIGN).text(". ")
            1 -> b.text(r.pick(listOf("Gemessen wurde eine ", "Leicht erhöhte ", "Normale "))).entity("Temperatur von ${r.nextInt(36, 39)},${r.nextInt(10)} Grad", Label.VITAL_SIGN).text(". ")
            2 -> b.text(r.pick(listOf("Der ", "Nüchtern "))).entity("${r.pick(listOf("Blutzucker", "BZ"))} ${r.pick(listOf("lag bei ", "von ", ""))}${r.nextInt(80, 260)} mg/dl", Label.VITAL_SIGN).text(". ")
            3, 4 -> medication(r, b, r.zipf(meds), false)
            // Guideline: only present findings are labelled. A denied pain or a healed wound is not,
            // and the words that say so come after the finding, out of the tagger's one-word window.
            5 -> if (r.nextDouble() < config.negatedShare) {
                b.text("${r.pick(listOf("Schmerzen", "Druckschmerz", "ziehende Schmerzen"))} ${r.pick(listOf("im", "am"))} ${r.pick(bodyParts)} ${r.pick(listOf("wurden heute verneint", "sind laut Bewohnerin nicht mehr vorhanden", "konnten nicht festgestellt werden"))}. ")
            } else {
                b.text(r.pick(listOf("Klagt über ", "Äußert ", "Gibt "))).entity("${r.pick(listOf("Schmerzen", "Druckschmerz", "ziehende Schmerzen"))} ${r.pick(listOf("im", "am"))} ${r.pick(bodyParts)}", Label.PAIN).text(", ").entity("${r.pick(listOf("Stärke", "NRS", "Intensität"))} ${r.nextInt(2, 9)} von 10", Label.PAIN).text(". ")
            }
            6 -> if (r.nextDouble() < config.negatedShare) {
                b.text("${r.pick(listOf("Dekubitus", "Druckgeschwür", "Rötung"))} ${r.pick(listOf("am", "im"))} ${r.pick(listOf("Steiß", "Fersenbereich", "Gesäß", "Hinterkopf"))} ${r.pick(listOf("ist vollständig abgeheilt", "nicht mehr sichtbar", "wurde ausgeschlossen"))}. ")
            } else {
                b.entity("${r.pick(listOf("Dekubitus", "Druckgeschwür", "Rötung"))} ${r.pick(listOf("am", "im"))} ${r.pick(listOf("Steiß", "Fersenbereich", "Gesäß", "Hinterkopf"))}${r.pick(listOf(" Grad ${r.nextInt(1, 4)}", " Kategorie ${r.nextInt(1, 4)}", ""))}", Label.WOUND).text(r.pick(listOf(", Verband gewechselt. ", ", gelagert und dokumentiert. ")))
            }
            7 -> b.text(r.pick(listOf("Heute ", "Vormittags ", "Nachmittags ", ""))).entity(r.pick(listOf("mit Rollator auf dem Flur mobilisiert", "Transfer in den Rollstuhl mit Hilfe", "im Bett umgelagert", "mit zwei Pflegekräften aufgestanden", "selbstständig zur Toilette gegangen", "Sturz ohne Verletzung")), Label.MOBILITY).text(". ")
            8 -> b.entity(r.pick(listOf("Frühstück vollständig gegessen", "Mittagessen zur Hälfte gegessen", "Trinkmenge ${r.nextInt(6, 18)}00 ml", "Abendessen abgelehnt", "Zwischenmahlzeit angenommen", "Schluckbeschwerden beim Essen")), Label.NUTRITION).text(". ")
            9 -> b.entity(r.pick(listOf("Stuhlgang regelmäßig", "Inkontinenzmaterial gewechselt", "Urin konzentriert", "seit drei Tagen kein Stuhlgang", "Katheter gespült")), Label.EXCRETION).text(". ")
            10 -> b.text(r.pick(listOf("Wirkt ", "War ", "Zeigte sich "))).entity(r.pick(listOf("unruhig", "zufrieden", "zeitlich desorientiert", "niedergeschlagen", "weinerlich", "aggressiv gegenüber Mitbewohnern")), Label.MOOD).text(". ")
            else -> b.entity(r.pick(listOf("hat gut geschlafen", "nachts mehrfach wach", "Schlafmittel abgelehnt, lange wach", "tagsüber viel geschlafen")), Label.SLEEP).text(r.pick(listOf(". ", ", sonst unauffällig. ")))
        }
    }

    /** Share of clinical clauses that use post-drift vocabulary, by day and facility. */
    fun driftShare(day: Int, facility: String): Double {
        val start = config.driftWeek * config.daysPerWeek
        if (day < start) return 0.0
        val weeks = (day - start) / config.daysPerWeek.toDouble()
        return if (facility in driftFacilities) (0.06 + 0.03 * weeks).coerceAtMost(0.25) else (0.02 * weeks).coerceAtMost(0.12)
    }

    fun item(r: Random, id: String, day: Int, facility: String, share: Double = driftShare(day, facility)): LabItem {
        val b = Builder(r, typoRate(facility))
        b.text(r.pick(listOf("Bei Frau [NAME]: ", "Frau [NAME], ", "Herr [NAME]: ")))
        repeat(r.nextInt(2, 5)) { clinical(r, b, share) }
        when (r.nextInt(6)) {
            0 -> b.text("Tochter [NAME] informiert unter [TELEFON]. ")
            1 -> b.text("Umzug in [ZIMMER] besprochen. ")
            2 -> b.text("Sturz am [DATUM], seitdem engmaschige Kontrolle. ")
            else -> {}
        }
        return LabItem(id, facility, day, b.sb.toString().trim(), b.entities.toList(), b.drift, b.driftEntities.toSet())
    }

    private val rng = Random(seed)

    /** Items entering the labelling pool, per day. */
    val arrivals: List<List<LabItem>> = (0 until config.days).map { day ->
        (0 until config.itemsPerDay).map { k -> item(rng, "itm-d$day-$k", day, facilities[rng.nextInt(facilities.size)]) }
    }

    /** What nurses dictate in production that day; the deployed model runs on it and nurses report its errors. */
    fun production(day: Int, r: Random): List<LabItem> = (0 until config.productionPerDay).map { k -> item(r, "prod-d$day-$k", day, facilities[r.nextInt(facilities.size)]) }

    /** Seed set the first model is trained on: pre-drift items labelled before the lab starts. */
    val seedSet: List<LabItem> = (0 until config.seedItems).map { k -> item(rng, "seed-$k", -1, facilities[k % facilities.size], 0.0) }

    /**
     * Held-out gold, never labelled by the team: the distribution at the end of the period, so a
     * model is scored on what nurses say now. The drift slice is scored separately.
     */
    val test: List<LabItem> = Random(seed * 7919 + 13).let { r ->
        (0 until config.testItems).map { k -> val f = facilities[k % facilities.size]; item(r, "test-$k", config.days - 1, f) }
    }
}
