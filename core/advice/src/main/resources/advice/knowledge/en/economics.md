---
type: knowledge
lang: en
scope: economics
---

# Dictionary

| key | text |
| --- | --- |
| th_economics | Economics |
| th_wool | Wool & shearing |
| th_milk | Milk & milking |
| wg_fine | fine |
| wg_medium | medium |
| wg_coarse | coarse |
| wg_stained | stained |
| cf_feed | feed |
| cf_vet | veterinary |
| cf_labor | labour |
| cf_sale | sale |
| cf_purchase | purchase |
| cf_subsidy | subsidy |
| cf_invest | investment |
| pt_client | client |
| pt_supplier | supplier |
| pt_vet | veterinarian |
| pt_coop | cooperative |
| cur_tnd | TND |
| cur_dzd | DZD |
| cur_mad | MAD |
| cur_eur | EUR |
| prd_lamb | lamb |
| prd_cull | cull |
| prd_wool | wool |
| prd_milk | milk |
| prd_manure | manure |
| prd_feed | feed |
| prd_ram | ram |
| inv_barn | barn |
| eq_scale | scale |
| inv_fence | fence |
| inv_water | water |
| inv_shearing | shearing |
| inv_handling | handling |
| inv_solar | solar |
| sz_10 | 10 head |
| sz_30 | 30 head |
| sz_50 | 50 head |
| sz_100 | 100 head |
| sz_200 | 200 head |
| sz_500 | 500 head |
| sz_1000 | 1000 head |
| doc_invoice | invoice |
| doc_receipt | receipt |
| doc_contract | contract |
| doc_health | health |
| doc_movement | movement |
| doc_subsidy | subsidy |
| doc_tax | tax |

# Templates

## econ.econ_margin_calc

### title
Margin target: ≥ {pc}%

### body
Why: without a computed margin, turnover is mistaken for income; a farm can sell a lot and still grow poorer.
How: in {sy} for a {a}, aim for margin ≥ {pc}% of income; subtract ALL costs, including family labour, depreciation and market fees.
Benchmarks: margin = income − expenses; margin % = margin / income. Zero income means no percentage, never an invented 0%.
Example: 10 lambs sold at 1,200 each but 900 of costs each → real margin 300, not 1,200.
Ref.: FAO; INRA (2018).

## econ.econ_feed_share

### title
Feed: {pc}% of cost

### body
Why: feed is the largest cost item; margin is won or lost there, ahead of genetics.
How: in {sy} for a {a}, benchmark ≈ {pc}% of expenses; track the ratio monthly in the Economics module and read it alongside the feed conversion ratio.
Benchmarks: above 75%, act on three levers: purchase price, trough waste, feed efficiency.
Example: finishing on imported barley → grouped off-season buying and local by-products (olive cake, bran) to bring the share below 70%.
Ref.: FAO; INRA (2018).

## econ.econ_fcr_cost

### title
Expected FCR: {fcr}

### body
Why: the feed conversion ratio (kg DM per kg gain) translates directly into how efficiently money is spent on feed.
How: breed {br} in {sy} → benchmark ≈ {fcr}; weigh feed offered AND refusals, then relate them to gain measured over the same period.
Benchmarks: FCR 4–6 in well-run finishing; above that, look for waste, too-fine ration, parasites or lameness before changing feed.
Example: 6 kg DM per kg gain at 0.6/kg → 3.6 of feed per kg produced.
Ref.: NRC (2007); FAO.

## econ.econ_break_even

### title
Break-even price: {br}

### body
Why: selling below cost means financing the buyer; the break-even is the absolute floor of any market negotiation.
How: in {sy}, breed {br}, compute total period cost / kg produced (live, carcass or milk); that figure is your price floor.
Benchmarks: include fixed costs (building, water, labour), not feed alone; zero production means no computable threshold.
Example: 9,000 of costs for 300 kg of gain → floor 30/kg live: refuse 27 even in a slack market.
Ref.: FAO; INRA (2018).

## econ.econ_cost_per_kg_gain

### title
Cost/kg gain: FCR {fcr}

### body
Why: this indicator links zootechnics to cash; it says whether fattening creates or destroys value.
How: in {sy}, breed {br}, feed cost per kg gain ≈ FCR {fcr} × price per kg DM; compare it with the live-weight sale price.
Benchmarks: if cost exceeds sale price, every extra fattening day impoverishes; stop or change the ration.
Example: FCR 6 × 0.6 = 3.6/kg gain; lamb sold at 30/kg → comfortable gross margin, to be confirmed against other costs.
Ref.: FAO; NRC (2007).

## econ.econ_revenue_per_ewe

### title
Revenue/ewe: {n} weaned lamb

### body
Why: the ewe is the production unit; her yearly income summarises fertility, prolificacy, survival and sale price.
How: breed {br} in {sy}, revenue ≈ {n} weaned lamb × average price; improve weaned lambs per ewe per year first.
Benchmarks: an open ewe eats like a productive one; numerical productivity outweighs individual weight.
Example: 1.3 weaned lambs at 900 = 1,170 per ewe; moving to 1.5 is worth more than a heavier sire.
Ref.: FAO; INRA (2018).

