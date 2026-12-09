---
type: knowledge
lang: fr
scope: genetics
---

# Dictionary

| key | text |
| --- | --- |
| pd_g1 | 1 génération |
| pd_g2 | 2 générations |
| pd_g3 | 3 générations |
| pd_g4 | 4 générations |
| cb_terminal | terminal |
| cb_maternal | maternel |
| cb_rotational | rotatif |
| cb_backcross | rétrocroisement |
| pr_sire | père |
| pr_dam | mère |
| pr_birth | date de naissance |
| pr_litter | type de portée |
| pr_id | identifiant unique |
| pr_perf | performances |
| pr_cull | motif de réforme |
| yr_y1 | 1 an |
| yr_y2 | 2 ans |
| yr_y3 | 3 ans |
| yr_y4 | 4 ans |
| yr_y5 | 5 ans |
| yr_y6 | 6 ans |
| yr_y7 | 7 ans |
| gd_entropion | entropion |
| gd_cryptorchid | cryptorchidie |
| gd_hernia | hernie |
| gd_jaw | anomalie mâchoire |
| gd_woolblind | laine sur les yeux |
| gd_foot | défaut d'aplomb |
| gd_udder | défaut de mamelle |
| ev_raw | brute |
| ev_corrected | corrigée |
| ev_ratio | en ratio |
| ev_index | en index |
| bp_pure | race pure |
| bp_f1 | F1 |
| bp_f2 | F2 |
| bp_backcross | rétrocroisé |
| cs_insitu | conservation in situ |
| cs_exsitu | conservation ex situ |
| cs_cryo | cryoconservation |
| cs_register | registre de race |
| gp_intensity | intensité de sélection |
| gp_accuracy | précision des mesures |
| gp_variation | variabilité génétique |
| gp_generation | intervalle de génération |

# Templates

## genetics.pedigree_depth

### title
Pedigree {pd} : {pc} %

### body
Pourquoi : sans ascendance connue, la consanguinité reste invisible.
Conduite : chez un {a}, {pd} couvre ≈ {pc} % de l'information de parenté ; enregistrez père et mère avant toute sélection.
Repères : 1 génération = 50 %, 2 = 75 %, 3 = 87 %, 4 = 94 % ; au-delà de 3 générations le gain devient marginal.
Réf. : INRA (2018) ; FAO.

## genetics.inbreeding_limit

### title
{ma} : F = {f} %

### body
Pourquoi : la consanguinité déprime fertilité, croissance et vitalité.
Conduite : accouplement {ma} en {sy} → F attendu ≈ {f} % ; refusez les accouplements à risque.
Repères : jusqu'à 6,25 % acceptable, 12,5 % modéré, au-delà élevé ; père-fille et pleins frères-sœurs = 25 %, à proscrire.
Réf. : INRA (2018) ; Pugh & Baird (2012).

## genetics.ram_selection_index

### title
Bélier {ra} : {tr}

### body
Pourquoi : un index constant vaut mieux qu'un jugement d'impression.
Conduite : notez {tr} chez le bélier {ra} avant achat ou lutte ; même grille pour tous les candidats.
Repères : pondérez selon l'objectif (viande, laine, prolificité) ; les défauts d'aplomb et de mamelle sont éliminatoires.
Réf. : Sargison (2008) ; INRA (2018).

## genetics.ewe_culling_genetic

### title
Réforme {r} chez {a}

### body
Pourquoi : certains défauts se transmettent ; garder les filles perpétue le problème.
Conduite : critère {r} chez un {a} : réforme planifiée, et ne gardez pas ses filles en renouvellement.
Repères : décidez sur données enregistrées (dentition, mamelle, aplombs, fertilité), jamais sur l'impression du jour.
Réf. : Sargison (2008) ; FAO.

## genetics.prolificacy_selection

### title
{br} : {r} agneau(x)

### body
Pourquoi : la prolificité est peu héritable mais se gagne durablement.
Conduite : race {br}, {pa} → moyenne ≈ {r} ; sélectionnez les filles de mères prolifiques et bonnes éleveuses.
Repères : D'man ≈ 2,4 mais agneaux légers ; toute hausse de prolificité exige colostrum, abri et surveillance renforcés.
Réf. : INRA (2018) ; FAO.

## genetics.crossbreeding_heterosis

### title
Croisement {cb} : +{pc} %

