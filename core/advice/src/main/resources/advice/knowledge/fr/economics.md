---
type: knowledge
lang: fr
scope: economics
---

# Dictionary

| key | text |
| --- | --- |
| th_economics | Économie |
| th_wool | Laine & tonte |
| th_milk | Lait & traite |
| wg_fine | fine |
| wg_medium | moyenne |
| wg_coarse | grossière |
| wg_stained | tachée |
| cf_feed | alimentation |
| cf_vet | vétérinaire |
| cf_labor | main-d'œuvre |
| cf_sale | vente |
| cf_purchase | achat |
| cf_subsidy | subvention |
| cf_invest | investissement |
| pt_client | client |
| pt_supplier | fournisseur |
| pt_vet | vétérinaire |
| pt_coop | coopérative |
| cur_tnd | TND |
| cur_dzd | DZD |
| cur_mad | MAD |
| cur_eur | EUR |
| prd_lamb | agneau |
| prd_cull | réforme |
| prd_wool | laine |
| prd_milk | lait |
| prd_manure | fumier |
| prd_feed | aliment |
| prd_ram | bélier |
| inv_barn | bergerie |
| eq_scale | bascule |
| inv_fence | clôture |
| inv_water | eau |
| inv_shearing | tonte |
| inv_handling | contention |
| inv_solar | solaire |
| sz_10 | 10 têtes |
| sz_30 | 30 têtes |
| sz_50 | 50 têtes |
| sz_100 | 100 têtes |
| sz_200 | 200 têtes |
| sz_500 | 500 têtes |
| sz_1000 | 1000 têtes |
| doc_invoice | facture |
| doc_receipt | reçu |
| doc_contract | contrat |
| doc_health | sanitaire |
| doc_movement | mouvement |
| doc_subsidy | subvention |
| doc_tax | fiscal |

# Templates

## econ.econ_margin_calc

### title
Marge cible : ≥ {pc} %

### body
Pourquoi : sans marge calculée, on confond chiffre d'affaires et revenu ; une exploitation peut vendre beaucoup et s'appauvrir.
Conduite : en {sy} pour un {a}, visez une marge ≥ {pc} % des recettes ; soustrayez TOUTES les charges, y compris main-d'œuvre familiale, amortissements et frais de souk.
Repères : marge = recettes − dépenses ; marge % = marge / recettes. Recettes nulles = pas de pourcentage, jamais 0 % inventé.
Exemple : 10 agneaux vendus 1 200 DT pièce mais 900 DT de charges chacun → marge réelle 300 DT, pas 1 200.
Réf. : FAO ; INRA (2018).

## econ.econ_feed_share

### title
Aliment : {pc} % du coût

### body
Pourquoi : l'aliment est le premier poste de dépense ; c'est là que se gagne ou se perd la marge, avant la génétique.
Conduite : en {sy} pour un {a}, repère ≈ {pc} % des charges ; suivez ce ratio chaque mois dans le module Économie et comparez-le à l'indice de consommation.
Repères : au-delà de 75 %, agissez sur trois leviers : prix d'achat, gaspillage à l'auge, efficacité alimentaire.
Exemple : finition à l'orge importé → achat groupé hors saison et sous-produits locaux (grignon, son) pour ramener la part sous 70 %.
Réf. : FAO ; INRA (2018).

## econ.econ_fcr_cost

### title
IC attendu : {fcr}

### body
Pourquoi : l'indice de consommation (kg MS par kg de gain) traduit directement l'efficience de l'argent dépensé en aliment.
Conduite : race {br} en {sy} → repère ≈ {fcr} ; pesez l'aliment distribué ET les refus, puis rapportez au gain mesuré sur la même période.
Repères : IC 4–6 en finition bien conduite ; au-dessus, cherchez gaspillage, ration trop fine, parasitisme ou boiteries avant de changer d'aliment.
Exemple : 6 kg MS pour 1 kg de gain à 0,6 DT/kg → 3,6 DT d'aliment par kg produit.
Réf. : NRC (2007) ; FAO.

## econ.econ_break_even

### title
Seuil de rentabilité : {br}

