---
type: knowledge
lang: fr
scope: dashboard
---

# Dictionary

| key | text |
| --- | --- |
| th_kpi | Indicateurs & décision |
| th_economics | Économie |
| th_gmq | GMQ & pesées |
| th_withdrawal | Délais d'attente |
| th_vaccination | Vaccination |
| th_milk | Lait & traite |
| th_wool | Laine & tonte |
| wd_abx | antibiotique |
| wd_nsaid | anti-inflammatoire |
| wd_anthelm | vermifuge |
| wd_coccidio | anticoccidien |
| vc_entero | entérotoxémie |
| vc_pasteurella | pasteurellose |
| vc_clostridial | clostridioses |
| vc_ppr | PPR |
| rec_birth | naissance |
| rec_mating | saillie |
| rec_weighing | pesée |
| rec_treatment | traitement |
| rec_sale | vente |
| rec_death | mortalité |
| rec_movement | mouvement |
| al_health | santé |
| al_repro | reproduction |
| al_feed | alimentation |
| al_stock | stock |
| al_general | général |
| al_withdrawal | délai d'attente |
| al_quarantine | quarantaine |
| task_feed | alimentation |
| task_water | abreuvement |
| task_vaccine | vaccination |
| task_deworm | vermifugation |
| task_shear | tonte |
| task_lambing | agnelage |
| task_mating | lutte |

# Templates

## dashboard.kpi_alive_count

### title
Effectif : réconcilier ({sy})

### body
Pourquoi : un écart entre l'effectif affiché et le comptage réel cache toujours un événement non saisi.
Conduite : en {sy}, repère {w}, comptez physiquement puis rapprochez ; toute différence = décès, vente ou mouvement à enregistrer le jour même.
Repères : inventaire mensuel en pastoral, hebdomadaire en atelier ; ne corrigez jamais le chiffre affiché, corrigez l'enregistrement manquant.
Réf. : FAO ; Sargison (2008).

## dashboard.kpi_mortality_target

### title
Mortalité {a} : < {pc} %

### body
Pourquoi : la mortalité est le premier signal sanitaire ; un seuil dépassé coûte plus que tous les traitements.
Conduite : {a} en {sy}, cible < {pc} % ; au-delà, ouvrez chaque cas et cherchez la cause dominante.
Repères : environ 5 % toléré en néonatal, 2 % après sevrage ; trois décès du même motif = alerte vétérinaire.
Réf. : FAO ; Pugh & Baird (2012).

## dashboard.kpi_fertility_target

### title
Fertilité : cible {pc} %

### body
Pourquoi : la fertilité pilote le nombre d'agneaux vendus, premier levier de revenu.
Conduite : en {sy}, race {br}, visez {pc} % de brebis mises bas sur les brebis mises en lutte.
Repères : sous la cible, contrôlez dans l'ordre note d'état (2,5–3,5), examen du bélier, durée de lutte (2 cycles) ; le dénominateur est les brebis exposées, jamais l'effectif total.
Réf. : Sargison (2008) ; INRA (2018).

## dashboard.kpi_prolificacy_read

### title
Prolificité {br} : {pa}

### body
Pourquoi : la moyenne globale masque les écarts entre portées ; les primipares la tirent vers le bas.
Conduite : race {br}, lisez la valeur pour {pa} ; dénominateur = brebis mises bas.
Repères : D'man ≈ 2,4 ; Barbarine ≈ 1,25 ; une prolificité élevée n'est rentable que si la survie néonatale suit.
Réf. : INRA (2018) ; FAO.

## dashboard.kpi_neonatal_read

### title
Néonatal 0–7 j : < {pc} %

### body
Pourquoi : les sept premiers jours concentrent l'essentiel des pertes ; colostrum et chaleur s'y jugent.
Conduite : portée {li}, au {d}, suivez la fenêtre 0–7 jours ; au-delà de {pc} %, auditez colostrum dans les 2 h, séchage et abri.
Repères : dénominateur = agneaux nés vivants de la période, jamais les mort-nés ; une portée multiple double la surveillance.
Réf. : FAO ; Pugh & Baird (2012).

## dashboard.kpi_adg_alert

### title
Alerte GMQ < {g} kg/j

### body
Pourquoi : un GMQ sous 80 % de la cible révèle un problème avant toute perte visible.
Conduite : race {br} en {sy}, seuil d'alerte ≈ {g} kg/j ; pesez à heure fixe, avant le repas.
Repères : vérifiez dans l'ordre énergie ingérée, parasites (OPG), densité et boiteries ; la génétique s'examine en dernier.
Réf. : NRC (2007) ; INRA (2018).

## dashboard.kpi_feed_cost_watch

