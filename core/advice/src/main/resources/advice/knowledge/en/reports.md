---
type: knowledge
lang: en
scope: reports
---

# Dictionary

| key | text |
| --- | --- |
| th_data | Data quality |
| th_kpi | KPIs & decisions |
| th_economics | Economics |
| th_withdrawal | Withdrawal periods |
| th_gmq | ADG & weighing |
| th_backup | Backup |
| th_sync | Sync |
| per_month | month |
| per_30d | 30 days |
| per_year | year |
| per_season | season |
| per_lactation | lactation |
| per_campaign | campaign |
| per_batch | batch |
| vk_measured | measured |
| vk_estimated | estimated |
| vk_calculated | calculated |
| vk_mixed | mixed |
| kp_fertility | fertility |
| kp_prolificacy | prolificacy |
| kp_mortality | mortality |
| kp_adg | ADG |
| kp_margin | margin |
| kp_feedshare | feed share |
| kp_milk | milk |
| wd_abx | antibiotic |
| wd_nsaid | anti-inflammatory |
| wd_anthelm | dewormer |
| wd_coccidio | coccidiostat |
| vr_date | date |
| vr_animal | animal |
| vr_drug | drug |
| vr_dose | dose |
| vr_batch | batch no. |
| vr_withdrawal | withdrawal end |
| vr_vet | veterinarian |
| tx_feed | feed |
| tx_vet | veterinary |
| tx_sale | sale |
| tx_purchase | purchase |
| tx_labor | labour |
| tx_invest | investment |
| tx_other | other |
| cur_tnd | TND |
| cur_dzd | DZD |
| cur_mad | MAD |
| cur_eur | EUR |
| fmt_csv | CSV |
| fmt_json | JSON |
| fmt_pdf | PDF |
| fmt_print | print |
| sh_file | file |
| sh_email | email |
| sh_messenger | messenger |
| sh_usb | USB |
| ol_weight | weight |
| ol_price | price |
| ol_milk | milk |
| ol_epg | EPG |
| ol_litter | litter |
| ol_cost | cost |
| ol_date | date |
| un_kg | kg |
| un_liter | litre |
| un_pct | % |
| un_mj | MJ |
| un_g | g |
| un_cm | cm |
| un_days | days |
| lg_fr | French |
| lg_ar | Arabic |
| lg_en | English |
| lg_system | system |
| rec_birth | birth |
| rec_mating | mating |
| rec_weighing | weighing |
| rec_treatment | treatment |
| rec_sale | sale |
| rec_death | death |
| rec_movement | movement |
| dec_cull | culling |
| dec_treat | treatment |
| dec_feed | feeding |
| dec_mate | mating |
| dec_sell | sale |
| dec_vaccinate | vaccination |
| dec_move | transfer |

# Templates

## rep.rep_period_align

### title
Period {per}: align

### body
Why: comparing periods of different length or season manufactures false trends.
How: in {sy}, period {per}: compare with a period of equal length and same season, and display the bounds.
Benchmarks: 30 days is not a calendar month; a campaign compares to the previous campaign, not the whole year.
Ref.: FAO; INRA (2018).

## rep.rep_measured_vs_est

### title
{vk}: label it

### body
Why: presenting an estimate as a measurement destroys trust in the report.
How: value {vk}, marker {w}: label every figure measured, estimated or calculated, with the method.
Benchmarks: an interpolated weight stays estimated; a rate mean not weighted by litres is misleading.
Ref.: INRA (2018); FAO.

## rep.rep_denominator_check

### title
KPI {kp}: denominator

### body
Why: the denominator decides the figure; the wrong denominator gives a false indicator.
How: in {sy}, KPI {kp}: write the formula and denominator beside the result.
Benchmarks: fertility = lambed / exposed; prolificacy = born alive / lambed; never total headcount.
Ref.: FAO; Sargison (2008).

## rep.rep_zero_denominator

### title
KPI {kp}: zero → —

### body
Why: a percentage invented on a zero denominator is false data.
How: in {sy}, KPI {kp}: zero denominator, show '—', never 0%.
Benchmarks: '—' means not computable; 0% means measured zero. The two must not be confused.
Ref.: FAO; INRA (2018).

## rep.rep_mortality_window

### title
Mortality: 0–{d} d window

### body
Why: neonatal mortality only compares over an identical window.
How: {li} litter: count deaths from 0 to {d} days among lambs BORN ALIVE in the period.
Benchmarks: stillborn excluded from the denominator; a death beyond the window leaves the calculation; date every death.
Ref.: FAO; Pugh & Baird (2012).

## rep.rep_fertility_denom

### title
Fertility: exposed ewes

### body
Why: counting present ewes instead of exposed ewes dilutes fertility.
How: in {sy}, breed {br}: denominator = ewes exposed to the ram in the period.
Benchmarks: exclude ewe lambs not mated and ewes culled before mating; record the mating length.
Ref.: Sargison (2008); INRA (2018).

## rep.rep_prolificacy_denom

### title
Prolificacy: lambed ewes

### body
Why: prolificacy reads by parity, not globally.
How: breed {br}, {pa}: denominator = ewes lambed; numerator = lambs born alive.
Benchmarks: stillborn do not count as born alive; an overall mean hides first-lamb ewes.
Ref.: INRA (2018); FAO.

## rep.rep_adg_interval

### title
ADG: {d} d interval

### body
Why: an ADG computed over two days measures gut fill, not growth.
How: a {a} in {sy}: weighing interval about {d} days, same hour, before feeding.
Benchmarks: two weighings on distinct dates minimum; weigh the whole lot rather than one sample animal.
Ref.: NRC (2007); INRA (2018).

## rep.rep_withdrawal_export

