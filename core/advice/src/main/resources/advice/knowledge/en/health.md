---
type: knowledge
lang: en
scope: health
---

# Dictionary

| key | text |
| --- | --- |
| th_withdrawal | Withdrawal periods |
| th_vaccination | Vaccination |
| wd_abx | antibiotic |
| wd_nsaid | anti-inflammatory |
| wd_bz | benzimidazole |
| wd_macro | macrocyclic |
| wd_oxytocin | oxytocin |
| wd_steroid | steroid |
| wd_coccidio | coccidiostat |
| du_d1 | 1 day |
| du_d3 | 3 days |
| du_d5 | 5 days |
| du_d7 | 7 days |
| vc_entero | enterotoxaemia |
| vc_pasteurella | pasteurellosis |
| vc_chlamydia | chlamydiosis |
| vc_toxo | toxoplasmosis |
| vc_border | Border disease |
| vc_clostridial | clostridiosis |
| vc_ppr | PPR |
| vt_pre_mating | pre-mating |
| vt_late_gest | late gestation |
| vt_lamb | lamb |
| vt_booster | booster |
| bk_primary | primary |
| bk_first | 1st booster |
| bk_annual | annual |
| bk_outbreak | outbreak |
| cc_transport | cool-box transport |
| cc_fridge | dedicated fridge |
| cc_temp | thermometer |
| cc_freeze | do not freeze |
| cc_light | light protection |
| cc_mix | clean reconstitution |
| cc_use | prompt use |
| ro_sc | subcutaneous |
| ro_im | intramuscular |
| ro_iv | intravenous |
| ro_oral | oral |
| an_bz | benzimidazole |
| an_lev | levamisole |
| an_macro | macrocyclic |
| an_combo | combination |
| fm_12 | 1–2 (red) |
| fm_3 | 3 (pink) |
| fm_4 | 4 (pale) |
| fm_5 | 5 (white) |
| ep_low | < 200 |
| ep_mid | 200–500 |
| ep_high | 500–1000 |
| ep_very | > 1000 |
| ls_0 | 0 (sound) |
| ls_1 | 1 (mild) |
| ls_2 | 2 (clear) |
| ls_3 | 3+ (severe) |
| dc_ecoli | E. coli |
| dc_crypto | cryptosporidiosis |
| dc_rota | rotavirus |
| dc_clostridium | clostridiosis |
| ts_normal | normal |
| ts_fever | fever |
| ts_hypo | hypothermia |
| ts_critical | critical |
| nd_ppr | PPR |
| nd_pox | sheep pox |
| nd_fmd | foot-and-mouth |
| nd_bluetongue | bluetongue |
| nd_anthrax | anthrax |
| nd_rabies | rabies |
| nd_brucella | brucellosis |
| vr_date | date |
| vr_animal | animal |
| vr_drug | drug |
| vr_dose | dose |
| vr_batch | batch no. |
| vr_withdrawal | withdrawal end |
| vr_vet | veterinarian |
| ab_culture | culture |
| ab_sensitivity | sensitivity |
| ab_narrow | narrow spectrum |
| ab_duration | full course |

# Templates

## health.withdrawal_meat

### title
Meat withdrawal {wd}: ≈ {d} d

### body
Why: after a {wd} given over {du}, residues persist in tissues; selling before the end date risks sanitary rejection and consumer harm.
How: count ≈ {d} d after the LAST administration (class × duration estimate); the product label and prescription prevail. Record the end date in the Health module and identify the animal.
Benchmarks: longer treatment shifts the deadline accordingly; several products = keep the longest.
Example: before an Eid sale, schedule treatments so the withdrawal is over on the day.
Ref.: WOAH; Merck Veterinary Manual.

## health.withdrawal_milk

### title
Milk withdrawal {wd}: ≈ {d} d

### body
Why: a {wd} given over {du} passes into milk; residues are banned from sale, processing and household consumption.
How: discard milk for ≈ {d} d after the last administration (indicative; the label prevails, even when the estimate is 0). Milk separately, dedicated bucket and filter, record the release date.
Benchmarks: withdrawal milk goes neither to the dairy nor to cheese; feeding it to lambs is a veterinary decision.
Example: dairy ewe treated early in the week → resume collection only after checking the end date.
Ref.: Merck Veterinary Manual; WOAH.

## health.withdrawal_record

### title
Traceability {wd}: register

### body
Why: without written records no inspection or sale is defensible; the register proves withdrawal compliance.
How: for every {wd}, record animal (ear tag), date, product and batch no., dose, route, duration, prescriber and meat/milk withdrawal end dates.
Benchmarks: keep prescriptions and register for at least 5 years; in {sy} systems, same-day entry prevents misses at workload peaks.
Example: a lamb lot sold at Eid must be traceable to a complete register if inspected.
Ref.: WOAH; FAO.