### body
Pourquoi : l'hétérosis améliore vitalité et croissance sans modifier les races parentales.
Conduite : schéma {cb} sur {br} → gain attendu ≈ +{pc} % ; planifiez le renouvellement à l'avance.
Repères : terminal = tous les croisés vendus ; maternel = garder les F1 ; un croisement improvisé détruit la cohérence du lot.
Réf. : INRA (2018) ; FAO.

## genetics.breed_adaptation

### title
{br} en climat {cl}

### body
Pourquoi : une race mal adaptée coûte en alimentation et en sanitaire.
Conduite : {br} en climat {cl} : vérifiez tolérance thermique, rusticité et calendrier fourrager avant introduction.
Repères : Barbarine et Ouled Djellal supportent l'aride ; les races laitières européennes exigent eau, ombre et ration stable.
Réf. : FAO ; INRA (2018).

## genetics.gestation_breed

### title
Gestation {br} : {d} j

### body
Pourquoi : la durée de race fiabilise les dates prévisionnelles d'agnelage.
Conduite : {br}, portée {li} → ≈ {d} j ; notez la date dès la saillie.
Repères : 147–151 j selon race ; les portées multiples raccourcissent de 1 à 3 j ; ajustez la valeur dans les réglages.
Réf. : INRA (2018) ; Pugh & Baird (2012).

## genetics.dystocia_sire

### title
Bélier {ra} : agneaux {kg} kg

### body
Pourquoi : un bélier à agneaux lourds provoque des dystocies sur les jeunes brebis.
Conduite : race {br}, bélier {ra} → poids naissance moyen ≈ {kg} kg ; sur agnelles, choisissez la facilité d'agnelage.
Repères : au-delà de 4,5 kg le risque augmente nettement ; réservez le croisement terminal aux brebis adultes.
Réf. : Pugh & Baird (2012) ; Sargison (2008).

## genetics.pedigree_recording

### title
Registre : {pr}

### body
Pourquoi : un calcul de consanguinité ne vaut que ce que vaut le pedigree.
Conduite : champ {pr} obligatoire en {sy} ; enregistrez à la naissance, pas de mémoire.
Repères : père, mère, date, type de portée et identifiant unique sont le socle ; un parent inconnu rend le coefficient non calculable.
Réf. : FAO ; WOAH.

## genetics.unique_id_genetic

### title
Identifiant unique : {a}

### body
Pourquoi : deux animaux confondus faussent toute la généalogie.
Conduite : chaque {a} porte un identifiant unique et permanent en {sy}, posé avant toute saillie.
Repères : boucle lisible plus code interne ; ne réutilisez jamais un numéro retiré, même après vente ou décès.
Réf. : WOAH ; FAO.

## genetics.ram_rotation_gen

### title
Rotation : {yr}

### body
Pourquoi : garder le même bélier trop longtemps fait monter la consanguinité.
Conduite : en {sy}, changez de lignée au plus tard à {yr} (repère ≈ {y} ans) ; identifiez les filles.
Repères : au-delà de 2 ans le bélier saillit ses propres filles ; rotation entre élevages ou achat de sang neuf.
Réf. : Sargison (2008) ; INRA (2018).

## genetics.daughter_performance

### title
Filles : {tr}

### body
Pourquoi : c'est la descendance qui juge le bélier, pas son apparence.
Conduite : évaluez {tr} sur les filles à {pa} ; comparez à lot et saison identiques.
Repères : au moins 5–10 filles pour conclure ; un excellent bélier sur deux filles n'est pas démontré.
Réf. : INRA (2018) ; Sargison (2008).

## genetics.fertility_heritability

### title
Héritabilité {tr} : {pc} %

### body
Pourquoi : sélectionner un caractère peu héritable progresse très lentement.
Conduite : {tr} en {sy}, héritabilité ≈ {pc} % ; agissez d'abord sur environnement, note d'état et sanitaire.
Repères : la fertilité répond plus à l'alimentation qu'à la génétique ; croissance et laine progressent bien plus vite.
Réf. : INRA (2018) ; FAO.

## genetics.scrotal_selection

### title
Scrotum {ra} : ≥ {cm} cm

### body
Pourquoi : la circonférence scrotale est le meilleur indicateur simple de fertilité mâle.
Conduite : bélier {ra} de race {br} → ≥ {cm} cm à l'examen pré-lutte.
Repères : mesurez au plus large, deux testicules fermes et symétriques ; corrélée à la puberté précoce des filles.
Réf. : Pugh & Baird (2012) ; Sargison (2008).

## genetics.ewe_lamb_breeding

### title
Agnelle {br} : {pc} % PV adulte

