---
type: knowledge
lang: en
scope: genetics
---

# Dictionary

| key | text |
| --- | --- |
| pd_g1 | 1 generation |
| pd_g2 | 2 generations |
| pd_g3 | 3 generations |
| pd_g4 | 4 generations |
| cb_terminal | terminal |
| cb_maternal | maternal |
| cb_rotational | rotational |
| cb_backcross | backcross |
| pr_sire | sire |
| pr_dam | dam |
| pr_birth | birth date |
| pr_litter | litter type |
| pr_id | unique ID |
| pr_perf | performance |
| pr_cull | culling reason |
| yr_y1 | 1 year |
| yr_y2 | 2 years |
| yr_y3 | 3 years |
| yr_y4 | 4 years |
| yr_y5 | 5 years |
| yr_y6 | 6 years |
| yr_y7 | 7 years |
| gd_entropion | entropion |
| gd_cryptorchid | cryptorchidism |
| gd_hernia | hernia |
| gd_jaw | jaw anomaly |
| gd_woolblind | wool-blind |
| gd_foot | foot defect |
| gd_udder | udder defect |
| ev_raw | raw |
| ev_corrected | corrected |
| ev_ratio | ratio |
| ev_index | index |
| bp_pure | pure breed |
| bp_f1 | F1 |
| bp_f2 | F2 |
| bp_backcross | backcrossed |
| cs_insitu | in-situ conservation |
| cs_exsitu | ex-situ conservation |
| cs_cryo | cryoconservation |
| cs_register | breed register |
| gp_intensity | selection intensity |
| gp_accuracy | measurement accuracy |
| gp_variation | genetic variation |
| gp_generation | generation interval |

# Templates

## genetics.pedigree_depth

### title
Pedigree {pd}: {pc}%

### body
Why: without known ancestry, inbreeding stays invisible.
How: in a {a}, {pd} covers ≈ {pc} % of relationship information; record sire and dam before any selection.
Benchmarks: 1 generation = 50 %, 2 = 75 %, 3 = 87 %, 4 = 94 %; beyond 3 generations the gain is marginal.
Ref.: INRA (2018); FAO.

## genetics.inbreeding_limit

### title
{ma}: F = {f}%

### body
Why: inbreeding depresses fertility, growth and vitality.
How: {ma} mating in {sy} → expected F ≈ {f} %; refuse risky matings.
Benchmarks: up to 6.25 % acceptable, 12.5 % moderate, above that high; sire-daughter and full sibs = 25 %, to be avoided.
Ref.: INRA (2018); Pugh & Baird (2012).

## genetics.ram_selection_index

### title
{ra} ram: {tr}

### body
Why: a constant index beats an impression-based judgement.
How: score {tr} on the {ra} ram before purchase or mating; same grid for every candidate.
Benchmarks: weight by goal (meat, wool, prolificacy); foot and udder defects are disqualifying.
Ref.: Sargison (2008); INRA (2018).

## genetics.ewe_culling_genetic

### title
Cull {r} in {a}

### body
Why: some defects are transmitted; keeping daughters perpetuates the problem.
How: criterion {r} in a {a}: planned culling, and do not keep her daughters as replacements.
Benchmarks: decide on recorded data (teeth, udder, feet, fertility), never on the impression of the day.
Ref.: Sargison (2008); FAO.

## genetics.prolificacy_selection

### title
{br}: {r} lamb(s)

### body
Why: prolificacy is lowly heritable yet gains durably.
How: breed {br}, {pa} → mean ≈ {r}; select daughters of prolific, good-mothering dams.
Benchmarks: D'man ≈ 2.4 but light lambs; any rise in prolificacy demands colostrum, shelter and stronger surveillance.
Ref.: INRA (2018); FAO.

## genetics.crossbreeding_heterosis

### title
{cb} cross: +{pc}%

### body
Why: heterosis improves vitality and growth without changing the parent breeds.
How: {cb} scheme on {br} → expected gain ≈ +{pc} %; plan replacements in advance.
Benchmarks: terminal = all crossbreds sold; maternal = keep F1; an improvised cross destroys group consistency.
Ref.: INRA (2018); FAO.

## genetics.breed_adaptation

### title
{br} in {cl} climate

### body
Why: a poorly adapted breed costs in feed and health.
How: {br} in {cl} climate: check heat tolerance, hardiness and the forage calendar before introduction.
Benchmarks: Barbarine and Ouled Djellal tolerate arid conditions; European dairy breeds need water, shade and a stable ration.
Ref.: FAO; INRA (2018).

## genetics.gestation_breed

### title
{br} gestation: {d} d

### body
Why: breed length makes expected lambing dates reliable.
How: {br}, {li} litter → ≈ {d} d; record the date at mating.
Benchmarks: 147–151 d by breed; multiple litters shorten by 1–3 d; adjust the value in settings.
Ref.: INRA (2018); Pugh & Baird (2012).

## genetics.dystocia_sire

### title
{ra} ram: lambs {kg} kg

### body
Why: a heavy-lamb sire causes dystocia on young ewes.
How: breed {br}, {ra} ram → mean birth weight ≈ {kg} kg; on ewe lambs choose ease of lambing.
Benchmarks: above 4.5 kg risk rises sharply; reserve terminal crossing for adult ewes.
Ref.: Pugh & Baird (2012); Sargison (2008).

## genetics.pedigree_recording

### title
Record: {pr}

### body
Why: an inbreeding calculation is worth only what the pedigree is worth.
How: field {pr} mandatory in {sy}; record at birth, not from memory.
Benchmarks: sire, dam, date, litter type and unique ID are the foundation; an unknown parent makes the coefficient uncomputable.
Ref.: FAO; WOAH.

