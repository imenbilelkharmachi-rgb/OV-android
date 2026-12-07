package com.ovigest.core.advice.knowledge

import com.ovigest.core.advice.AdviceCategory.*
import com.ovigest.core.advice.AdvicePriority.*
import com.ovigest.core.advice.AdviceSources as S

/** 25 familles × 28 contextes = 700 conseils Économie (rentabilité, coûts, marchés). */
internal object EconomicsKnowledge {
    private val costBase = mapOf("pastoral" to 60, "agropastoral" to 65, "intensive" to 70, "feedlot" to 75)
    private val fcrBase = mapOf("barbarine" to 5.5, "ouled_djellal" to 5.5, "dman" to 6.0, "timahdite" to 5.5, "sardi" to 5.5, "merinos" to 6.5, "suffolk" to 4.5)
    private val fcrMult = mapOf("pastoral" to 1.1, "agropastoral" to 1.05, "intensive" to 1.0, "feedlot" to 0.95)
    private val priceIdx = mapOf("winter" to 90, "spring" to 100, "summer" to 110, "autumn" to 130)
    private val wg4 = listOf("wg_fine", "wg_medium", "wg_coarse", "wg_stained")
    private val wgIdx = mapOf("wg_fine" to 120, "wg_medium" to 100, "wg_coarse" to 70, "wg_stained" to 50)
    private val milkBase = mapOf("ma1" to 0.7, "ma2" to 1.0, "ma3" to 1.0, "ma4" to 0.9, "ma5" to 0.8, "ma6" to 0.65, "ma7" to 0.5)
    private val flushGain = mapOf("thin" to 20, "fair" to 15, "good" to 8, "fat" to 0)
    private val cf7 = listOf("cf_feed", "cf_vet", "cf_labor", "cf_sale", "cf_purchase", "cf_subsidy", "cf_invest")
    private val pt4 = listOf("pt_client", "pt_supplier", "pt_vet", "pt_coop")
    private val cur4 = listOf("cur_tnd", "cur_dzd", "cur_mad", "cur_eur")
    private val prd7 = listOf("prd_lamb", "prd_cull", "prd_wool", "prd_milk", "prd_manure", "prd_feed", "prd_ram")
    private val inv7 = listOf("inv_barn", "eq_scale", "inv_fence", "inv_water", "inv_shearing", "inv_handling", "inv_solar")
    private val sz7 = listOf("sz_10", "sz_30", "sz_50", "sz_100", "sz_200", "sz_500", "sz_1000")
    private val doc7 = listOf("doc_invoice", "doc_receipt", "doc_contract", "doc_health", "doc_movement", "doc_subsidy", "doc_tax")
    private val budgetKg = mapOf("pastoral" to 0.8, "agropastoral" to 1.1, "intensive" to 1.5, "feedlot" to 1.8)

