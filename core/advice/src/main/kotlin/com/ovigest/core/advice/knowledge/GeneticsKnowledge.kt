package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Génétique. */
internal object GeneticsKnowledge {
    private val pd4 = listOf("pd_g1", "pd_g2", "pd_g3", "pd_g4")
    private val pdPc = mapOf("pd_g1" to 50, "pd_g2" to 75, "pd_g3" to 87, "pd_g4" to 94)
    private val inbreedF = mapOf("father_daughter" to 25.0, "full_sib" to 25.0, "half_sib" to 12.5, "cousin" to 6.25, "uncle_niece" to 12.5, "unrelated" to 0.0, "rotation" to 1.0)
    private val prolif = mapOf("barbarine" to 1.25, "ouled_djellal" to 1.15, "dman" to 2.4, "timahdite" to 1.2, "sardi" to 1.15, "merinos" to 1.2, "suffolk" to 1.7)
    private val cb4 = listOf("cb_terminal", "cb_maternal", "cb_rotational", "cb_backcross")
    private val cbPc = mapOf("cb_terminal" to 8, "cb_maternal" to 10, "cb_rotational" to 15, "cb_backcross" to 5)
    private val gestBase = mapOf("barbarine" to 150, "ouled_djellal" to 150, "dman" to 148, "timahdite" to 150, "sardi" to 150, "merinos" to 150, "suffolk" to 147)
    private val litterAdj = mapOf("single" to 1, "twin" to -1, "triplet" to -2, "quad" to -3)
    private val sireBirth = mapOf("barbarine" to 3.6, "ouled_djellal" to 3.8, "dman" to 2.6, "timahdite" to 3.5, "sardi" to 3.7, "merinos" to 3.4, "suffolk" to 4.4)
    private val pr7 = listOf("pr_sire", "pr_dam", "pr_birth", "pr_litter", "pr_id", "pr_perf", "pr_cull")
    private val yr7 = listOf("yr_y1", "yr_y2", "yr_y3", "yr_y4", "yr_y5", "yr_y6", "yr_y7")
    private val scrotal = mapOf("ram_lamb" to 24, "hogget" to 28, "adult" to 32, "aged" to 30)
    private val gd7 = listOf("gd_entropion", "gd_cryptorchid", "gd_hernia", "gd_jaw", "gd_woolblind", "gd_foot", "gd_udder")
    private val ev4 = listOf("ev_raw", "ev_corrected", "ev_ratio", "ev_index")
    private val ramPer = mapOf("ram_lamb" to 15, "hogget" to 25, "adult" to 40, "aged" to 25)
    private val bp4 = listOf("bp_pure", "bp_f1", "bp_f2", "bp_backcross")
    private val cs4 = listOf("cs_insitu", "cs_exsitu", "cs_cryo", "cs_register")
    private val gp4 = listOf("gp_intensity", "gp_accuracy", "gp_variation", "gp_generation")

