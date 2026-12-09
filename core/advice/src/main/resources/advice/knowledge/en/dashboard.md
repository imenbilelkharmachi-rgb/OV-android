---
type: knowledge
lang: en
scope: dashboard
---

# Dictionary

| key | text |
| --- | --- |
| th_kpi | KPIs & decisions |
| th_economics | Economics |
| th_gmq | ADG & weighing |
| th_withdrawal | Withdrawal periods |
| th_vaccination | Vaccination |
| th_milk | Milk & milking |
| th_wool | Wool & shearing |
| wd_abx | antibiotic |
| wd_nsaid | anti-inflammatory |
| wd_anthelm | dewormer |
| wd_coccidio | coccidiostat |
| vc_entero | enterotoxaemia |
| vc_pasteurella | pasteurellosis |
| vc_clostridial | clostridiosis |
| vc_ppr | PPR |
| rec_birth | birth |
| rec_mating | mating |
| rec_weighing | weighing |
| rec_treatment | treatment |
| rec_sale | sale |
| rec_death | death |
| rec_movement | movement |
| al_health | health |
| al_repro | reproduction |
| al_feed | feed |
| al_stock | stock |
| al_general | general |
| al_withdrawal | withdrawal |
| al_quarantine | quarantine |
| task_feed | feeding |
| task_water | watering |
| task_vaccine | vaccination |
| task_deworm | deworming |
| task_shear | shearing |
| task_lambing | lambing |
| task_mating | mating |

# Templates

## dashboard.kpi_alive_count

### title
Headcount: reconcile ({sy})

### body
Why: a gap between displayed headcount and the physical count always hides an unrecorded event.
How: in {sy}, marker {w}, count physically then reconcile; any difference = death, sale or movement to record the same day.
Benchmarks: monthly inventory in pastoral systems, weekly in feedlots; never fix the displayed figure, fix the missing record.
Ref.: FAO; Sargison (2008).

## dashboard.kpi_mortality_target

### title
{a} mortality: < {pc}%

### body
Why: mortality is the first health signal; exceeding the threshold costs more than all treatments.
How: a {a} in {sy}, target < {pc} %; above it, open each case and find the dominant cause.
Benchmarks: about 5 % tolerated in neonates, 2 % after weaning; three deaths from the same cause = veterinary alert.
Ref.: FAO; Pugh & Baird (2012).

## dashboard.kpi_fertility_target

### title
Fertility target {pc}%

### body
Why: fertility drives the number of lambs sold, the first revenue lever.
How: in {sy}, breed {br}, aim for {pc} % ewes lambed over ewes exposed.
Benchmarks: below target check in order body score (2.5–3.5), ram examination, mating length (2 cycles); the denominator is exposed ewes, never total headcount.
Ref.: Sargison (2008); INRA (2018).

## dashboard.kpi_prolificacy_read

### title
{br} prolificacy: {pa}

### body
Why: the overall mean hides litter differences; first-lamb ewes pull it down.
How: breed {br}, read the value for {pa}; denominator = ewes lambed.
Benchmarks: D'man ≈ 2.4; Barbarine ≈ 1.25; high prolificacy only pays if neonatal survival follows.
Ref.: INRA (2018); FAO.

## dashboard.kpi_neonatal_read

### title
Neonatal 0–7 d: < {pc}%

### body
Why: the first seven days concentrate most losses; colostrum and warmth are judged there.
How: {li} litter, on {d}, track the 0–7 day window; above {pc} %, audit colostrum within 2 h, drying and shelter.
Benchmarks: denominator = lambs born alive in the period, never stillborn; a multiple litter doubles surveillance.
Ref.: FAO; Pugh & Baird (2012).

## dashboard.kpi_adg_alert

### title
ADG alert < {g} kg/d

### body
Why: ADG below 80 % of target reveals a problem before any visible loss.
How: breed {br} in {sy}, alert threshold ≈ {g} kg/d; weigh at a fixed hour, before feeding.
Benchmarks: check in order energy intake, parasites (FEC), density and lameness; genetics comes last.
Ref.: NRC (2007); INRA (2018).

