---
type: knowledge
lang: en
scope: growth
---

# Dictionary

| key | text |
| --- | --- |
| th_gmq | ADG & weighing |
| th_economics | Economics |
| cal_zero | zero tare |
| cal_weight | known test weight |
| cal_level | level and stability |
| cal_platform | non-slip platform |
| cal_battery | battery and power |
| cal_clean | platform cleanliness |
| cal_record | logging the check |
| la_d7 | 7 days |
| la_d14 | 14 days |
| la_d21 | 21 days |
| la_d30 | 30 days |
| la_d45 | 45 days |
| la_d60 | 60 days |
| la_d75 | 75 days |
| st_starter | starter |
| st_grower | grower |
| st_finisher | finisher |
| st_replacer | milk replacer |
| fd_concentrate | concentrate stimulates papillae |
| fd_hay | fine hay maintains motility |
| fd_straw | straw alone does not develop the rumen |
| fd_silage | well-kept silage complements the ration |
| sf_feed | a feed change |
| sf_lot | a group change |
| sf_transport | transport |
| sf_vaccine | vaccination |
| uc_ammonium | ammonium chloride |
| uc_salt | free-access salt |
| uc_water | permanent water |
| uc_ratio | corrected Ca:P ratio |
| cu_sheep | sheep mineral ≤ 15 ppm Cu |
| cu_cattle | never cattle feed (toxic copper) |
| cu_pig | never pig feed |
| cu_poultry | never poultry feed |
| rg_low | deficient |
| rg_ok | adequate |
| rg_high | excessive |
| rg_unknown | unknown |
| ag_d30 | 30 days |
| ag_d60 | 60 days |
| ag_d90 | 90 days |
| ag_d120 | 120 days |
| ag_d150 | 150 days |
| ag_d180 | 180 days |
| ag_d240 | 240 days |

# Templates

## growth.adg_target

### title
Target ADG: {g} kg/d

### body
Why: ADG is the first indicator of health and profitability; a lag is paid for in weeks of delay to sale.
How: breed {br} in {sy}, aim for ≈ {g} kg/d (order of magnitude); weigh at fixed intervals, same hour, before feeding.
Benchmarks: below target, check energy intake, parasites and density before genetics; a negative ADG = immediate alert.
Example: Ouled Djellal lambs finishing for Eid → 250–300 g/d expected on barley + ad lib hay.
Ref.: NRC (2007); INRA (2018).

## growth.weigh_interval

### title
Weigh every {d} d

### body
Why: a single weighing says nothing; the series reveals a stall before it becomes costly.
How: a {a} in {sy} → about every {d} days; record date, weight and stage in the Growth module.
Benchmarks: two weighings minimum for an ADG; too short an interval = noise (gut fill), too long = late detection.
Example: weaned lot weighed on the 1st and 15th → ADG computed, laggards sorted into a catch-up group.
Ref.: Sargison (2008); FAO.

## growth.weigh_conditions

### title
Weighing: same conditions

### body
Why: gut content can shift weight by several kilos; comparing heterogeneous weighings manufactures false ADG.
How: a {c} in {s}, weigh at a fixed hour, before feed and water, same scale, same restraint.
Benchmarks: fill variation ≈ {pc} % of live weight; a larger raw gap must be verified before concluding.
Example: weighing after 6 h on dry range vs after watering → up to 2 kg difference on a 50 kg ewe.
Ref.: Sargison (2008); INRA (2018).

## growth.scale_calibration

### title
Scale: {cal}

### body
Why: a mis-set scale falsifies ADG, targets, sale prices and weight-based drug doses.
How: check {cal} in {sy} before each session; verify with a known test weight (20–50 kg) and log the deviation.
Benchmarks: deviation > 1 % → recalibrate or repair; clean, stable, non-slip platform, sufficient battery.
Example: market scale → check it in the morning with a certified weight before any transaction.
Ref.: FAO; Sargison (2008).

## growth.wean_curve

### title
Expected weaning: {kg} kg

