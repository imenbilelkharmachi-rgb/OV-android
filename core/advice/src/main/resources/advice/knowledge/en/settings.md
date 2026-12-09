---
type: knowledge
lang: en
scope: settings
---

# Dictionary

| key | text |
| --- | --- |
| th_settings | Settings & configuration |
| th_data | Data quality |
| th_economics | Economics |
| th_security | Security |
| th_backup | Backup |
| th_sync | Sync |
| th_milk | Milk & milking |
| th_gmq | ADG & weighing |
| th_withdrawal | Withdrawal periods |
| th_vaccination | Vaccination |
| lg_fr | French |
| lg_ar | Arabic |
| lg_en | English |
| lg_system | system |
| cur_tnd | TND |
| cur_dzd | DZD |
| cur_mad | MAD |
| cur_eur | EUR |
| tx_feed | feed |
| tx_vet | veterinary |
| tx_sale | sale |
| tx_purchase | purchase |
| tx_labor | labour |
| tx_invest | investment |
| tx_other | other |
| fp_name | name |
| fp_owner | manager |
| fp_country | country |
| fp_currency | currency |
| fp_language | language |
| fp_created | creation date |
| fp_id | identifier |
| ct_tn | Tunisia |
| ct_dz | Algeria |
| ct_ma | Morocco |
| ct_other | other |
| thm_light | light |
| thm_dark | dark |
| thm_dynamic | dynamic |
| thm_contrast | high contrast |
| pw_length | length |
| pw_unique | uniqueness |
| pw_secret | secrecy |
| pw_store | storage |
| pw_change | change |
| pw_backup | backup |
| pw_restore | restore |
| st_files | files |
| st_db | database |
| st_prefs | preferences |
| st_cache | cache |
| st_backup | backups |
| st_reports | reports |
| st_audit | audit |
| un_kg | kg |
| un_liter | litre |
| un_pct | % |
| un_mj | MJ |
| un_g | g |
| un_cm | cm |
| un_days | days |
| fd_forage | forage |
| fd_energy | energy |
| fd_protein | protein |
| fd_byproduct | by-product |
| fd_mineral | mineral |
| fd_milk | milk |
| fd_starter | starter |
| wd_abx | antibiotic |
| wd_nsaid | anti-inflammatory |
| wd_anthelm | dewormer |
| wd_coccidio | coccidiostat |
| vc_entero | enterotoxaemia |
| vc_pasteurella | pasteurellosis |
| vc_clostridial | clostridiosis |
| vc_ppr | PPR |
| task_feed | feeding |
| task_water | watering |
| task_vaccine | vaccination |
| task_deworm | deworming |
| task_shear | shearing |
| task_lambing | lambing |
| task_mating | mating |

# Templates

## set.set_language_rtl

### title
Language {lg}: RTL

### body
Why: an unreadable interface on the farm is useless.
How: language {lg}, marker {w}: Arabic switches the whole UI to RTL, alignments mirrored automatically.
Benchmarks: the change is immediate and persistent; digits and dates follow the active language.
Ref.: FAO; INRA (2018).

## set.set_currency_choice

### title
Currency {cur}: choose early

### body
Why: changing currency mid-year makes totals incomparable.
How: {cur}, marker {w}: choose BEFORE the first transaction; a later change does not convert existing amounts.
Benchmarks: TND 3 decimals, DZD/MAD/EUR 2; any conversion needs a dated, recorded rate.
Ref.: FAO; INRA (2018).

## set.set_currency_no_mix

### title
{cur} / {tx}: do not mix

### body
Why: adding two currencies produces a false total.
How: currency {cur}, transaction {tx}: the active currency applies to new entries only.
Benchmarks: to compare, convert at a dated rate and keep the original currency on each line.
Ref.: FAO; INRA (2018).

## set.set_farm_profile

### title
Profile: {fp}

### body
Why: an incomplete profile weakens reports, exports and backups.
How: field {fp} in {sy}: complete the farm profile at installation.
Benchmarks: name, manager, country, currency and creation date travel in the full backup.
Ref.: FAO; INRA (2018).

## set.set_country_default

### title
Country {ct}: default currency

### body
Why: the country determines currency and presentation conventions.
How: {ct}, marker {w}: on first creation the currency follows the country; later updates keep your choice.
Benchmarks: Tunisia TND, Algeria DZD, Morocco MAD; verify before the first entry.
Ref.: FAO; INRA (2018).

## set.set_milk_toggle

### title
Milk: enable if milking

### body
Why: a useless module clutters screen and reports.
How: in {sy}, marker {w}, enable milk recording only if you actually milk.
Benchmarks: disabling hides the tab without deleting recorded milkings; on meat breeds it is pointless.
Ref.: INRA (2018); FAO.

## set.set_dynamic_color

### title
Theme {thm}: readability

### body
Why: dynamic colour can reduce contrast in full sun.
How: theme {thm}, marker {w}: dynamic colours follow the Android system.
Benchmarks: outdoors prefer high contrast; the choice persists and survives restart.
Ref.: FAO; INRA (2018).

## set.set_high_contrast

### title
Contrast {thm}: outdoors

### body
Why: in the barn as on range, readability comes before aesthetics.
How: theme {thm}, marker {w}: high contrast improves reading in strong light.
Benchmarks: test in sunlight before deciding; large touch targets and enlarged text remain the rule.
Ref.: FAO; FAWC.

## set.set_advice_toggle

### title
Advice: enable/disable

### body
Why: the assistant must stay a choice, not a constraint.
How: in {sy}, marker {w}: disabling hides the display without deleting favourites or preferences.
Benchmarks: advice is bundled and works offline; re-enable at any time.
Ref.: FAO; INRA (2018).