### body
Pourquoi : vendre sous son prix de revient, c'est financer l'acheteur ; le seuil est la limite absolue de négociation au souk.
Conduite : en {sy}, race {br}, calculez coût total de la période / kg produits (vif, carcasse ou lait) ; ce chiffre est votre plancher de prix.
Repères : incluez charges fixes (bâtiment, eau, main-d'œuvre) et non seulement l'aliment ; production nulle = seuil non calculable.
Exemple : 9 000 DT de charges pour 300 kg de gain → plancher 30 DT/kg vif : refusez 27 DT même si le marché est mou.
Réf. : FAO ; INRA (2018).

## econ.econ_cost_per_kg_gain

### title
Coût/kg gain : IC {fcr}

### body
Pourquoi : c'est l'indicateur qui relie la zootechnie à la trésorerie ; il dit si l'engraissement crée ou détruit de la valeur.
Conduite : en {sy}, race {br}, coût aliment par kg de gain ≈ IC {fcr} × prix du kg de MS ; comparez-le au prix de vente du kg vif.
Repères : si le coût dépasse le prix de vente, chaque jour d'engraissement appauvrit ; arrêtez ou changez de ration.
Exemple : IC 6 × 0,6 DT = 3,6 DT/kg de gain ; agneau vendu 30 DT/kg → marge brute confortable, à confirmer par les autres charges.
Réf. : FAO ; NRC (2007).

## econ.econ_revenue_per_ewe

### title
Revenu/brebis : {n} agneau sevré

### body
Pourquoi : la brebis est l'unité de production ; son revenu annuel résume fertilité, prolificité, survie et prix de vente.
Conduite : race {br} en {sy}, revenu ≈ {n} agneau sevré × prix moyen ; améliorez d'abord le nombre d'agneaux sevrés par brebis et par an.
Repères : une brebis vide coûte l'aliment d'une brebis productive ; la productivité numérique pèse plus que le poids individuel.
Exemple : 1,3 agneau sevré à 900 DT = 1 170 DT par brebis ; passer à 1,5 vaut plus qu'un bélier « lourd ».
Réf. : FAO ; INRA (2018).

## econ.econ_lamb_price_season

### title
Prix agneau {s} : indice {idx}

### body
Pourquoi : le prix de l'agneau est fortement saisonnier au Maghreb ; vendre au bon moment vaut souvent plus que gagner 2 kg.
Conduite : en {s}, race {br}, indice de prix ≈ {idx} (base 100) ; calez la lutte pour que la finition tombe sur la fenêtre de prix visée.
Repères : pic lié à l'Aïd et aux fêtes ; le calendrier de saillie pilote le calendrier de vente, avec 5 mois de gestation + 4–5 mois de finition.
Exemple : agneaux prêts 3 semaines avant l'Aïd → prime ; prêts 3 semaines après → décote et stock invendu.
Réf. : FAO ; INRA (2018).

## econ.econ_wool_value

### title
Laine {wg} : indice {idx}

### body
Pourquoi : la laine locale est souvent grossière et peu payée ; mal triée, elle ne couvre même pas le coût de tonte.
Conduite : grade {wg}, race {br}, indice ≈ {idx} ; triez par finesse, longueur et propreté, et constituez des lots homogènes.
Repères : jarres, taches et humidité cassent le prix ; laine fine et propre se vend en filière artisanale, grossière en tapis.
Exemple : 40 kg de laine tachée vendue en vrac → trier en 2 lots peut doubler le prix moyen sans rien produire de plus.
Réf. : FAO ; INRA (2018).

## econ.econ_milk_value

### title
Lait {ma} : {l} L/j

### body
Pourquoi : le lait de brebis est riche ; sa valeur se joue sur la transformation et la régularité, pas seulement sur le litre brut.
Conduite : {ma} de lactation en {sy}, repère ≈ {l} L/j par brebis ; négociez sur taux butyreux et protéique, et sur un volume régulier.
Repères : lait fromager ≈ 7 % TB et 5,5 % TP ; il faut environ 4–5 L pour 1 kg de fromage — la marge se gagne après la ferme.
Exemple : 100 L/semaine à 1,2 DT le litre = 120 DT ; transformés en fromage, le produit net peut être nettement supérieur.
Réf. : FAO ; INRA (2018).

## econ.econ_vet_cost_watch

### title
Santé : ≈ {pc} % du coût

### body
Pourquoi : la santé est un investissement, pas une charge subie ; mal dépensée, elle coûte deux fois (soin + perte).
Conduite : en {sy} pour un {a}, budgétez ≈ {pc} % des charges en prévention et soins ; privilégiez vaccination, quarantaine et coprologie ciblée.
Repères : un traitement de masse répété signale un problème de conduite (densité, ventilation, parasitisme), pas un manque de médicament.
Exemple : 8 % du budget en vaccins et hygiène évite souvent 20 % de pertes et de traitements curatifs.
Réf. : FAO ; Pugh & Baird (2012).

## econ.econ_mortality_cost

### title
Mortalité : {pc} % de perte

### body
Pourquoi : un animal mort emporte la totalité de sa valeur ET les charges déjà engagées ; la perte est double, jamais partielle.
Conduite : un {a} mort en {sy} = {pc} % de sa valeur perdue ; enregistrez chaque décès avec sa cause pour corriger la conduite.
Repères : la mortalité néonatale est la plus coûteuse par point (peu de charges, fort potentiel) ; au-delà de 5 %, enquêtez.
Exemple : 10 agneaux perdus sur 200 naissances = 5 % du produit annuel effacé, souvent pour un défaut de colostrum.
Réf. : FAO ; Sargison (2008).

## econ.econ_culling_economics

### title
Réforme {r} chez {a}

### body
Pourquoi : garder un animal non productif coûte l'aliment d'un animal productif ; la réforme est une décision économique, pas un aveu.
Conduite : critère {r} chez un {a} : comparez valeur de réforme immédiate et coût de maintien jusqu'au prochain cycle (aliment, soins, place).
Repères : dentition usée, mamelle perdue, boiterie chronique ou infertility répétée → réforme planifiée avant l'amaigrissement, qui déprécie la carcasse.
Exemple : brebis vide deux saisons consécutives → réformer pendant qu'elle est encore en bon état vaut mieux qu'attendre.
Réf. : Sargison (2008) ; FAO.

## econ.econ_replacement_cost

### title
Renouvellement : {pc} % du prix

### body
Pourquoi : renouveler coûte cher ; élever ses agnelles n'est rentable que si la génétique et la maîtrise sanitaire suivent.
Conduite : race {br} en {sy}, élever une agnelle coûte ≈ {pc} % du prix d'achat d'une brebis ; comparez ce coût au gain génétique attendu.
Repères : achat = risque sanitaire (quarantaine obligatoire) ; élevage maison = lignée connue et consanguinité maîtrisable.
Exemple : 20 agnelles à élever sur 100 brebis = 20 % de renouvellement : chiffrez aliment et soins avant de décider.
Réf. : Sargison (2008) ; INRA (2018).

## econ.econ_flushing_roi

### title
Flushing {bc} : +{pc} %

### body
Pourquoi : le flushing est un investissement court ; il ne se justifie que si le gain d'agneaux dépasse le coût du complément.
Conduite : NEC {bc}, race {br} → +{pc} % d'énergie 2–3 semaines avant lutte ; calculez coût du complément × brebis × jours, puis comparez à la valeur d'un agneau supplémentaire.
Repères : brebis grasses = 0 % (aucun gain attendu) ; brebis maigres = meilleur retour. Ne flusher que le lot qui en bénéficie.
Exemple : 100 brebis maigres, +20 % d'énergie 3 semaines → quelques agneaux de plus peuvent rembourser largement l'orge.
Réf. : INRA (2018) ; FAO.

## econ.econ_feed_budget_season

### title
Budget : {kg} kg MS/j

### body
Pourquoi : la rupture d'aliment en saison sèche casse la croissance et coûte plus cher que le stock lui-même.
Conduite : en {sy}, {w} : ≈ {kg} kg MS/j/tête ; multipliez par l'effectif et le nombre de jours pour dimensionner le stock saisonnier.
Repères : ajoutez 10–15 % de marge (gaspillage, refus, variation d'ingestion) et convertissez MS en kg tel quel selon l'aliment.
Exemple : 100 brebis × 1,5 kg × 90 jours = 13,5 t de MS à sécuriser avant l'été, pas à acheter au prix fort en août.
Réf. : FAO ; INRA (2018).

## econ.econ_stock_valuation

### title
Stock : valoriser ({a})

### body
Pourquoi : un stock mal valorisé fausse la marge, le bilan et parfois la demande de crédit ; la méthode doit être stable.
Conduite : en {sy} pour un {a}, valorisez au coût d'acquisition ou au prix de marché, jamais les deux ; documentez la méthode choisie.
Repères : même méthode d'une année à l'autre ; un aliment acheté à des prix différents se valorise au coût moyen pondéré.
Exemple : 5 t d'orge achetées à 0,5 et 0,7 DT/kg → coût moyen ≈ 0,6 DT/kg, pas 0,7 « par prudence ».
Réf. : FAO ; INRA (2018).

## econ.econ_cash_flow_timing

### title
Trésorerie {s} : {cf}

### body
Pourquoi : une exploitation rentable peut mourir d'un creux de trésorerie ; les charges précèdent souvent les recettes de plusieurs mois.
Conduite : en {s}, poste {cf} : datez chaque entrée et sortie et projetez le solde mois par mois jusqu'au pic de ventes.
Repères : aliment et soins en continu, recettes concentrées (Aïd, réformes) ; le creux se situe juste avant la fenêtre de prix.
Exemple : acheter l'orge de finition 2 mois avant l'Aïd suppose une avance de trésorerie ou un accord fournisseur écrit.
Réf. : FAO ; INRA (2018).

## econ.econ_partner_terms

### title
Partenaire {pt} : {d} j

### body
Pourquoi : les délais de paiement sont un crédit invisible ; mal négociés, ils transfèrent votre trésorerie au partenaire.
Conduite : partenaire {pt}, {w} : délai ≈ {d} jours ; écrivez les conditions (montant, échéance, pénalité) avant la livraison.
Repères : un fournisseur payé tard répercute le coût sur le prix ; un client qui paie tard vous fait financer son stock.
Exemple : vente d'agneaux à un intermédiaire payable à 30 jours → exigez un acompte ou un écrit daté, jamais une promesse orale.
Réf. : FAO ; Sargison (2008).

## econ.econ_currency_consistency

### title
Devise {cur} : ne pas mixer

### body
Pourquoi : additionner des dinars et des euros produit un chiffre faux ; la devise est une donnée, pas un détail d'affichage.
Conduite : devise {cur}, {w} : une seule devise active par exploitation ; convertissez les montants étrangers à un taux daté et conservé.
Repères : changer de devise ne convertit pas l'historique ; le dinar tunisien se compte à 3 décimales, DZD et MAD à 2.
Exemple : aliment acheté en euros puis revendu en dinars → enregistrez le taux du jour, sinon la marge calculée n'a aucun sens.
Réf. : FAO ; INRA (2018).

## econ.econ_price_record

### title
Prix {prd} : tracer

### body
Pourquoi : sans prix enregistrés, aucune marge n'est calculable et toute négociation se fait à l'aveugle.
Conduite : produit {prd} en {sy} : notez date, prix, unité, quantité et partenaire à chaque transaction, le jour même.
Repères : l'unité compte autant que le prix (kg vif ≠ kg carcasse ≠ litre) ; un prix sans unité est inutilisable.
Exemple : relever le prix du souk chaque semaine crée votre propre référence saisonnière, plus fiable qu'un bruit de marché.
Réf. : FAO ; INRA (2018).

## econ.econ_investment_payback

### title
Investir {inv} : ≤ {y} ans

### body
Pourquoi : un équipement ne se justifie pas par le confort mais par le gain mesurable qu'il apporte chaque année.
Conduite : investissement {inv} en {sy} : visez un retour ≤ {y} ans ; divisez le coût total par le gain annuel (main-d'œuvre, gaspillage, pertes évitées).
Repères : un équipement sous-utilisé ne se rembourse jamais ; pesez l'usage réel, pas l'usage espéré.
Exemple : une bascule qui évite 5 % d'erreur de poids sur 200 agneaux se rembourse souvent en une à deux saisons.
Réf. : FAO ; INRA (2018).

## econ.econ_scale_economy

### title
Taille {sz} : coût fixe

### body
Pourquoi : agrandir dilue les charges fixes mais multiplie les risques ; la taille optimale n'est pas la taille maximale.
Conduite : en {sy}, troupeau de {sz} : calculez le coût fixe par tête et comparez-le au gain de marge par tête supplémentaire.
Repères : au-delà d'un seuil, main-d'œuvre, densité et pression sanitaire annulent l'économie d'échelle.
Exemple : passer de 50 à 200 brebis sans abreuvoir ni couloir supplémentaire → économies annulées par maladies et retards.
Réf. : FAO ; INRA (2018).

## econ.econ_risk_buffer

### title
Réserve : {mo} mois

### body
Pourquoi : sécheresse, épizootie ou mévente ne préviennent pas ; sans réserve, on vend au pire moment.
Conduite : en {sy}, {w} : constituez ≈ {mo} mois de charges en trésorerie disponible, distincte du capital d'exploitation.
Repères : la réserve se reconstitue après chaque pic de ventes, pas après chaque dépense imprévue.
Exemple : trois mois de charges permettent de  refuser un prix bas en automne et d'attendre la fenêtre de l'Aïd.
Réf. : FAO ; Sargison (2008).

## econ.econ_subsidy_check

### title
Subvention : {doc}

### body
Pourquoi : une aide non demandée est une marge perdue ; l'administration paie sur dossier, pas sur intention.
Conduite : document {doc} en {sy} : vérifiez éligibilité, pièces exigées et date limite avant de déposer ; conservez une copie datée.
Repères : les dossiers incomplets sont rejetés ; factures, registre sanitaire et identification doivent être cohérents entre eux.
Exemple : appui à l'orge ou à l'équipement → un dossier déposé hors délai vaut zéro, même si l'exploitation est éligible.
Réf. : FAO ; INRA (2018).

## econ.econ_benchmark_caution

### title
Comparer {br} / {sy}

### body
Pourquoi : comparer ses coûts à ceux d'un autre système conduit à de mauvaises décisions et à un découragement injustifié.
Conduite : race {br} en {sy} : comparez uniquement à des références de même système, même race et même saison.
Repères : le pastoral a peu de charges d'aliment mais une croissance lente ; le feedlot l'inverse. Les deux peuvent être rentables.
Exemple : un IC de 6 en parcours n'est pas un échec face à 4,5 en feedlot : les coûts d'aliment ne sont pas comparables.
Réf. : INRA (2018) ; FAO.