### title
Export {wd}: {d}

### body
Why: a health register without withdrawal end dates is incomplete and not auditable.
How: class {wd}, marker {d}: export animal, product, batch number, meat and milk withdrawal ends.
Benchmarks: the end counts from the last administration; several products, keep the longest.
Ref.: WOAH; Merck Veterinary Manual.

## rep.rep_health_audit

### title
Health audit: {vr}

### body
Why: an incomplete file blocks a sale, an audit or a transfer.
How: field {vr} in {sy}: check completeness line by line before export.
Benchmarks: an empty field stays empty and is flagged; keep prescriptions and register at least 5 years.
Ref.: WOAH; Pugh & Baird (2012).

## rep.rep_econ_reconcile

### title
Economics {tx}: reconcile

### body
Why: a total that does not match the sum of categories hides a data-entry error.
How: category {tx} in {sy}: reconcile category sum and grand total before publishing.
Benchmarks: any gap = miscategorised, duplicate or missing transaction; check the currency too.
Ref.: FAO; INRA (2018).

## rep.rep_currency_label

### title
Currency {cur}: label

### body
Why: an amount without currency is unusable for decisions.
How: currency {cur}, marker {w}: label every amount and never add two currencies.
Benchmarks: TND 3 decimals, DZD/MAD/EUR 2; a conversion needs a dated, recorded rate.
Ref.: FAO; INRA (2018).

## rep.rep_csv_utf8

### title
Export {fmt}: UTF-8

### body
Why: a CSV without an encoding mark shows Arabic as broken characters in a spreadsheet.
How: format {fmt}, marker {w}: CSV in UTF-8 with BOM; escape commas and quotes.
Benchmarks: JSON keeps types; paginated PDF suits audits and transfers.
Ref.: FAO; INRA (2018).

## rep.rep_share_privacy

### title
Share {sh}: private

### body
Why: a business file left in public storage stays readable by other apps.
How: channel {sh}, marker {w}: share via a temporary read-only link, never a public copy.
Benchmarks: the link expires; revoke after use; no report in a permanent shared folder.
Ref.: WOAH; FAO.

## rep.rep_empty_period

### title
Period {per}: empty

### body
Why: showing zero for a period without activity invents data.
How: in {sy}, period {per}: show 'no data', not 0.
Benchmarks: missing records are not missing activity; check the entry before concluding.
Ref.: FAO; INRA (2018).

## rep.rep_trend_min_points

### title
Trend: {n} points minimum

### body
Why: a trend drawn on a single point does not exist.
How: a {a} in {sy}: at least {n} weighings on distinct dates to publish a trend.
Benchmarks: below that, show 'insufficient data'; do not extrapolate beyond a reasonable horizon.
Ref.: NRC (2007); INRA (2018).

## rep.rep_outlier_flag

### title
Outlier {ol}: verify

### body
Why: an outlier is most often a data-entry error, not an exceptional animal.
How: value {ol} in {sy}: flag, verify the source, correct or justify, never delete silently.
Benchmarks: doubled weight, misplaced decimal, reversed date: the most frequent checks.
Ref.: FAO; Sargison (2008).

## rep.rep_unit_consistency

### title
Unit {un}: consistency

### body
Why: mixing units skews every calculation in the report.
How: unit {un} in {sy}: nutritional values per kg dry matter, distributed quantities in kg as-fed.
Benchmarks: litres and kg do not add up, nor percent and gram; show the unit in every header.
Ref.: INRA (2018); FAO.

## rep.rep_language_export

### title
Language {lg}: export

### body
Why: a report in a foreign language will not be re-read on the farm.
How: language {lg}, marker {w}: export in the active language, localised dates and numbers.
Benchmarks: keep ISO format (YYYY-MM-DD) in file names to avoid any ambiguity.
Ref.: FAO; INRA (2018).

## rep.rep_backup_before_share

### title
Back up before sharing

### body
Why: sharing without a backup risks losing the report and the data on failure.
How: in {sy}, on {d}: make an encrypted backup before any export or share.
Benchmarks: password archive for a transfer; offsite copy for a disaster.
Ref.: FAO; WOAH.

## rep.rep_version_stamp

### title
Export {fmt}: timestamp

### body
Why: an undated, unversioned report can be neither compared nor audited.
How: format {fmt}, marker {w}: timestamp, bound the period and identify the app version.
Benchmarks: two exports on the same day must stay distinguishable; keep the original.
Ref.: FAO; INRA (2018).

## rep.rep_conflict_note

### title
Conflicts: note them

### body
Why: a report built on conflicted data is provisional.
How: in {sy}, marker {w}: state unresolved sync conflicts at the top of the report.
Benchmarks: resolve conflicts then regenerate; never publish a disputed figure as final.
Ref.: FAO; INRA (2018).

## rep.rep_soft_delete_note

### title
Deleted {rec}: exclude

### body
Why: counting deleted records inflates totals.
How: record {rec} in {sy}: logically deleted items are excluded from reports.
Benchmarks: logical deletion stays for synchronisation, never for statistics.
Ref.: FAO; INRA (2018).

## rep.rep_kpi_target_compare

### title
Target {br} / {sy}

### body
Why: applying an intensive target to a pastoral system wrongly discourages.
How: breed {br} in {sy}: compare with the target of the SAME system, season and stage.
Benchmarks: adjust age, sex and group size; document the source of the target.
Ref.: INRA (2018); FAO.

## rep.rep_decision_log

### title
Decision {dec}: log it

### body
Why: without a decision journal you cannot learn from mistakes.
How: decision {dec} in {sy}: record date, reason, action and observed result.
Benchmarks: re-read the journal each season; an unlogged decision repeats identically.
Ref.: Sargison (2008); FAO.
