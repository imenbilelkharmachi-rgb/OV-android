package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Agnelages. */
internal object LambingKnowledge {
    private val weights4 = listOf("bw15", "bw25", "bw35", "bw45")
    private val weightKg = mapOf("bw15" to 1.5, "bw25" to 2.5, "bw35" to 3.5, "bw45" to 4.5)
    private val coloTimes7 = listOf("t0", "t1", "t2", "t4", "t6", "t12", "t24")
    private val iggSources4 = listOf("dam", "stored", "cow", "artificial")
    private val iggAbs = mapOf("h0" to 100, "h1" to 90, "h2" to 75, "h4" to 50, "h6" to 35, "h12" to 15, "h24" to 0)
    private val storage4 = listOf("fridge", "freezer", "thaw", "heat")
    private val steps7 = listOf("s1", "s2", "s3", "s4", "s5", "s6", "s7")
    private val rectal4 = listOf("r36", "r37", "r38", "r39")
    private val ageHours7 = listOf("a0", "a2", "a6", "a12", "a24", "a48", "a72")
    private val hypoSigns4 = listOf("weak", "cold", "coma", "no_suck")
    private val navelProducts4 = listOf("iodine", "chlorhex", "spray", "dip")
    private val penDays7 = listOf("pd1", "pd2", "pd3", "pd4", "pd5", "pd6", "pd7")
    private val penM2 = mapOf("single" to 1.2, "twin" to 1.5, "triplet" to 2.0, "quad" to 2.5)
    private val birthStages7 = listOf("restless", "pawing", "waterbag", "feet", "head", "delivery", "placenta")
    private val intervals4 = listOf("iv2h", "iv1h", "iv30", "ivcont")
    private val presentations7 = listOf("anterior", "posterior", "headback", "legback", "breech", "entangled", "oversized")
    private val minutes4 = listOf("mn15", "mn30", "mn45", "mn60")
    private val forces4 = listOf("one", "two", "mechanical", "none")
    private val phases7 = listOf("ph1", "ph2", "ph3", "ph4", "ph5", "ph6", "ph7")
    private val indications7 = listOf("ringwomb", "torsion", "monster", "twins_locked", "big_lamb", "dead_dystocia", "failed_pull")
    private val timings4 = listOf("tm30", "tm60", "tm120", "tm240")
    private val scores4 = listOf("sc1", "sc2", "sc3", "sc4")
    private val minutes7 = listOf("mi0", "mi1", "mi2", "mi3", "mi5", "mi10", "mi15")
    private val adoptMethods4 = listOf("wet", "scent", "pen", "stockinette")
    private val milkAges7 = listOf("ma1", "ma2", "ma3", "ma4", "ma5", "ma6", "ma7")
    private val milkPct = mapOf("ma1" to 15, "ma2" to 18, "ma3" to 20, "ma4" to 20, "ma5" to 20, "ma6" to 18, "ma7" to 15)
    private val weanDays = mapOf("pastoral" to 90, "agropastoral" to 75, "intensive" to 60, "feedlot" to 55)
    private val mortalityCauses7 = listOf("starvation", "hypothermia", "dystocia", "infection", "predation", "crushing", "abandon")
    private val bondHours7 = listOf("bh0", "bh1", "bh2", "bh6", "bh12", "bh24", "bh48")
    private val idDays7 = listOf("id1", "id2", "id3", "id5", "id7", "id14", "id30")
    private val birthWeightBase = mapOf("barbarine" to 3.6, "ouled_djellal" to 3.8, "dman" to 2.6, "timahdite" to 3.5, "sardi" to 3.7, "merinos" to 3.4, "suffolk" to 4.2)
    private val litterWeightAdj = mapOf("single" to 0.4, "twin" to -0.3, "triplet" to -0.7, "quad" to -0.9)
    private val twinTasks7 = listOf("colostrum", "tag", "weigh", "warm", "teats", "watch", "supplement")
    private val udderSigns4 = listOf("plug", "mastitis", "colostrum", "lesion")
    private val metritisSigns4 = listOf("smell", "fever", "appetite", "discharge")
    private val toxWeeks7 = listOf("tw6", "tw5", "tw4", "tw3", "tw2", "tw1", "tw0")