    val families: List<TipFamily> = listOf(
        fam("pedigree_depth", GENETICS, "th_selection", ESSENTIAL, S.INRA, S.FAO,
            grid("pd" to pd4, "a" to AGES7) { p -> p + ("pc" to pdPc.getValue(p["pd"]!!).toString()) }),
        fam("inbreeding_limit", GENETICS, "th_selection", ESSENTIAL, S.INRA, S.PUGH,
            grid("ma" to listOf("father_daughter", "full_sib", "half_sib", "cousin", "uncle_niece", "unrelated", "rotation"), "sy" to SYSTEMS4) { p -> p + ("f" to n(inbreedF.getValue(p["ma"]!!))) }),
        fam("ram_selection_index", GENETICS, "th_selection", RECOMMENDED, S.SARGISON, S.INRA,
            grid("tr" to listOf("udder", "teeth", "feet", "prolificacy", "growth", "mothering", "wool"), "ra" to RAMAGES4)),
        fam("ewe_culling_genetic", GENETICS, "th_culling", RECOMMENDED, S.SARGISON, S.FAO,
            grid("r" to listOf("teeth", "udder", "feet", "fertility"), "a" to AGES7)),
        fam("prolificacy_selection", GENETICS, "th_breeds", ADVANCED, S.INRA, S.FAO,
            grid("br" to BREEDS7, "pa" to listOf("p1", "p2", "p3", "p4")) { p ->
                val adj = when (p["pa"]) { "p1" -> -0.2; "p2" -> 0.0; "p3" -> 0.1; else -> 0.05 }
                p + ("r" to n(prolif.getValue(p["br"]!!) + adj))
            }),
        fam("crossbreeding_heterosis", GENETICS, "th_breeds", ADVANCED, S.INRA, S.FAO,
            grid("br" to BREEDS7, "cb" to cb4) { p -> p + ("pc" to cbPc.getValue(p["cb"]!!).toString()) }),
        fam("breed_adaptation", GENETICS, "th_breeds", RECOMMENDED, S.FAO, S.INRA,
            grid("br" to BREEDS7, "cl" to listOf("arid", "semi_arid", "humid", "mountain"))),
        fam("gestation_breed", GENETICS, "th_gestation", RECOMMENDED, S.INRA, S.PUGH,
            grid("br" to BREEDS7, "li" to LITTER4) { p -> p + ("d" to (gestBase.getValue(p["br"]!!) + litterAdj.getValue(p["li"]!!)).toString()) }),
        fam("dystocia_sire", GENETICS, "th_selection", ESSENTIAL, S.PUGH, S.SARGISON,
            grid("br" to BREEDS7, "ra" to RAMAGES4) { p -> p + ("kg" to n(sireBirth.getValue(p["br"]!!))) }),
        fam("pedigree_recording", DATA, "th_records", ESSENTIAL, S.FAO, S.WOAH,
            grid("pr" to pr7, "sy" to SYSTEMS4)),
        fam("unique_id_genetic", MANAGEMENT, "th_id", ESSENTIAL, S.WOAH, S.FAO,
            grid("a" to AGES7, "sy" to SYSTEMS4)),
        fam("ram_rotation_gen", GENETICS, "th_selection", ESSENTIAL, S.SARGISON, S.INRA,
            grid("sy" to SYSTEMS4, "yr" to yr7) { p -> p + ("y" to "2") }),
        fam("daughter_performance", GENETICS, "th_selection", ADVANCED, S.INRA, S.SARGISON,
            grid("tr" to listOf("udder", "teeth", "feet", "prolificacy", "growth", "mothering", "wool"), "pa" to listOf("p1", "p2", "p3", "p4"))),
        fam("fertility_heritability", GENETICS, "th_fertility", ADVANCED, S.INRA, S.FAO,
            grid("tr" to listOf("udder", "teeth", "feet", "prolificacy", "growth", "mothering", "wool"), "sy" to SYSTEMS4) { p -> p + ("pc" to "10") }),
        fam("scrotal_selection", GENETICS, "th_fertility", RECOMMENDED, S.PUGH, S.SARGISON,
            grid("ra" to RAMAGES4, "br" to BREEDS7) { p -> p + ("cm" to scrotal.getValue(p["ra"]!!).toString()) }),
        fam("ewe_lamb_breeding", GENETICS, "th_fertility", RECOMMENDED, S.SARGISON, S.INRA,
            grid("br" to BREEDS7, "bc" to BCS4) { p -> p + ("pc" to "65") }),
        fam("genetic_defects", GENETICS, "th_selection", ESSENTIAL, S.PUGH, S.MERCK,
            grid("gd" to gd7, "a" to RAMAGES4)),
        fam("breeding_values", DATA, "th_records", ADVANCED, S.INRA, S.FAO,
            grid("tr" to listOf("udder", "teeth", "feet", "prolificacy", "growth", "mothering", "wool"), "ev" to ev4)),
        fam("ram_ratio_gen", GENETICS, "th_fertility", RECOMMENDED, S.PUGH, S.SARGISON,
            grid("ra" to RAMAGES4, "g" to listOf("g10", "g20", "g30", "g40", "g50", "g75", "g100")) { p ->
                p + ("nr" to kotlin.math.ceil(p["g"]!!.removePrefix("g").toInt() / ramPer.getValue(p["ra"]!!).toDouble()).toInt().toString())
            }),
        fam("avoid_sire_daughter", GENETICS, "th_selection", ESSENTIAL, S.SARGISON, S.INRA,
            grid("ma" to listOf("father_daughter", "full_sib", "half_sib", "cousin", "uncle_niece", "unrelated", "rotation"), "ge" to listOf("gen1", "gen2", "gen3", "gen4")) { p -> p + ("f" to n(inbreedF.getValue(p["ma"]!!))) }),
        fam("breed_purity", GENETICS, "th_breeds", ADVANCED, S.FAO, S.INRA,
            grid("br" to BREEDS7, "bp" to bp4)),
        fam("conservation_local", GENETICS, "th_breeds", ADVANCED, S.FAO, S.WOAH,
            grid("br" to BREEDS7, "cs" to cs4)),
        fam("mating_plan", GENETICS, "th_selection", RECOMMENDED, S.SARGISON, S.INRA,
            grid("sy" to SYSTEMS4, "tr" to listOf("udder", "teeth", "feet", "prolificacy", "growth", "mothering", "wool"))),
        fam("genetic_progress", GENETICS, "th_selection", ADVANCED, S.INRA, S.FAO,
            grid("tr" to listOf("udder", "teeth", "feet", "prolificacy", "growth", "mothering", "wool"), "gp" to gp4)),
        fam("buy_ram_check", GENETICS, "th_selection", ESSENTIAL, S.SARGISON, S.PUGH,
            grid("ch" to listOf("testicles", "scrotum", "feet", "teeth", "body", "libido", "semen"), "o" to listOf("local", "market", "import", "show"))),
    )
}