### body
Why: weaning weight summarises dam milk and starter intake; it is the lamb's first career crossroads.
How: breed {br}, {li} litter → benchmark ≈ {kg} kg; compare with actual to judge the dam and creep feeding.
Benchmarks: multiples weigh 10–20 % less than singles; a larger gap signals milk or starter deficit.
Example: triplet D'man lamb → starter from 10–14 days to compensate the dam's limited milk.
Ref.: INRA (2018); NRC (2007).

## growth.creep_feeding

### title
Creep: {g} g/d

### body
Why: early starter develops rumen papillae and prepares a weaning without a growth crash.
How: at {la}, {li} litter, target ≈ {g} g/d (0 = dam milk only, do not force); selective creep feeder ewes cannot reach, clean water from 7 days.
Benchmarks: introduce around 10–14 days, refresh refusals daily, palatable 18 % CP feed.
Example: D'man triplets → creep essential: the dam's milk cannot cover three lambs.
Ref.: NRC (2007); INRA (2018).

## growth.starter_protein

### title
{st}: {cp} % CP

### body
Why: protein limits muscle growth and young immunity; energy alone is not enough.
How: {st} feed for a {a} → ≈ {cp} % CP in DM; transition over 10–14 days at each change.
Benchmarks: starter 18 %, grower 16 %, finisher 14 %, milk replacer 24–26 %; beyond that, useless cost and nitrogen waste.
Example: finishing lambs on barley (11 % CP) → protein complement (bran, faba bean) to reach 14 %.
Ref.: NRC (2007); INRA (2018).

## growth.rumen_development

### title
Rumen: role of {fd}

### body
Why: the lamb is born with a non-functional rumen; its maturation conditions weaning and the whole productive life.
How: in the {a}, {fd}; offer concentrate and water from 7 days, clean fine hay as complement.
Benchmarks: volatile fatty acids (butyrate) from concentrate stimulate papillae; straw alone is not enough.
Example: wean at 60–90 days only if the lamb has eaten ≥ 200 g/d starter for 2 weeks.
Ref.: NRC (2007); INRA (2018).

## growth.water_lambs

### title
Water: {l} L/d

### body
Why: without water there is no starter intake and no rumen development; dehydration kills fast in hot climates.
How: a {a} in {s} → ≈ {l} L/d of clean water (order of magnitude); low drinker (30–35 cm), cleaned, shaded.
Benchmarks: water from 7 days; in Maghreb summer, needs × 1.5; check flow and cleanliness daily.
Example: weaned lambs in August → permanent cool water: concentrate intake drops if water warms.
Ref.: NRC (2007); Merck Veterinary Manual.

## growth.weaning_stress

### title
Weaning: avoid {sf}

### body
Why: weaning stacks nutritional, social and immune stress; each extra stress opens the door to disease.
How: at {d} around weaning, do not combine {sf}; keep the same feed for 2 weeks, stable groups, gentle handling.
Benchmarks: one change at a time; watch ADG and cough/diarrhoea for 7–10 days after.
Example: weaning, transport and vaccination on the same day → ADG crash and pneumonia almost guaranteed.
Ref.: Sargison (2008); FAWC.

## growth.weaning_criteria

### title
Wean at {g} g/d feed

### body
Why: weaning on age alone exposes to growth lag; it is real starter intake that validates weaning.
How: breed {br} in {sy} → wean when the lamb eats ≥ {g} g/d concentrate for 1–2 weeks and weighs 2.5–3 × birth weight.
Benchmarks: indicative age 60–90 days by system; functional rumen = starter + water + hay.
Example: 45-day Barbarine lamb at 80 g/d → wait: weaning now means 2 weeks of lag.
Ref.: INRA (2018); NRC (2007).

## growth.fcr_target

### title
Expected FCR: {fcr}

### body
Why: feed conversion ratio (kg DM/kg gain) is the first cost item in fattening; each point weighs on margin.
How: {sy}, breed {br} → benchmark ≈ {fcr}; above it, check energy density, waste, parasites and lameness.
Benchmarks: FCR 4–6 in intensive finishing; well-run feedlot < 5; weigh feed offered and refusals.
Example: ad lib barley without fibre → acidosis, degraded FCR: add hay and split meals.
Ref.: NRC (2007); FAO.