## econ.econ_lamb_price_season

### title
Lamb price {s}: index {idx}

### body
Why: lamb prices are strongly seasonal in the Maghreb; selling at the right time often beats gaining 2 kg.
How: in {s}, breed {br}, price index ≈ {idx} (base 100); schedule mating so finishing lands in the target price window.
Benchmarks: peak around Eid and festivals; the mating calendar drives the sale calendar, with 5 months gestation plus 4–5 months finishing.
Example: lambs ready 3 weeks before Eid → premium; ready 3 weeks after → discount and unsold stock.
Ref.: FAO; INRA (2018).

## econ.econ_wool_value

### title
Wool {wg}: index {idx}

### body
Why: local wool is often coarse and poorly paid; unsorted, it may not even cover shearing cost.
How: grade {wg}, breed {br}, index ≈ {idx}; sort by fineness, length and cleanliness and build uniform lots.
Benchmarks: kemp, stains and moisture break the price; fine clean wool sells to craft channels, coarse to carpets.
Example: 40 kg of stained wool sold in bulk → sorting into 2 lots can double the mean price with no extra production.
Ref.: FAO; INRA (2018).

## econ.econ_milk_value

### title
Milk {ma}: {l} L/d

### body
Why: ewe milk is rich; its value lies in processing and consistency, not only in the raw litre.
How: {ma} of lactation in {sy}, benchmark ≈ {l} L/d per ewe; negotiate on fat and protein content and on a steady volume.
Benchmarks: cheese milk ≈ 7% fat and 5.5% protein; about 4–5 L per kg of cheese — margin is earned after the farm.
Example: 100 L/week at 1.2 per litre = 120; processed into cheese, net product can be substantially higher.
Ref.: FAO; INRA (2018).

## econ.econ_vet_cost_watch

### title
Health: ≈ {pc}% of cost

### body
Why: health is an investment, not a suffered cost; badly spent it costs twice (treatment plus loss).
How: in {sy} for a {a}, budget ≈ {pc}% of expenses on prevention and care; prioritise vaccination, quarantine and targeted faecal counts.
Benchmarks: repeated mass treatment signals a management fault (density, ventilation, parasites), not a shortage of medicine.
Example: 8% of budget on vaccines and hygiene often avoids 20% of losses and curative treatments.
Ref.: FAO; Pugh & Baird (2012).

## econ.econ_mortality_cost

### title
Mortality: {pc}% loss

### body
Why: a dead animal takes its whole value AND the costs already spent; the loss is double, never partial.
How: a {a} dying in {sy} = {pc}% of its value lost; record every death with its cause to correct management.
Benchmarks: neonatal mortality is the costliest per point (few costs, high potential); above 5%, investigate.
Example: 10 lambs lost out of 200 births = 5% of yearly product erased, often for a colostrum failure.
Ref.: FAO; Sargison (2008).

## econ.econ_culling_economics

### title
Cull {r} in {a}

### body
Why: keeping an unproductive animal costs the feed of a productive one; culling is an economic decision, not an admission.
How: criterion {r} in a {a}: compare immediate salvage value with the cost of keeping to the next cycle (feed, care, space).
Benchmarks: worn teeth, lost udder, chronic lameness or repeated infertility → planned culling before thinning devalues the carcass.
Example: ewe open two seasons running → cull while still in good condition rather than wait.
Ref.: Sargison (2008); FAO.

## econ.econ_replacement_cost

### title
Replacement: {pc}% of price

### body
Why: replacement is expensive; rearing your own ewe lambs pays only if genetics and health control follow.
How: breed {br} in {sy}, rearing a ewe lamb costs ≈ {pc}% of buying a ewe; compare that cost with the expected genetic gain.
Benchmarks: purchase = health risk (quarantine mandatory); home rearing = known lineage and manageable inbreeding.
Example: 20 ewe lambs to rear for 100 ewes = 20% replacement: cost feed and care before deciding.
Ref.: Sargison (2008); INRA (2018).

## econ.econ_flushing_roi

### title
Flushing {bc}: +{pc}%

### body
Why: flushing is a short investment; it is justified only if extra lambs outweigh supplement cost.
How: BCS {bc}, breed {br} → +{pc}% energy for 2–3 weeks pre-mating; compute supplement cost × ewes × days, then compare with the value of one extra lamb.
Benchmarks: fat ewes = 0% (no expected gain); thin ewes = best return. Flush only the group that benefits.
Example: 100 thin ewes, +20% energy for 3 weeks → a few extra lambs can widely repay the barley.
Ref.: INRA (2018); FAO.

## econ.econ_feed_budget_season

### title
Budget: {kg} kg DM/d

### body
Why: running out of feed in the dry season breaks growth and costs more than the stock itself.
How: in {sy}, {w}: ≈ {kg} kg DM/d/head; multiply by headcount and days to size the seasonal stock.
Benchmarks: add 10–15% margin (waste, refusals, intake variation) and convert DM to as-fed kg per feed.
Example: 100 ewes × 1.5 kg × 90 days = 13.5 t DM to secure before summer, not to buy at peak price in August.
Ref.: FAO; INRA (2018).