## genetics.unique_id_genetic

### title
Unique ID: {a}

### body
Why: two confused animals falsify the whole pedigree.
How: every {a} carries a unique permanent ID in {sy}, applied before any mating.
Benchmarks: readable ear tag plus internal code; never reuse a retired number, even after sale or death.
Ref.: WOAH; FAO.

## genetics.ram_rotation_gen

### title
Rotation: {yr}

### body
Why: keeping the same ram too long raises inbreeding.
How: in {sy}, change bloodline by {yr} at the latest (marker ≈ {y} years); identify the daughters.
Benchmarks: beyond 2 years the ram serves his own daughters; rotate between farms or buy new blood.
Ref.: Sargison (2008); INRA (2018).

## genetics.daughter_performance

### title
Daughters: {tr}

### body
Why: progeny judges the ram, not his looks.
How: assess {tr} on daughters at {pa}; compare within the same group and season.
Benchmarks: at least 5–10 daughters to conclude; an excellent ram on two daughters is not proven.
Ref.: INRA (2018); Sargison (2008).

## genetics.fertility_heritability

### title
{tr} heritability: {pc}%

### body
Why: selecting a lowly heritable trait progresses very slowly.
How: {tr} in {sy}, heritability ≈ {pc} %; act first on environment, body score and health.
Benchmarks: fertility responds more to feeding than to genetics; growth and wool progress far faster.
Ref.: INRA (2018); FAO.

## genetics.scrotal_selection

### title
{ra} scrotum: ≥ {cm} cm

### body
Why: scrotal circumference is the best simple indicator of male fertility.
How: {ra} ram of breed {br} → ≥ {cm} cm at the pre-mating exam.
Benchmarks: measure at the widest point, two firm symmetrical testicles; correlated with early puberty in daughters.
Ref.: Pugh & Baird (2012); Sargison (2008).

## genetics.ewe_lamb_breeding

### title
{br} ewe lamb: {pc}% adult BW

### body
Why: mating an underweight ewe lamb causes dystocia and a compromised career.
How: {br}, BCS {bc} → mate at ≈ {pc} % of adult weight (roughly 7–9 months).
Benchmarks: body score at least 3; below the threshold, postpone one cycle rather than risk the ewe.
Ref.: Sargison (2008); INRA (2018).

## genetics.genetic_defects

### title
Defect {gd} in {a}

### body
Why: hereditary defects spread fast through a popular ram.
How: exclude any carrier of {gd} in a {a} from breeding; record the defect and relatives.
Benchmarks: entropion, cryptorchidism, hernia and jaw anomalies are disqualifying; never sell a carrier as a breeder.
Ref.: Pugh & Baird (2012); Merck Veterinary Manual.

## genetics.breeding_values

### title
{ev} value: {tr}

### body
Why: a raw value mixes environment and genetics effects.
How: for {tr}, use the {ev} datum (age, litter and group corrected); compare like with like.
Benchmarks: an index only makes sense with a reference population and reliable measurement; otherwise keep simple criteria.
Ref.: INRA (2018); FAO.

## genetics.ram_ratio_gen

### title
{g}: {nr} ram(s)

### body
Why: an overloaded ram leaves ewes empty and spreads lambing.
How: {ra} ram for {g} → {nr} ram(s); usual ratio 1 per 30–40 adult ewes.
Benchmarks: 1 per 15 on ewe lambs, 1 per 25 on hoggets; watch the ram's condition during mating.
Ref.: Pugh & Baird (2012); Sargison (2008).

## genetics.avoid_sire_daughter

### title
{ma}: {f}% over {ge}

### body
Why: inbreeding accumulates generation after generation.
How: avoid {ma}: ≈ {f} % expected inbreeding, accumulated over {ge}.
Benchmarks: identify daughters, rotate rams every 2 years, exchange new blood between farms.
Ref.: Sargison (2008); INRA (2018).

## genetics.breed_purity

### title
{br}: {bp} status

### body
Why: confusing crossbred with pure breed destroys replacement value.
How: {br}, {bp} status: crossbreds are not kept as pure breed; trace the scheme.
Benchmarks: F1 = maximum heterosis; F2 and backcross lose part of it; sell terminal crossbreds.
Ref.: FAO; INRA (2018).

## genetics.conservation_local

### title
{br}: {cs}

### body
Why: local breeds carry adaptation to Maghreb climate and ranges.
How: {br} conserved by {cs}: register, sufficient breeding numbers, bloodline rotation.
Benchmarks: avoid fewer than 25 females and 2 unrelated males; genetic diversity is farm capital.
Ref.: FAO; WOAH.

## genetics.mating_plan

### title
{sy} plan: {tr}

### body
Why: without a written plan, matings happen by chance.
How: in {sy}, write the plan before mating: goal {tr}, rams, groups, dates and duration.
Benchmarks: two cycles maximum (about 42 d), uniform groups, rams examined 6 weeks ahead.
Ref.: Sargison (2008); INRA (2018).

## genetics.genetic_progress

### title
Progress: {gp}

### body
Why: genetic progress is computed, not declared.
How: for {tr}, progress depends on {gp}: intensity, accuracy, variation, generation interval.
Benchmarks: shortening the generation interval speeds progress but lowers accuracy; measure before selecting.
Ref.: INRA (2018); FAO.

## genetics.buy_ram_check

### title
{o} purchase: {ch}

### body
Why: a purchased ram brings both genetics and disease.
How: origin {o}, check {ch} and pedigree before purchase; 21–40 d quarantine and a fertility exam on arrival.
Benchmarks: two firm testicles, clean feet, teeth matching age; refuse a seller without traceability.
Ref.: Sargison (2008); Pugh & Baird (2012).