## health.vaccine_schedule

### title
{vc}: window {vt}

### body
Why: protection exists only if the vaccine is given at the right time; a late shot leaves an immunity gap in the group.
How: build the {vc} calendar with your veterinarian according to local risk; the target moment ({vt}) guides the window — e.g. ewes 4–6 weeks before lambing for enterotoxaemia, pre-mating for abortion agents.
Benchmarks: primary course = 2 injections 4–6 weeks apart; record batch, date and booster in the Health module.
Example: PPR-risk area → follow the official campaign calendar, never improvise.
Ref.: Pugh & Baird (2012); WOAH.

## health.vaccine_booster

### title
{vc} booster: ≈ {w} wk

### body
Why: immunity wanes; without boosters flock coverage falls below the protective threshold.
How: {bk} schedule for {vc} → booster at ≈ {w} weeks (shortened in outbreaks on veterinary advice); primary course = 2 doses 4–6 weeks apart. Ewe booster 4–6 weeks before lambing: colostrum protects lambs for their first weeks.
Benchmarks: the booster date is computed at entry; watch overdue boosters on the dashboard.
Example: autumn agenda = clostridial boosters before winter lambing.
Ref.: Pugh & Baird (2012); Merck Veterinary Manual.

## health.cold_chain

### title
Cold chain: 2–{t} °C

### body
Why: a warmed or frozen vaccine silently loses potency; you then vaccinate for nothing.
How: step {cc} — keep between 2 and {t} °C, thermometer in the cool box, never frozen, protected from light; reconstitute cleanly and use diluted live vaccine within the hour.
Benchmarks: in {s}, if the field exceeds 30–40 °C, double the ice packs and limit openings; an opened vial kept warm is lost.
Example: summer vaccination round in Tunisia → dedicated cool box, not the car boot.
Ref.: WOAH; Merck Veterinary Manual.

## health.injection_route

### title
{ro} route in {a}

### body
Why: the route drives absorption, efficacy and carcass damage; a wrong route can void the treatment or injure the animal.
How: {ro} route — subcutaneous in the neck skin fold, intramuscular in neck muscles (never the leg), slow intravenous reserved for the veterinarian, oral with a drenching gun over the tongue. Clean site, new needle, calm restraint.
Benchmarks: in a {a}, match the gauge and split large volumes (≤ 5 ml per IM site); follow label and prescription.
Example: an anti-inflammatory injected into the leg devalues the carcass at slaughter.
Ref.: Merck Veterinary Manual; Pugh & Baird (2012).

## health.needle_choice

### title
{ro} needle: ≈ {mm} mm

### body
Why: too short a needle deposits product into fat (failure); too long risks nerves and vessels.
How: {ro} route in a {a} → indicative length ≈ {mm} mm (0 = oral route, no needle), gauge 18–20 G depending on viscosity.
Benchmarks: replace the needle as soon as it is blunt (roughly every 10–20 animals); one needle per animal when blood-borne disease is possible.
Example: vaccination campaign → secured sharps box; never reuse a needle from a sick group into a healthy one.
Ref.: Merck Veterinary Manual; Sargison (2008).

## health.deworm_resistance

### title
{an} resistance: test ≥ {pc}%

### body
Why: drench resistance explodes when the whole flock is treated routinely; keeping parasites in refugia slows selection.
How: class {an} — no blind rotation; efficacy test (FEC reduction ≥ {pc}% at 10–14 days) before concluding; treat target animals (FAMACHA, FEC, body score), not the whole group.
Benchmarks: a {a} in {s} = closer monitoring; new arrivals → effective drench during quarantine.
Example: confirmed benzimidazole failure → veterinary advice for another class, never an improvised double dose.
Ref.: Sargison (2008); WOAH.

## health.famacha_use

### title
FAMACHA {fm} in {a}

### body
Why: Haemonchus contortus kills by anaemia; eye-mucosa colour is a fast, free field triage.
How: score {fm} — treat only scores 4–5 (pale to white); leave scores 1–2 untreated (refugia); record the score in the Health coprology entry.
Benchmarks: in a {a}, reassess every 10–15 days in the risk season (heat plus humidity or irrigation); confirm doubtful cases with an FEC.
Example: lambs on irrigated grass in summer → pale eye plus weight loss = treat today, not on the next round.
Ref.: Sargison (2008); Merck Veterinary Manual.

## health.fec_threshold

### title
FEC {ep} in {a}