### body
Pourquoi : mettre une agnelle trop légère en lutte provoque dystocie et carrière compromise.
Conduite : {br}, NEC {bc} → lutte à ≈ {pc} % du poids adulte (ordre de grandeur 7–9 mois).
Repères : note d'état au moins 3 ; sous le seuil, reportez d'un cycle plutôt que de risquer la brebis.
Réf. : Sargison (2008) ; INRA (2018).

## genetics.genetic_defects

### title
Défaut {gd} chez {a}

### body
Pourquoi : les défauts héréditaires se diffusent vite par un bélier populaire.
Conduite : écartez de la reproduction tout porteur de {gd} chez un {a} ; notez le défaut et les apparentés.
Repères : entropion, cryptorchidie, hernie et anomalies de mâchoire sont éliminatoires ; ne vendez jamais un porteur comme reproducteur.
Réf. : Pugh & Baird (2012) ; Merck Veterinary Manual.

## genetics.breeding_values

### title
Valeur {ev} : {tr}

### body
Pourquoi : une valeur brute mélange l'effet du milieu et celui de la génétique.
Conduite : pour {tr}, utilisez la donnée {ev} (âge, portée et lot corrigés) ; comparez des animaux comparables.
Repères : un index n'a de sens qu'avec un effectif de référence et une mesure fiable ; sinon restez sur des critères simples.
Réf. : INRA (2018) ; FAO.

## genetics.ram_ratio_gen

### title
{g} : {nr} bélier(s)

### body
Pourquoi : un bélier surchargé laisse des brebis vides et étale les agnelages.
Conduite : bélier {ra} pour {g} → {nr} bélier(s) ; ratio usuel 1 pour 30–40 brebis adultes.
Repères : 1 pour 15 sur agnelles, 1 pour 25 sur antenaires ; surveillez l'état du bélier en cours de lutte.
Réf. : Pugh & Baird (2012) ; Sargison (2008).

## genetics.avoid_sire_daughter

### title
{ma} : {f} % sur {ge}

### body
Pourquoi : la consanguinité se cumule de génération en génération.
Conduite : évitez {ma} : ≈ {f} % de consanguinité attendue, cumulée sur {ge}.
Repères : identifiez les filles, tournez les béliers tous les 2 ans, échangez du sang neuf entre élevages.
Réf. : Sargison (2008) ; INRA (2018).

## genetics.breed_purity

### title
{br} : statut {bp}

### body
Pourquoi : confondre croisé et race pure détruit la valeur de renouvellement.
Conduite : {br}, statut {bp} : les croisés ne se gardent pas comme race pure ; tracez le schéma.
Repères : F1 = hétérosis maximale ; F2 et rétrocroisement la perdent en partie ; vendez les croisés terminaux.
Réf. : FAO ; INRA (2018).

## genetics.conservation_local

### title
{br} : {cs}

### body
Pourquoi : les races locales portent l'adaptation au climat et aux parcours du Maghreb.
Conduite : {br} conservée par {cs} : registre, effectif reproducteur suffisant, rotation des lignées.
Repères : évitez moins de 25 femelles et 2 mâles non apparentés ; la diversité génétique est un capital d'élevage.
Réf. : FAO ; WOAH.

## genetics.mating_plan

### title
Plan {sy} : {tr}

### body
Pourquoi : sans plan écrit, les accouplements se font par hasard.
Conduite : en {sy}, écrivez le plan avant la lutte : objectif {tr}, béliers, lots, dates et durée.
Repères : deux cycles maximum (environ 42 j), lots homogènes, béliers examinés 6 semaines avant.
Réf. : Sargison (2008) ; INRA (2018).

## genetics.genetic_progress

### title
Progrès : {gp}

### body
Pourquoi : le progrès génétique se calcule, il ne se décrète pas.
Conduite : pour {tr}, le progrès dépend de {gp} : intensité, précision, variabilité, intervalle de génération.
Repères : raccourcir l'intervalle de génération accélère le progrès mais réduit la précision ; mesurez avant de sélectionner.
Réf. : INRA (2018) ; FAO.

## genetics.buy_ram_check

### title
Achat {o} : {ch}

### body
Pourquoi : un bélier acheté introduit à la fois de la génétique et des maladies.
Conduite : origine {o}, contrôlez {ch} et le pedigree avant achat ; quarantaine 21–40 j et examen de fertilité à l'arrivée.
Repères : deux testicules fermes, aplombs nets, dentition conforme à l'âge ; refusez un vendeur sans traçabilité.
Réf. : Sargison (2008) ; Pugh & Baird (2012).