## dashboard.kpi_feed_cost_watch

### title
Feed ≈ {pc}% of cost

### body
Why: feed dominates cost; a few points of drift erase the margin.
How: in {sy} for a {a}, benchmark ≈ {pc} % of expenses; track the ratio monthly.
Benchmarks: above 75 %, act on feed conversion, trough waste and grouped off-season purchase.
Ref.: FAO; INRA (2018).

## dashboard.kpi_margin_read

### title
Margin target ≥ {pc}%

### body
Why: margin measures viability, not turnover.
How: in {sy} for a {a}, aim ≥ {pc} %; income minus ALL costs, family labour included.
Benchmarks: a negative margin is a signal, not fate: act on the heaviest item; with no income the percentage stays '—'.
Ref.: FAO; INRA (2018).

## dashboard.kpi_withdrawal_watch

### title
{wd} withdrawal: {d}

### body
Why: selling or milking during a withdrawal risks sanitary rejection and consumer harm.
How: class {wd}, on {d}, watch active periods; no sale or delivery before the end date.
Benchmarks: the date counts from the LAST administration; several products = keep the longest; the label prevails.
Ref.: WOAH; Merck Veterinary Manual.

## dashboard.kpi_stock_alert

### title
Stock: threshold {d} d

### body
Why: a feed run-out breaks intake and the rumen, even over 48 h.
How: in {sy}, marker {w}, keep ≥ {d} days cover; the dashboard flags low stocks.
Benchmarks: cover = quantity divided by observed consumption; with no recorded distribution no forecast is possible.
Ref.: FAO; Sargison (2008).

## dashboard.kpi_vaccine_due

### title
{vc} booster: {w}

### body
Why: a missed booster opens a protection gap in the group.
How: vaccine {vc}, marker {w}: upcoming boosters are displayed; schedule the injection as soon as it appears.
Benchmarks: cold chain 2–8 °C, record batch and date; in an outbreak, shortening intervals is a veterinary decision.
Ref.: Pugh & Baird (2012); WOAH.

## dashboard.kpi_quarantine_watch

### title
{o} quarantine: {d}

### body
Why: releasing too early cancels the value of quarantine.
How: origin {o}, on {d}, track active quarantines; release after the planned period AND a normal exam.
Benchmarks: 21 d local, 28 d market, 40 d import; dedicated equipment, traffic healthy-to-quarantine.
Ref.: WOAH; Pugh & Baird (2012).

## dashboard.kpi_lambing_window

### title
{br} lambing: {li}

### body
Why: preparing before the lambing window halves neonatal mortality.
How: breed {br}, {li} litter: the expected date guides surveillance; pens, colostrum and night rounds ready two weeks ahead.
Benchmarks: gestation ≈ 150 d (147–151 by breed and litter); a mating-derived date stays estimated until a check confirms it.
Ref.: INRA (2018); Pugh & Baird (2012).

## dashboard.kpi_heat_check

### title
Heats: {d} d cycle

### body
Why: without detection, mating spreads out and lambing scatters.
How: breed {br} in {s}, cycle ≈ {d} d (14–19); two daily observations, marking harness on the ram.
Benchmarks: a return 18–24 d after mating is a suspected failure, not a diagnosis; confirm by ultrasound.
Ref.: Pugh & Baird (2012); INRA (2018).

## dashboard.kpi_bcs_drift

### title
BCS {bc} at {st}

### body
Why: body score anticipates metabolic and reproductive disorders.
How: BCS {bc} at {st}: feel the loin monthly and adjust energy in steps.
Benchmarks: target 3–3.5 before mating and late gestation, 2.5–3 at weaning; below 2.5 = alert, above 3.5 = no flushing.
Ref.: INRA (2018); Sargison (2008).

## dashboard.kpi_water_check

### title
Water: {l} L/d