### body
Why: an egg count measures the infestation level; treating on a raw number breeds resistance needlessly.
How: band {ep} eggs/g (McMaster) — interpret with age, season ({s}), body score and clinical signs; sample 5–10 representative animals of the group.
Benchmarks: fit adults are often carriers without treatment; lambs are more susceptible; above 1000 eggs/g with signs = veterinary advice and targeted treatment.
Example: hoggets on dry range, moderate FEC without anaemia → monitor, do not blanket-drench.
Ref.: Sargison (2008); Merck Veterinary Manual.

## health.quarantine_protocol

### title
{o} quarantine: {d} d

### body
Why: purchased animals often carry silent agents (footrot, mange, resistant worms); quarantine protects the whole flock.
How: a {a} from {o} → {d} days in a separate pen, dedicated equipment and water; effective drench, trimming and footbath, catch-up vaccination, daily observation (cough, diarrhoea, skin, feet).
Benchmarks: traffic flows healthy-to-quarantine, never the reverse; release only after the full period and a normal exam.
Example: ram bought at market → at least 28 days before mating, or he infects the open ewes.
Ref.: Pugh & Baird (2012); WOAH.

## health.footrot

### title
Footrot: {pc}% zinc bath

### body
Why: footrot (Dichelobacter nodosus) is contagious and costly: lameness, weight loss, unusable rams; it thrives on wet ground.
How: in a {a} in {s} — careful trimming without bleeding, zinc sulfate bath ≈ {pc}% (5–10 minutes), then dry ground for 1–2 h; sort and isolate lame animals, disinfect trimming tools.
Benchmarks: antibiotics only on veterinary advice; regular footbath in wet or irrigated areas.
Example: rainy spring on muddy range → check feet weekly and treat from the first case.
Ref.: Sargison (2008); Merck Veterinary Manual.

## health.lameness_score

### title
Lameness {ls} in {a}

### body
Why: neglected lameness becomes chronic and contagious and cuts intake; a lame ram no longer serves.
How: record score {ls} at every handling; score 1 = prompt trimming; score 2 or more = trim plus search for footrot, abscess or foreign body; isolate contagious lesions.
Benchmarks: in a {a}, aim for prevalence below 2% of the group; recheck feet at 2–3 weeks.
Example: ewe kneeling to eat → trim the same day, not at the next shearing.
Ref.: Sargison (2008); FAWC.

## health.mastitis_ewe

### title
Udder: {us}, {d}

### body
Why: a compromised udder starves the lamb within hours and can cost half the functional udder for life.
How: on {d} post-lambing, check {us} — palpate (heat, hardness, asymmetry), check the first streams and effective suckling; wax plug: open the teat immediately.
Benchmarks: hot hard udder or abnormal milk = same-day veterinary advice, milk discarded; lesion: clean, disinfect, monitor.
Example: lamb butting without drinking → check the teat before concluding the dam rejected it.
Ref.: Pugh & Baird (2012); Merck Veterinary Manual.

## health.pneumonia

### title
Pneumonia: > {t} °C

### body
Why: pneumonia (Mannheimia, Pasteurella) flares after stress, transport or stale air; it kills lambs fast and ruins fattening batches.
How: in a {a} in {s}, alert if temperature > {t} °C with cough, nasal discharge or fast breathing; isolate, ventilate without direct draughts, cut density and dust; treatment on prompt prescription.
Benchmarks: ammonia and damp are the barn triggers; watch the group for 48 h after transport.
Example: weaned lambs crowded in winter → cascading cough: act on day one, do not wait for deaths.
Ref.: Pugh & Baird (2012); Merck Veterinary Manual.

## health.neonatal_diarrhea

### title
{dc} diarrhoea at {ah}

### body
Why: neonatal diarrhoea kills by dehydration before the infection itself; every hour counts.
How: probable cause {dc} at {ah} of life — rehydrate: electrolytes 50–100 ml/kg/day split into feeds (tube if the lamb no longer sucks), space milk and electrolytes by about 2 h; navel, bedding and bottle hygiene; isolate the sick lamb.
Benchmarks: blood, deep depression or more than 3 cases = veterinarian (faecal test, targeted diagnosis); no blind antibiotics.
Example: 3 scouring lambs the same day → review colostrum, pen cleanliness and replacer temperature.
Ref.: Pugh & Baird (2012); Merck Veterinary Manual.

## health.enterotoxemia

### title
Enterotoxaemia: {a}

### body
Why: Clostridium perfringens type D (pulpy kidney) kills the best lambs abruptly after a rich meal; it is a disease of mismanaged abundance.
How: in a {a} in {sy} — feed transitions over 10–14 days, fibre always available; vaccination: 2 doses 4–6 weeks apart, annual booster, ewes 4–6 weeks before lambing.
Benchmarks: sudden death of a fat lamb = suspicion; confirm (necropsy, veterinarian) and check the group's vaccine status.
Example: abrupt switch to concentrate in a feedlot → deaths within 24–48 h if unvaccinated.
Ref.: NRC (2007); Pugh & Baird (2012).