## set.set_advice_favorites

### title
Favourites: kept

### body
Why: losing your markers at each setting discourages use.
How: in {sy}, on {d}, advice favourites survive disabling the module.
Benchmarks: they live in a dedicated file, never erased; identifiers stay stable across updates.
Ref.: FAO; INRA (2018).

## set.set_backup_auto

### title
Auto backup: daily

### body
Why: a failure without backup erases years of data.
How: in {sy}, on {d}, enable daily encrypted automatic backup.
Benchmarks: the key is device-bound; to transfer, make a manual password backup and keep an offsite copy.
Ref.: FAO; WOAH.

## set.set_backup_password

### title
Password: ≥ {n} characters

### body
Why: without a password the archive is restorable only on this device.
How: rule {pw} in {sy}: at least {n} characters for a portable archive; the password is never stored.
Benchmarks: lost = unrecoverable archive; keep it off the device, in a safe place.
Ref.: FAO; WOAH.

## set.set_sync_trust

### title
Sync: verify the code

### body
Why: an unknown device could intercept the connection.
How: in {sy}, on {d}, verify the same 4-digit code on BOTH devices before approving.
Benchmarks: different codes = reject; trust is established by the code, never by the displayed name.
Ref.: WOAH; FAO.

## set.set_device_identity

### title
Device identity: unique

### body
Why: two devices sharing an identity break synchronisation.
How: in {sy}, marker {w}: device identity is never restored from an archive.
Benchmarks: each device keeps its own; sync versions stay monotonic per device.
Ref.: FAO; INRA (2018).

## set.set_data_private

### title
Storage {st}: private

### body
Why: farm data should not be readable by other applications.
How: area {st} in {sy}: everything stays in private storage; sharing uses a temporary read-only link.
Benchmarks: no business file in public storage; imports are copied then verified by hash.
Ref.: WOAH; FAO.

## set.set_no_cloud

### title
Cloud: disabled

### body
Why: the system backup is neither encrypted by the app nor under your control.
How: in {sy}, marker {w}: OS cloud backup is blocked; the official backup is the app's encrypted archive.
Benchmarks: you choose where the copy goes; no data leaves the device without your action.
Ref.: WOAH; FAO.

## set.set_locale_numbers

### title
Digits {lg}: localised

### body
Why: unreadable digits destroy confidence in the data.
How: language {lg}, marker {w}: numbers are localised (Arabic ٠١٢٣); exports follow the active language.
Benchmarks: decimal comma or point depends on locale; units stay explicit.
Ref.: FAO; INRA (2018).

## set.set_date_format

### title
Dates {lg}: localised

### body
Why: a misread date shifts a treatment or a sale.
How: language {lg}, marker {w}: dates follow the locale; an Arabic report shows Arabic-format dates.
Benchmarks: export files keep ISO (YYYY-MM-DD) to avoid any ambiguity.
Ref.: FAO; INRA (2018).

## set.set_units_consistent

### title
Unit {un}: consistency

### body
Why: mixing kg DM and kg as-fed falsifies any ration.
How: unit {un} in {sy}: nutritional values per kg dry matter, distributed quantities in kg as-fed.
Benchmarks: litres ≠ kg, percent ≠ gram; check the unit before any comparison or total.
Ref.: INRA (2018); FAO.

## set.set_breed_gestation

### title
{br} gestation: ≈ {d} d

### body
Why: the expected lambing date depends directly on this setting.
How: breed {br}, {li} litter: configure the length (marker ≈ {d} d) in the breed record.
Benchmarks: 147–151 d by breed; multiple litters shorten by 1–3 d; a wrong value shifts all preparation.
Ref.: INRA (2018); Pugh & Baird (2012).

## set.set_growth_targets

### title
Targets {br} / {sy}

### body
Why: without a target, ADG cannot say whether growth is sufficient.
How: breed {br} in {sy}: configure weight targets by breed, sex and age.
Benchmarks: adjust to the intended market (Eid, butcher); an unrealistic target discourages and hides real lags.
Ref.: NRC (2007); INRA (2018).

## set.set_feed_values

### title
Feed {fd}: analysis

### body
Why: generic tables hide 20 % differences between batches.
How: feed {fd} in {sy}: preloaded values are indicative; a lab analysis replaces them.
Benchmarks: DM, energy, CP, NDF, calcium, phosphorus and price per kg as-fed; re-analyse at each supplier change.
Ref.: INRA (2018); NRC (2007).

## set.set_medication_defaults

### title
Medication {wd}: {d}

### body
Why: wrong default periods propagate to every treatment.
How: class {wd}, on {d}: configure default periods; they prefill but remain editable per act.
Benchmarks: the product label always prevails; record batch number and prescriber.
Ref.: WOAH; Merck Veterinary Manual.

## set.set_vaccine_schedule

### title
Vaccine {vc}: booster

### body
Why: a mis-set interval produces wrong boosters.
How: vaccine {vc}, marker {w}: configure booster days; the next one is computed and shown on the dashboard.
Benchmarks: clostridial annual booster, ewes 4–6 weeks before lambing; adjust with the vet to local risk.
Ref.: Pugh & Baird (2012); WOAH.

## set.set_review_season

### title
Settings {s}: {task}

### body
Why: settings drift with management and the market.
How: in {s}, task {task}: review currency, targets, periods and the vaccine calendar each season.
Benchmarks: a review before mating and before lambing prevents most data-entry errors.
Ref.: Sargison (2008); FAO.