### body
Why: water drives intake, milk and growth; it is the most forgotten nutrient.
How: a {c} in {s}, need ≈ {l} L/d; check flow and cleanliness daily.
Benchmarks: Maghreb summer × 1.5; drinker at 30–35 cm for lambs, 50–55 cm for adults.
Ref.: NRC (2007); Merck Veterinary Manual.

## dashboard.kpi_lameness_watch

### title
Lameness < {pc}%

### body
Why: lameness cuts intake and spreads; a lame ram no longer serves.
How: a {a} in {s}, target prevalence < {pc} %; score at every handling.
Benchmarks: trim from score 1, search for footrot at score 2; 10 % zinc footbath in wet areas.
Ref.: Sargison (2008); FAWC.

## dashboard.kpi_mastitis_watch

### title
Mastitis < {pc}%

### body
Why: neglected mastitis loses half the udder and starves the lamb within hours.
How: {li} litter, on {d}, target prevalence < {pc} %; palpate after every lambing.
Benchmarks: heat, hardness, asymmetry = same-day veterinary advice; milk discarded and withdrawal respected.
Ref.: Pugh & Baird (2012); Merck Veterinary Manual.

## dashboard.kpi_parasite_watch

### title
FEC threshold {epg}

### body
Why: parasitism steals ADG without spectacular signs.
How: a {a} in {s}, indicative threshold {epg} eggs/g; faecal counts on 5–10 animals of the group.
Benchmarks: treat target animals (FAMACHA 4–5, low body score), not the whole lot; refugia slows resistance.
Ref.: Sargison (2008); Merck Veterinary Manual.

## dashboard.kpi_milk_trend

### title
Milk: {l} L/d

### body
Why: the lactation curve drives feeding and weaning.
How: {ma} in {sy}, benchmark ≈ {l} L/d (meat breeds); record every milking.
Benchmarks: peak around 2–3 weeks then steady decline; a sharp drop = mastitis, feed or stress. A dairy breed exceeds these marks.
Ref.: INRA (2018); FAO.

## dashboard.kpi_wool_trend

### title
{br} fleece: {kg} kg

### body
Why: fleece weight underpins price and selection.
How: breed {br} in {sy}, benchmark ≈ {kg} kg; weigh every fleece at shearing.
Benchmarks: local breeds 1–2 kg, Merino up to 3.5 kg; sort by fineness and cleanliness before sale.
Ref.: FAO; INRA (2018).

## dashboard.kpi_data_freshness

### title
{rec} data: ≤ {d} d

### body
Why: stale data skews every dashboard indicator.
How: in {sy}, a {rec} record must be ≤ {d} d old; enter it the same day.
Benchmarks: a weighing stays valid about 14 d, a health act is logged the same day; an empty field stays empty, never silently estimated.
Ref.: FAO; Sargison (2008).

## dashboard.kpi_alert_triage

### title
{al} alert: ≤ {h} h

### body
Why: not all alerts are equal; handling them out of order costs animals.
How: {al} alert in {sy}, handling deadline ≤ {h} h.
Benchmarks: health and withdrawals first (4 h), reproduction and feed 24 h, stock 48 h, information 72 h.
Ref.: Sargison (2008); FAO.

## dashboard.kpi_season_planning

### title
{s}: plan {task}

### body
Why: the work peak is prepared, not endured.
How: in {s}, plan {task} before the peak; the dashboard aggregates upcoming tasks.
Benchmarks: summer = water and shade; autumn = boosters and mating; winter = lambing; spring = shearing and weaning.
Ref.: FAO; Sargison (2008).

## dashboard.kpi_benchmark_compare

### title
Compare {br} / {sy}

### body
Why: comparing a pastoral system to an intensive unit leads to wrong decisions.
How: breed {br} in {sy}, compare with references from the SAME system and season.
Benchmarks: also adjust for age, sex and group size; an unexplained gap often comes from the denominator.
Ref.: INRA (2018); FAO.