    val families: List<TipFamily> = listOf(
        fam("colostrum_first", HEALTH, "th_neonatal", ESSENTIAL, S.NRC, S.PUGH,
            grid("bw" to weights4, "ct" to coloTimes7) { p -> p + ("ml" to (weightKg.getValue(p["bw"]!!) * 50).toInt().toString()) }),
        fam("colostrum_total", HEALTH, "th_neonatal", ESSENTIAL, S.NRC, S.MERCK,
            grid("bw" to weights4, "d" to DAYS7) { p -> p + ("ml" to (weightKg.getValue(p["bw"]!!) * 200).toInt().toString()) }),
        fam("igg_window", HEALTH, "th_neonatal", ESSENTIAL, S.PUGH,
            grid("h" to HOURS7, "so" to iggSources4) { p -> p + ("pc" to iggAbs.getValue(p["h"]!!).toString()) }),
        fam("stored_colostrum", HEALTH, "th_neonatal", RECOMMENDED, S.PUGH, S.MERCK,
            grid("st" to storage4, "sp" to steps7) { p -> p + ("t" to "50") }),
        fam("hypothermia", HEALTH, "th_neonatal", ESSENTIAL, S.PUGH, S.MERCK,
            grid("re" to rectal4, "ah" to ageHours7)),
        fam("hypoglycemia", HEALTH, "th_neonatal", ESSENTIAL, S.PUGH,
            grid("hs" to hypoSigns4, "ah" to ageHours7) { p -> p + ("ml" to "10") }),
        fam("navel", HEALTH, "th_neonatal", ESSENTIAL, S.MERCK, S.PUGH,
            grid("np" to navelProducts4, "ct" to coloTimes7) { p -> p + ("pc" to "7") }),
        fam("lambing_pen", WELFARE, "th_housing", ESSENTIAL, S.FAWC, S.SARGISON,
            grid("li" to LITTER4, "pd" to penDays7) { p -> p + ("m2" to n(penM2.getValue(p["li"]!!))) }),
        fam("surveillance", MANAGEMENT, "th_monitoring", ESSENTIAL, S.SARGISON, S.PUGH,
            grid("bs" to birthStages7, "iv" to intervals4)),
        fam("dystocia", HEALTH, "th_dystocia", ESSENTIAL, S.PUGH, S.MERCK,
            grid("pr" to presentations7, "mn" to minutes4)),
        fam("traction", HEALTH, "th_dystocia", RECOMMENDED, S.PUGH,
            grid("fo" to forces4, "ph" to phases7)),
        fam("cesarean", HEALTH, "th_dystocia", ADVANCED, S.PUGH,
            grid("ind" to indications7, "tm" to timings4)),
        fam("vitality", HEALTH, "th_neonatal", RECOMMENDED, S.PUGH, S.MERCK,
            grid("sc" to scores4, "mi" to minutes7)),
        fam("adoption", MANAGEMENT, "th_behavior", RECOMMENDED, S.SARGISON, S.FAO,
            grid("am" to adoptMethods4, "d" to DAYS7)),
        fam("artificial_milk", NUTRITION, "th_feeding", RECOMMENDED, S.NRC, S.FAO,
            grid("ma" to milkAges7, "bw" to weights4) { p -> p + ("pc" to milkPct.getValue(p["ma"]!!).toString()) }),
        fam("weaning_age", GROWTH, "th_weaning", ESSENTIAL, S.INRA, S.NRC,
            grid("sy" to SYSTEMS4, "br" to BREEDS7) { p -> p + ("d" to weanDays.getValue(p["sy"]!!).toString()) }),
        fam("weaning_weight", GROWTH, "th_weaning", ESSENTIAL, S.NRC, S.INRA,
            grid("bw" to weights4, "br" to BREEDS7) { p -> p + ("kg" to n(weightKg.getValue(p["bw"]!!) * 2.8)) }),
        fam("neonatal_mortality", MANAGEMENT, "th_monitoring", RECOMMENDED, S.FAO, S.SARGISON,
            grid("mc" to mortalityCauses7, "sy" to SYSTEMS4) { p -> p + ("pc" to "5") }),
        fam("bonding", WELFARE, "th_behavior", ESSENTIAL, S.FAWC, S.PUGH,
            grid("li" to LITTER4, "bh" to bondHours7)),
        fam("birth_id", MANAGEMENT, "th_id", RECOMMENDED, S.WOAH, S.FAO,
            grid("sy" to SYSTEMS4, "id" to idDays7)),
        fam("birth_weight", GROWTH, "th_monitoring", RECOMMENDED, S.NRC, S.INRA,
            grid("br" to BREEDS7, "li" to LITTER4) { p -> p + ("kg" to n(birthWeightBase.getValue(p["br"]!!) + litterWeightAdj.getValue(p["li"]!!))) }),
        fam("twins", MANAGEMENT, "th_monitoring", RECOMMENDED, S.SARGISON, S.PUGH,
            grid("li" to LITTER4, "tt" to twinTasks7)),
        fam("udder_check", HEALTH, "th_postpartum", ESSENTIAL, S.PUGH, S.MERCK,
            grid("d" to DAYS7, "us" to udderSigns4)),
        fam("metritis", HEALTH, "th_postpartum", RECOMMENDED, S.PUGH,
            grid("d" to DAYS7, "ms" to metritisSigns4)),
        fam("pregnancy_toxemia", HEALTH, "th_metabolic", ESSENTIAL, S.PUGH, S.NRC,
            grid("li" to LITTER4, "tw" to toxWeeks7)),
    )
}