### title
Aliment ≈ {pc} % du coût

### body
Pourquoi : l'aliment domine le coût ; quelques points de dérive effacent la marge.
Conduite : en {sy} pour un {a}, repère ≈ {pc} % des dépenses ; suivez le ratio chaque mois.
Repères : au-delà de 75 %, agissez sur l'indice de consommation, le gaspillage d'auge et l'achat groupé hors saison.
Réf. : FAO ; INRA (2018).

## dashboard.kpi_margin_read

### title
Marge cible ≥ {pc} %

### body
Pourquoi : la marge mesure la viabilité, pas le volume d'affaires.
Conduite : en {sy} pour un {a}, visez ≥ {pc} % ; recettes moins TOUTES les charges, main-d'œuvre familiale incluse.
Repères : une marge négative est un signal, pas une fatalité : agissez sur le poste le plus lourd ; sans recettes, le pourcentage reste « — ».
Réf. : FAO ; INRA (2018).

## dashboard.kpi_withdrawal_watch

### title
Attente {wd} : {d}

### body
Pourquoi : vendre ou traire pendant un délai d'attente expose à un refus sanitaire et à un risque consommateur.
Conduite : classe {wd}, au {d}, surveillez les délais actifs ; aucune vente ni livraison avant la date de fin.
Repères : la date se compte depuis la DERNIÈRE administration ; plusieurs produits = retenir le plus long ; la notice prime.
Réf. : WOAH ; Merck Veterinary Manual.

## dashboard.kpi_stock_alert

### title
Stock : seuil {d} j

### body
Pourquoi : une rupture d'aliment casse l'ingestion et le rumen, même sur 48 h.
Conduite : en {sy}, repère {w}, maintenez ≥ {d} jours de couverture ; le tableau de bord signale les stocks bas.
Repères : couverture = quantité divisée par la consommation observée ; sans distribution enregistrée, aucune prévision n'est possible.
Réf. : FAO ; Sargison (2008).

## dashboard.kpi_vaccine_due

### title
Rappel {vc} : {w}

### body
Pourquoi : un rappel manqué ouvre un trou de protection dans le lot.
Conduite : vaccin {vc}, repère {w} : les rappels à venir s'affichent ; planifiez l'injection dès l'apparition.
Repères : chaîne du froid 2–8 °C, notez lot et date ; en foyer, le rapprochement des rappels se décide avec le vétérinaire.
Réf. : Pugh & Baird (2012) ; WOAH.

## dashboard.kpi_quarantine_watch

### title
Quarantaine {o} : {d}

### body
Pourquoi : libérer trop tôt annule l'intérêt de la quarantaine.
Conduite : origine {o}, au {d}, suivez les quarantaines actives ; libération après la période prévue ET un examen normal.
Repères : 21 j en local, 28 j marché, 40 j import ; matériel dédié, circulation du sain vers le quarantenaire.
Réf. : WOAH ; Pugh & Baird (2012).

## dashboard.kpi_lambing_window

### title
Agnelage {br} : {li}

### body
Pourquoi : préparer avant la fenêtre d'agnelage divise la mortalité néonatale.
Conduite : race {br}, portée {li} : la date prévisionnelle guide la surveillance ; cases, colostrum et tours de garde prêts deux semaines avant.
Repères : gestation ≈ 150 j (147–151 selon race et portée) ; une date issue d'une saillie reste estimée tant qu'un diagnostic ne l'a pas confirmée.
Réf. : INRA (2018) ; Pugh & Baird (2012).

## dashboard.kpi_heat_check

### title
Chaleurs : cycle {d} j

### body
Pourquoi : sans détection, la lutte s'étale et les agnelages se dispersent.
Conduite : race {br} en {s}, cycle ≈ {d} j (14–19) ; deux observations quotidiennes, harnais marqueur sur le bélier.
Repères : un retour 18–24 j après saillie est un suspect d'échec, pas un diagnostic ; confirmez par échographie.
Réf. : Pugh & Baird (2012) ; INRA (2018).

## dashboard.kpi_bcs_drift

### title
NEC {bc} au stade {st}

### body
Pourquoi : la note d'état anticipe les troubles métaboliques et reproductifs.
Conduite : NEC {bc} au stade {st} : palpez les lombes chaque mois et ajustez l'énergie par paliers.
Repères : cible 3–3,5 avant lutte et en fin de gestation, 2,5–3 au sevrage ; sous 2,5 = alerte, au-dessus de 3,5 = pas de flushing.
Réf. : INRA (2018) ; Sargison (2008).

## dashboard.kpi_water_check

### title
Eau : {l} L/j