## growth.feed_cost_share

### title
Feed: {pc} % of cost

### body
Why: feed dominates production cost; it is the number-one margin lever, ahead of genetics and health.
How: in {sy} for a {a}, benchmark ≈ {pc} % of expenses; track this ratio monthly in the Economics module.
Benchmarks: above 75 %, renegotiate purchase, cut waste (feeder, height, particle size) and check FCR.
Example: Eid finishing on imported barley → grouped off-season purchase and local by-products (olive cake, bran) to cut the bill.
Ref.: FAO; INRA (2018).

## growth.acidosis_prevention

### title
Transition {d}: +{pc} %

### body
Why: the rumen adapts in 2–3 weeks; abrupt concentrate crashes pH → acidosis, laminitis, death.
How: at {d} of transition in {sy}, raise concentrate by only {pc} %/day; long fibre ad lib, permanent water.
Benchmarks: rumen pH < 5.5 = subacute acidosis; refusal, grey diarrhoea, lameness → stop the increase, bicarbonate on veterinary advice.
Example: market lambs put on pure barley on arrival → deaths within 48–72 h; a 14-day transition is mandatory.
Ref.: NRC (2007); Pugh & Baird (2012).

## growth.fiber_minimum

### title
Minimum NDF: {ndf} %

### body
Why: fibre maintains rumination, pH and foot health; too little NDF = acidosis and laminitis even with good ADG.
How: {c} in {sy} → keep ≥ {ndf} % NDF in DM; hay or long straw always available, split concentrate.
Benchmarks: too-fine grinding (< 2–3 mm) does not count as effective fibre; sorted refusals = unbalanced ration signal.
Example: feedlot at 80 % fine-cracked barley → add 15–20 % long-chopped hay to save the rumen.
Ref.: NRC (2007); INRA (2018).

## growth.ca_p_ratio

### title
Ca:P: aim 1.5–2

### body
Why: an inverted Ca:P ratio (too much phosphorus) builds urinary calculi in males and weakens the skeleton.
How: current ratio {r} for {c} → target 1.5–2:1; correct with calcium (carbonate) if < 1.5, especially on P-rich barley/bran rations.
Benchmarks: acceptable range 1.2–2.5; above 2.5, check inputs; permanent water and salt.
Example: male lambs on barley + bran (Ca:P ≈ 0.3) → calcium carbonate 1–2 % of ration, veterinary advice.
Ref.: NRC (2007); Merck Veterinary Manual.

## growth.urolithiasis

### title
Calculi: {uc}

### body
Why: urinary calculi block the urethra of fattened males; painful, often fatal and largely preventable.
How: measure {uc} in a {a}; ammonium chloride ≈ {pc} % of DM, Ca:P ≥ 1.5, permanent clean water, free-access salt.
Benchmarks: straining, blood drops, tense belly = veterinary emergency; very early castration and fine concentrate raise risk.
Example: male lamb feedlot on barley → preventive NH4Cl and warmed water in winter to sustain drinking.
Ref.: Pugh & Baird (2012); Merck Veterinary Manual.

## growth.copper_safety

### title
Copper: {cu}

### body
Why: sheep accumulate copper in the liver; excess triggers a fatal haemolytic crisis, sometimes weeks after the mistake.
How: for {c}, {cu}; use ONLY sheep feeds and minerals (≤ 15 ppm Cu).
Benchmarks: requirement ≈ 5–10 mg/kg DM; toxicity possible above 25 mg/kg DM by breed and duration; jaundice, port-wine urine = emergency.
Example: cattle mineral as a stopgap on lambs → delayed poisoning: never another species' feed.
Ref.: NRC (2007); Merck Veterinary Manual.

## growth.selenium_vite

### title
Selenium: {rg} area