## health.pregnancy_toxemia_h

### title
Toxaemia: {li}, stage {w}

### body
Why: late in gestation the fetuses deposit most of their growth; if energy is short, the ewe mobilises her reserves and poisons herself with ketones.
How: {li} litter, stage {w} — dense, palatable ration over the last 6 weeks, never fasting or transport stress; watch thin ewes and multiple litters (D'man) first.
Benchmarks: depression, apparent blindness, teeth grinding = emergency; propylene glycol and infusion under veterinary protocol, no late self-medication.
Example: triplet ewe 3 weeks from term refusing barley → call the veterinarian the same day.
Ref.: Pugh & Baird (2012); NRC (2007).

## health.hypocalcemia

### title
Hypocalcaemia: {li}, stage {w}

### body
Why: blood calcium collapses around lambing and early lactation, often after stress or fasting; it mimics toxaemia but is treated differently.
How: {li} litter, stage {w} — tremors, stiffness, recumbency: calcium (20% borogluconate, 20–40 ml) under veterinary protocol, subcutaneous or slow monitored intravenous.
Benchmarks: a fast response to calcium confirms it; prevention = balanced mineral ration in late gestation and no fasting.
Example: ewe down after a sorting transport → do not assume toxaemia without an exam: calcium can raise her within the hour.
Ref.: Pugh & Baird (2012); Merck Veterinary Manual.

## health.body_temp

### title
{ts} temperature: {a}

### body
Why: temperature is the first objective sign of illness; treating without measuring is treating blind.
How: {ts} state in a {a} — adult norm 38.5–39.5 °C (lamb 39–40 °C); rectal reading 30–60 s, dedicated disinfected thermometer, value recorded before any treatment.
Benchmarks: fever = infection to find; lamb below 37 °C = warm BEFORE colostrum; below 36 °C or above 41 °C = veterinary emergency.
Example: high ambient heat in summer → hyperthermia is possible without infection: distinguish before injecting an antibiotic.
Ref.: Merck Veterinary Manual; Pugh & Baird (2012).

## health.isolation_sick

### title
Isolation: {v} / {pl}

### body
Why: footrot, mange, orf and scours travel by contact and objects; one unisolated sick animal can infect the group.
How: sick pen apart, traffic healthy-to-sick, dedicated tools and footbath; at {pl}, control vector {v} (cleaning, disinfection, access limits).
Benchmarks: the sick pen's bedding and water never rejoin the healthy group; return only after full recovery and veterinary advice.
Example: scouring lamb kept in the common pen → the litter then the group follow within 48–72 h.
Ref.: WOAH; Sargison (2008).

## health.notifiable

### title
Notify: {nd}

### body
Why: regulated diseases spread through animal movements; early reporting protects your flock and your neighbours'.
How: suspected {nd} in {sy} → immediate report to official veterinary services, strict isolation, NO movement or sale; official sampling, no blind vaccination during suspicion.
Benchmarks: brucellosis and rabies are zoonoses → raw milk banned, gloves for handling; PPR, sheep pox and foot-and-mouth are major regional risks (cross-border circulation).
Example: serial abortions plus fever → report the same day: notification is a legal duty.
Ref.: WOAH; FAO.

## health.vet_record

### title
Record: {vr}

### body
Why: the farm register is required at audits, transfers and export; incomplete, it blocks a sale or an approval.
How: field {vr} mandatory for every act in {sy} — animal identity, product and batch no., dose and route, duration, prescriber, meat and milk withdrawal end dates.
Benchmarks: same-day entry in the Health module; keep at least 5 years with prescriptions and invoices; back up the app regularly.
Example: slaughterhouse inspection → a complete dated register prevents the presented lot being held.
Ref.: WOAH; FAO.

## health.antibiotic_prudence

### title
{wd}: principle {ab}

### body
Why: every poorly run antibiotic course selects resistant bacteria; resistance threatens farming and human medicine (One Health).
How: principle {ab} applied to class {wd} — antibiotics only for bacterial infection (never viral), sample and sensitivity test if possible, narrow spectrum, exact weight-based dose, full course without stopping at improvement.
Benchmarks: critical molecules (3rd/4th generation cephalosporins, fluoroquinolones, colistin) reserved for documented dead ends; respect the class withdrawal periods.
Example: viral lamb scour 'covered' with an antibiotic → useless cost plus resistance.
Ref.: WOAH; Merck Veterinary Manual.