### body
Pourquoi : l'eau conditionne ingestion, lait et croissance ; c'est le nutriment le plus oublié.
Conduite : {c} en {s}, besoin ≈ {l} L/j ; contrôlez débit et propreté quotidiennement.
Repères : été maghrébin × 1,5 ; abreuvoir à 30–35 cm pour les agneaux, 50–55 cm pour les adultes.
Réf. : NRC (2007) ; Merck Veterinary Manual.

## dashboard.kpi_lameness_watch

### title
Boiterie < {pc} %

### body
Pourquoi : la boiterie fait chuter l'ingestion et se propage ; un bélier boiteux ne saillit plus.
Conduite : {a} en {s}, prévalence cible < {pc} % ; notez le score à chaque manipulation.
Repères : parage dès le score 1, recherche de piétin au score 2 ; pédiluve au zinc 10 % en zone humide.
Réf. : Sargison (2008) ; FAWC.

## dashboard.kpi_mastitis_watch

### title
Mammite < {pc} %

### body
Pourquoi : une mammite négligée perd la moitié du pis et affame l'agneau en quelques heures.
Conduite : portée {li}, au {d}, prévalence cible < {pc} % ; palpez après chaque agnelage.
Repères : chaleur, induration, asymétrie = avis vétérinaire le jour même ; lait écarté et délai d'attente respecté.
Réf. : Pugh & Baird (2012) ; Merck Veterinary Manual.

## dashboard.kpi_parasite_watch

### title
OPG seuil {epg}

### body
Pourquoi : le parasitisme vole du GMQ sans signe spectaculaire.
Conduite : {a} en {s}, seuil indicatif {epg} œufs/g ; coprologie sur 5–10 animaux du lot.
Repères : traitez les animaux cibles (FAMACHA 4–5, note d'état basse), pas le lot entier ; le refugia ralentit la résistance.
Réf. : Sargison (2008) ; Merck Veterinary Manual.

## dashboard.kpi_milk_trend

### title
Lait : {l} L/j

### body
Pourquoi : la courbe de lactation pilote l'alimentation et le sevrage.
Conduite : {ma} en {sy}, repère ≈ {l} L/j (races à viande) ; enregistrez chaque traite.
Repères : pic vers 2–3 semaines puis baisse régulière ; une chute brutale = mammite, alimentation ou stress. Une race laitière dépasse ces repères.
Réf. : INRA (2018) ; FAO.

## dashboard.kpi_wool_trend

### title
Toison {br} : {kg} kg

### body
Pourquoi : le poids de toison fonde le prix et la sélection.
Conduite : race {br} en {sy}, repère ≈ {kg} kg ; pesez chaque toison à la tonte.
Repères : races locales 1–2 kg, Mérinos jusqu'à 3,5 kg ; triez par finesse et propreté avant la vente.
Réf. : FAO ; INRA (2018).

## dashboard.kpi_data_freshness

### title
Donnée {rec} : ≤ {d} j

### body
Pourquoi : une donnée périmée fausse tous les indicateurs du tableau de bord.
Conduite : en {sy}, un enregistrement {rec} doit dater de ≤ {d} j ; saisissez le jour même.
Repères : une pesée reste valable environ 14 j, un acte sanitaire se note le jour même ; un champ vide reste vide, jamais estimé en silence.
Réf. : FAO ; Sargison (2008).

## dashboard.kpi_alert_triage

### title
Alerte {al} : ≤ {h} h

### body
Pourquoi : toutes les alertes ne se valent pas ; traiter dans le désordre coûte des animaux.
Conduite : alerte {al} en {sy}, délai de traitement ≤ {h} h.
Repères : santé et délais d'attente d'abord (4 h), reproduction et aliment 24 h, stock 48 h, information 72 h.
Réf. : Sargison (2008) ; FAO.

## dashboard.kpi_season_planning

### title
{s} : planifier {task}

### body
Pourquoi : le pic de travail se prépare, il ne se subit pas.
Conduite : en {s}, planifiez {task} avant la pointe ; le tableau de bord agrège les tâches à venir.
Repères : été = eau et ombre ; automne = rappels et lutte ; hiver = agnelages ; printemps = tonte et sevrage.
Réf. : FAO ; Sargison (2008).

## dashboard.kpi_benchmark_compare

### title
Comparer {br} / {sy}

### body
Pourquoi : comparer un système pastoral à un atelier intensif conduit à de mauvaises décisions.
Conduite : race {br} en {sy}, comparez à des références DU MÊME système et de la même saison.
Repères : ajustez aussi l'âge, le sexe et la taille du lot ; un écart inexpliqué vient souvent du dénominateur.
Réf. : INRA (2018) ; FAO.