## econ.econ_stock_valuation

### title
Stock: value it ({a})

### body
Why: badly valued stock skews margin, balance sheet and sometimes credit applications; the method must be stable.
How: in {sy} for a {a}, value at acquisition cost or market price, never both; document the chosen method.
Benchmarks: same method year after year; feed bought at different prices is valued at weighted average cost.
Example: 5 t of barley bought at 0.5 and 0.7/kg → mean cost ≈ 0.6/kg, not 0.7 to be safe.
Ref.: FAO; INRA (2018).

## econ.econ_cash_flow_timing

### title
Cash {s}: {cf}

### body
Why: a profitable farm can die of a cash trough; costs often precede income by months.
How: in {s}, item {cf}: date every inflow and outflow and project the balance month by month to the sales peak.
Benchmarks: feed and care are continuous, income is concentrated (Eid, culls); the trough sits just before the price window.
Example: buying finishing barley 2 months before Eid requires an advance or a written supplier agreement.
Ref.: FAO; INRA (2018).

## econ.econ_partner_terms

### title
Partner {pt}: {d} d

### body
Why: payment terms are invisible credit; badly negotiated they transfer your cash to the partner.
How: partner {pt}, {w}: term ≈ {d} days; write down conditions (amount, due date, penalty) before delivery.
Benchmarks: a supplier paid late passes the cost into the price; a client paying late makes you finance his stock.
Example: lambs sold to a middleman payable in 30 days → require a deposit or a dated written note, never an oral promise.
Ref.: FAO; Sargison (2008).

## econ.econ_currency_consistency

### title
Currency {cur}: don't mix

### body
Why: adding dinars and euros produces a false figure; currency is data, not a display detail.
How: currency {cur}, {w}: one active currency per farm; convert foreign amounts at a dated, stored rate.
Benchmarks: changing currency does not convert history; the Tunisian dinar uses 3 decimals, DZD and MAD use 2.
Example: feed bought in euros then sold in dinars → record the day's rate, otherwise the computed margin is meaningless.
Ref.: FAO; INRA (2018).

## econ.econ_price_record

### title
Price {prd}: log it

### body
Why: without recorded prices no margin is computable and every negotiation is blind.
How: product {prd} in {sy}: record date, price, unit, quantity and partner at each transaction, the same day.
Benchmarks: the unit matters as much as the price (kg live ≠ kg carcass ≠ litre); a price without a unit is unusable.
Example: logging the market price weekly builds your own seasonal reference, more reliable than market rumour.
Ref.: FAO; INRA (2018).

## econ.econ_investment_payback

### title
Invest {inv}: ≤ {y} yr

### body
Why: equipment is justified by measurable yearly gain, not by comfort.
How: investment {inv} in {sy}: target payback ≤ {y} years; divide total cost by yearly gain (labour, waste, avoided losses).
Benchmarks: under-used equipment never pays back; weigh real use, not hoped-for use.
Example: a scale avoiding 5% weight error on 200 lambs often pays back within one or two seasons.
Ref.: FAO; INRA (2018).

## econ.econ_scale_economy

### title
Size {sz}: fixed cost

### body
Why: growing dilutes fixed costs but multiplies risk; optimal size is not maximum size.
How: in {sy}, flock of {sz}: compute fixed cost per head and compare with the extra margin per additional head.
Benchmarks: beyond a threshold, labour, density and disease pressure cancel the scale economy.
Example: going from 50 to 200 ewes without extra drinker or race → savings cancelled by disease and lags.
Ref.: FAO; INRA (2018).

## econ.econ_risk_buffer

### title
Reserve: {mo} months

### body
Why: drought, outbreak or poor sales give no warning; without reserve you sell at the worst moment.
How: in {sy}, {w}: build ≈ {mo} months of expenses as available cash, separate from working capital.
Benchmarks: the reserve is rebuilt after each sales peak, not after each unexpected expense.
Example: three months of expenses let you refuse a low autumn price and wait for the Eid window.
Ref.: FAO; Sargison (2008).

## econ.econ_subsidy_check

### title
Subsidy: {doc}

### body
Why: an unclaimed aid is lost margin; administrations pay on files, not intentions.
How: document {doc} in {sy}: check eligibility, required papers and deadline before submitting; keep a dated copy.
Benchmarks: incomplete files are rejected; invoices, health register and identification must be mutually consistent.
Example: barley or equipment support → a file submitted late is worth zero even if the farm is eligible.
Ref.: FAO; INRA (2018).

## econ.econ_benchmark_caution

### title
Compare {br} / {sy}

### body
Why: comparing your costs with another system leads to wrong decisions and unjustified discouragement.
How: breed {br} in {sy}: compare only with references of the same system, breed and season.
Benchmarks: pastoral has low feed cost but slow growth; feedlot is the reverse. Both can be profitable.
Example: an FCR of 6 on range is not a failure against 4.5 in a feedlot: feed costs are not comparable.
Ref.: INRA (2018); FAO.