### body
Why: Se and vitamin E protect muscle; deficiency causes white muscle disease and neonatal death, excess is toxic.
How: {rg} area, {a} → benchmark ≈ {mg} mg Se/kg DM; any supplementation on veterinary advice (blood/forage analysis).
Benchmarks: narrow margin: above ≈ 5 mg/kg DM, toxicity; stiffness, white lambs dying at 2–6 weeks = deficiency suspicion.
Example: semi-arid Maghreb ranges often deficient → Se/E injection at birth per veterinary protocol.
Ref.: NRC (2007); Pugh & Baird (2012).

## growth.coccidiosis

### title
Coccidiosis: {w} weeks

### body
Why: coccidia destroy the intestine of young group-housed lambs; dark diarrhoea, ADG lag and death follow.
How: a {a} in {sy} → vigilance ≈ {w} weeks after stress/lot entry; dry bedding, reduced density, raised drinkers (droppings).
Benchmarks: bloody or black diarrhoea = faecal test + prescription treatment (diclazuril, toltrazuril); no blind mass treatment.
Example: weaned lambs crowded in winter → 3 cases in 48 h: isolate, dry out, treat the group on veterinary advice.
Ref.: Pugh & Baird (2012); Merck Veterinary Manual.

## growth.parasite_growth

### title
Parasites: −{pc} % ADG

### body
Why: strongyles steal up to a fifth of ADG without spectacular signs; an invisible but massive loss.
How: a {a} in {s} → potential loss ≈ {pc} %; targeted faecal counts (5–10 animals), FAMACHA, selective treatment, no routine blanket deworming.
Benchmarks: keeping refugia slows resistance; thinness + pale eye = treat today.
Example: hoggets on irrigated range in summer → high EPG: treat the parasitised, leave the healthy in refugia.
Ref.: Sargison (2008); Merck Veterinary Manual.

## growth.compensatory_growth

### title
Catch-up: {w} weeks

### body
Why: after restriction (drought, poor range), rumen and liver are fragile; abrupt refeeding kills (acidosis, oedema).
How: BCS {bc}, breed {br} → catch-up window ≈ {w} weeks; raise energy in 5–10 %/day steps, long fibre first.
Benchmarks: compensatory ADG can exceed target for 2–4 weeks; watch oedema, diarrhoea, lameness.
Example: thin Barbarines after a dry summer → progressive barley + ad lib hay: catch-up before the Eid sale.
Ref.: INRA (2018); NRC (2007).

## growth.target_by_age

### title
Target {ag}: {kg} kg

### body
Why: a dated weight target turns ADG into steering: you know in advance whether the lot will be ready for the intended market.
How: breed {br} at {ag} → benchmark ≈ {kg} kg (indicative); adjust by sex, season and system in the Growth module.
Benchmarks: gap > 10 % at mid-course → correct ration/parasites now, not at the end.
Example: Ouled Djellal lamb at 90 days ≈ 19–20 kg → 120–150 days finishing for 40–45 kg at Eid.
Ref.: INRA (2018); FAO.

## growth.lot_homogeneity

### title
Uniform group: ±{pc} %

### body
Why: in a heterogeneous lot, dominants eat and small ones thin; mean ADG hides lambs in danger.
How: in {sy}, group {a} within ±{pc} % weight; sort at entry and each weighing, sufficient feeder (30–45 cm/head).
Benchmarks: tail of lot < 80 % of median weight = dedicated catch-up group, denser ration.
Example: 60 lambs from 18 to 32 kg → 3 weight groups: the 18 kg regain 200 g/d instead of 80.
Ref.: Sargison (2008); FAWC.

## growth.commercial_weight

### title
Finish: {kg} kg live

### body
Why: beyond market weight, gain becomes mostly fat: feed cost up, yield and price down.
How: breed {br} in {sy} → finish ≈ {kg} kg live, carcass yield ≈ {pc} %; plan the sale at the peak (Eid) with the dashboard pipeline.
Benchmarks: Barbarine 40–45 kg, Ouled Djellal 42–48 kg, D'man 30–35 kg; fat tail = yield to adjust.
Example: lamb at 43 kg in October → sell now rather than feed 30 days of fat before a slack market.
Ref.: FAO; INRA (2018).