    val families: List<TipFamily> = listOf(
        fam("econ_margin_calc", ECONOMY, "th_economics", ESSENTIAL, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "a" to AGES7) { p -> p + ("pc" to "20") }),
        fam("econ_feed_share", ECONOMY, "th_economics", ESSENTIAL, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "a" to AGES7) { p -> p + ("pc" to costBase.getValue(p["sy"]!!).toString()) }),
        fam("econ_fcr_cost", ECONOMY, "th_economics", RECOMMENDED, S.NRC, S.FAO,
            grid("br" to BREEDS7, "sy" to SYSTEMS4) { p -> p + ("fcr" to n(fcrBase.getValue(p["br"]!!) * fcrMult.getValue(p["sy"]!!))) }),
        fam("econ_break_even", ECONOMY, "th_economics", ESSENTIAL, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "br" to BREEDS7)),
        fam("econ_cost_per_kg_gain", ECONOMY, "th_economics", RECOMMENDED, S.FAO, S.NRC,
            grid("sy" to SYSTEMS4, "br" to BREEDS7) { p -> p + ("fcr" to n(fcrBase.getValue(p["br"]!!) * fcrMult.getValue(p["sy"]!!))) }),
        fam("econ_revenue_per_ewe", ECONOMY, "th_economics", RECOMMENDED, S.FAO, S.INRA,
            grid("br" to BREEDS7, "sy" to SYSTEMS4) { p -> p + ("n" to "1.3") }),
        fam("econ_lamb_price_season", ECONOMY, "th_economics", RECOMMENDED, S.FAO, S.INRA,
            grid("s" to SEASONS4, "br" to BREEDS7) { p -> p + ("idx" to priceIdx.getValue(p["s"]!!).toString()) }),
        fam("econ_wool_value", ECONOMY, "th_wool", RECOMMENDED, S.FAO, S.INRA,
            grid("wg" to wg4, "br" to BREEDS7) { p -> p + ("idx" to wgIdx.getValue(p["wg"]!!).toString()) }),
        fam("econ_milk_value", ECONOMY, "th_milk", RECOMMENDED, S.FAO, S.INRA,
            grid("ma" to listOf("ma1", "ma2", "ma3", "ma4", "ma5", "ma6", "ma7"), "sy" to SYSTEMS4) { p -> p + ("l" to n(milkBase.getValue(p["ma"]!!))) }),
        fam("econ_vet_cost_watch", ECONOMY, "th_economics", RECOMMENDED, S.FAO, S.PUGH,
            grid("sy" to SYSTEMS4, "a" to AGES7) { p -> p + ("pc" to "8") }),
        fam("econ_mortality_cost", ECONOMY, "th_economics", ESSENTIAL, S.FAO, S.SARGISON,
            grid("a" to AGES7, "sy" to SYSTEMS4) { p -> p + ("pc" to "100") }),
        fam("econ_culling_economics", MANAGEMENT, "th_culling", RECOMMENDED, S.SARGISON, S.FAO,
            grid("r" to listOf("teeth", "udder", "feet", "fertility"), "a" to AGES7)),
        fam("econ_replacement_cost", ECONOMY, "th_selection", RECOMMENDED, S.SARGISON, S.INRA,
            grid("br" to BREEDS7, "sy" to SYSTEMS4) { p -> p + ("pc" to "65") }),
        fam("econ_flushing_roi", REPRODUCTION, "th_mating", RECOMMENDED, S.INRA, S.FAO,
            grid("bc" to BCS4, "br" to BREEDS7) { p -> p + ("pc" to flushGain.getValue(p["bc"]!!).toString()) }),
        fam("econ_feed_budget_season", NUTRITION, "th_feeding", ESSENTIAL, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "w" to WEEKS7) { p -> p + ("kg" to n(budgetKg.getValue(p["sy"]!!))) }),
        fam("econ_stock_valuation", ECONOMY, "th_records", RECOMMENDED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "a" to AGES7)),
        fam("econ_cash_flow_timing", ECONOMY, "th_economics", ESSENTIAL, S.FAO, S.INRA,
            grid("s" to SEASONS4, "cf" to cf7)),
        fam("econ_partner_terms", ECONOMY, "th_records", RECOMMENDED, S.FAO, S.SARGISON,
            grid("pt" to pt4, "w" to WEEKS7) { p -> p + ("d" to "30") }),
        fam("econ_currency_consistency", DATA, "th_records", ESSENTIAL, S.FAO, S.INRA,
            grid("cur" to cur4, "w" to WEEKS7)),
        fam("econ_price_record", DATA, "th_records", ESSENTIAL, S.FAO, S.INRA,
            grid("prd" to prd7, "sy" to SYSTEMS4)),
        fam("econ_investment_payback", ECONOMY, "th_economics", ADVANCED, S.FAO, S.INRA,
            grid("inv" to inv7, "sy" to SYSTEMS4) { p -> p + ("y" to "5") }),
        fam("econ_scale_economy", ECONOMY, "th_economics", ADVANCED, S.FAO, S.INRA,
            grid("sy" to SYSTEMS4, "sz" to sz7)),
        fam("econ_risk_buffer", ECONOMY, "th_economics", RECOMMENDED, S.FAO, S.SARGISON,
            grid("sy" to SYSTEMS4, "w" to WEEKS7) { p -> p + ("mo" to "3") }),
        fam("econ_subsidy_check", ECONOMY, "th_records", ADVANCED, S.FAO, S.INRA,
            grid("doc" to doc7, "sy" to SYSTEMS4)),
        fam("econ_benchmark_caution", ECONOMY, "th_economics", ADVANCED, S.INRA, S.FAO,
            grid("br" to BREEDS7, "sy" to SYSTEMS4)),
    )
}