package com.ovigest.core.decision

/**
 * Identifiants STABLES de références. Les 8 premiers correspondent exactement aux id de
 * com.ovigest.core.advice.AdviceSources (catalogue existant réutilisé, aucune duplication
 * de citation). Les 4 derniers sont résolus côté feature (DecisionLabels) :
 * revue à comité de lecture + institutions internationales demandées au cahier des charges.
 */
object DecisionSourceIds {
    const val NRC = "nrc2007"
    const val INRA = "inra2018"
    const val MERCK = "merck"
    const val FAO = "fao"
    const val FAWC = "fawc"
    const val WOAH = "woah"
    const val PUGH = "pugh"
    const val SARGISON = "sargison"
    const val SAFARI = "safari2005"
    const val ILRI = "ilri"
    const val WAGENINGEN = "wur"
    const val MASSEY = "massey"
}