---
type: knowledge
lang: fr
scope: growth
---

# Dictionary

| key | text |
| --- | --- |
| th_gmq | GMQ & pesées |
| th_economics | Économie |
| cal_zero | tare à zéro |
| cal_weight | poids étalon connu |
| cal_level | niveau et stabilité |
| cal_platform | plateau antidérapant |
| cal_battery | batterie et alimentation |
| cal_clean | propreté du plateau |
| cal_record | consignation du contrôle |
| la_d7 | 7 jours |
| la_d14 | 14 jours |
| la_d21 | 21 jours |
| la_d30 | 30 jours |
| la_d45 | 45 jours |
| la_d60 | 60 jours |
| la_d75 | 75 jours |
| st_starter | démarrage |
| st_grower | croissance |
| st_finisher | finition |
| st_replacer | lait de remplacement |
| fd_concentrate | le concentré stimule les papilles |
| fd_hay | le foin fin entretient la motricité |
| fd_straw | la paille seule ne développe pas le rumen |
| fd_silage | l'ensilage bien conservé complète la ration |
| sf_feed | un changement d'aliment |
| sf_lot | un changement de lot |
| sf_transport | un transport |
| sf_vaccine | une vaccination |
| uc_ammonium | chlorure d'ammonium |
| uc_salt | sel en libre accès |
| uc_water | eau permanente |
| uc_ratio | ratio Ca:P corrigé |
| cu_sheep | minéral ovin ≤ 15 ppm Cu |
| cu_cattle | jamais d'aliment bovin (cuivre toxique) |
| cu_pig | jamais d'aliment porcin |
| cu_poultry | jamais d'aliment volaille |
| rg_low | carencée |
| rg_ok | correcte |
| rg_high | excédentaire |
| rg_unknown | inconnue |
| ag_d30 | 30 jours |
| ag_d60 | 60 jours |
| ag_d90 | 90 jours |
| ag_d120 | 120 jours |
| ag_d150 | 150 jours |
| ag_d180 | 180 jours |
| ag_d240 | 240 jours |

# Templates

## growth.adg_target

### title
GMQ cible : {g} kg/j

### body
Pourquoi : le GMQ est le premier indicateur de santé et de rentabilité ; un retard se paie en semaines de retard à la vente.
Conduite : race {br} en {sy}, visez ≈ {g} kg/j (ordre de grandeur) ; pesez à intervalle fixe, même heure, avant le repas.
Repères : sous la cible, vérifiez d'abord énergie ingérée, parasites et densité avant la génétique ; un GMQ négatif = alerte immédiate.
Exemple : agneaux Ouled Djellal en finition Aïd → 250–300 g/j attendus avec orge + foin à volonté.
Réf. : NRC (2007) ; INRA (2018).

## growth.weigh_interval

### title
Peser tous les {d} j

### body
Pourquoi : une pesée isolée ne dit rien ; c'est la série qui révèle un décrochage avant qu'il coûte cher.
Conduite : {a} en {sy} → tous les {d} jours environ ; notez date, poids et stade dans le module Croissance.
Repères : deux pesées minimum pour un GMQ ; intervalle trop court = bruit (remplissage digestif), trop long = retard détecté tard.
Exemple : lot d'agneaux sevrés pesé le 1er et le 15 → GMQ calculé, tri des retardataires pour un lot de rattrapage.
Réf. : Sargison (2008) ; FAO.

## growth.weigh_conditions

### title
Pesée : mêmes conditions

### body
Pourquoi : le contenu digestif peut déplacer le poids de plusieurs kilos ; comparer des pesées hétérogènes fabrique de faux GMQ.
Conduite : {c} en {s}, pesez à heure fixe, avant repas et eau, même bascule, même contention.
Repères : variation de remplissage ≈ {pc} % du poids vif ; un écart brut supérieur doit être vérifié avant conclusion.
Exemple : pesée après 6 h de parcours sec vs après abreuvement → jusqu'à 2 kg d'écart sur une brebis de 50 kg.
Réf. : Sargison (2008) ; INRA (2018).

## growth.scale_calibration

### title
Bascule : {cal}

### body
Pourquoi : une bascule déréglée fausse GMQ, objectifs, prix de vente et doses médicamenteuses calculées au poids.
Conduite : contrôle {cal} en {sy} avant chaque série ; vérifiez avec un poids étalon connu (20–50 kg) et notez l'écart.
Repères : écart > 1 % → recalage ou réparation ; plateau propre, stable, antidérapant, batterie suffisante.
Exemple : bascule de souk → contrôlez-la le matin avec un poids certifié avant toute transaction.
Réf. : FAO ; Sargison (2008).

## growth.wean_curve

### title
Sevrage attendu : {kg} kg

### body
Pourquoi : le poids au sevrage résume le lait maternel et le démarrage ; c'est le premier carrefour de carrière de l'agneau.
Conduite : race {br}, portée {li} → repère ≈ {kg} kg ; comparez au réel pour juger la mère et le creep feeding.
Repères : les multiples pèsent 10–20 % de moins que les simples ; un écart plus grand signale un déficit de lait ou de starter.
Exemple : agneau D'man triplé → starter dès 10–14 jours pour compenser le lait limité de la mère.
Réf. : INRA (2018) ; NRC (2007).

## growth.creep_feeding

### title
Creep : {g} g/j

### body
Pourquoi : le starter précoce développe les papilles ruminales et prépare un sevrage sans chute de croissance.
Conduite : à {la}, portée {li}, cible ≈ {g} g/j (0 = lait maternel seul, ne pas forcer) ; nourrisseur sélectif inaccessible aux brebis, eau propre dès 7 jours.
Repères : introduisez vers 10–14 jours, renouvellez le refus chaque jour, aliment appétent à 18 % MAT.
Exemple : triplés D'man → creep indispensable : le lait de la mère ne couvre pas trois agneaux.
Réf. : NRC (2007) ; INRA (2018).

## growth.starter_protein

### title
{st} : {cp} % MAT

### body
Pourquoi : la protéine limite la croissance musculaire et l'immunité du jeune ; l'énergie seule ne suffit pas.
Conduite : aliment {st} chez un {a} → ≈ {cp} % de MAT en MS ; transition sur 10–14 jours à chaque changement.
Repères : démarrage 18 %, croissance 16 %, finition 14 %, lait de remplacement 24–26 % ; au-delà, coût inutile et rejets azotés.
Exemple : agneaux de finition à l'orge (11 % MAT) → complément protéique (son, féverole) pour atteindre 14 %.
Réf. : NRC (2007) ; INRA (2018).

## growth.rumen_development

### title
Rumen : rôle de {fd}

### body
Pourquoi : l'agneau naît avec un rumen non fonctionnel ; sa maturation conditionne le sevrage et toute la vie productive.
Conduite : chez le {a}, {fd} ; proposez concentré et eau dès 7 jours, foin fin propre en complément.
Repères : les acides gras volatils (butyrate) issus du concentré stimulent les papilles ; la paille seule ne suffit pas.
Exemple : sevrer à 60–90 jours seulement si l'agneau mange ≥ 200 g/j de starter depuis 2 semaines.
Réf. : NRC (2007) ; INRA (2018).

## growth.water_lambs

### title
Eau : {l} L/j

### body
Pourquoi : sans eau, pas d'ingestion de starter ni de développement ruminal ; la déshydratation tue vite en climat chaud.
Conduite : {a} en {s} → ≈ {l} L/j d'eau propre (ordre de grandeur) ; abreuvoir bas (30–35 cm), nettoyé, à l'ombre.
Repères : eau dès 7 jours ; en été maghrébin, besoins × 1,5 ; contrôlez débit et propreté quotidiennement.
Exemple : agneaux sevrés en août → eau fraîche permanente : la consommation de concentré chute si l'eau tiédit.
Réf. : NRC (2007) ; Merck Veterinary Manual.

## growth.weaning_stress

### title
Sevrage : éviter {sf}

### body
Pourquoi : le sevrage cumule stress nutritionnel, social et immunitaire ; chaque stress supplémentaire ouvre la porte aux maladies.
Conduite : au {d} autour du sevrage, ne cumulez pas {sf} ; gardez le même aliment 2 semaines, lots stables, manipulation douce.
Repères : un seul changement à la fois ; surveillez GMQ et toux/diarrhée 7–10 jours après.
Exemple : sevrer, transporter et vacciner le même jour → chute de GMQ et pneumonie quasi garanties.
Réf. : Sargison (2008) ; FAWC.

## growth.weaning_criteria

### title
Sevrer à {g} g/j d'aliment

### body
Pourquoi : sevrer sur l'âge seul expose au retard de croissance ; c'est l'ingestion réelle de starter qui valide le sevrage.
Conduite : race {br} en {sy} → sevrer quand l'agneau mange ≥ {g} g/j de concentré depuis 1–2 semaines et pèse 2,5–3 × son poids de naissance.
Repères : âge indicatif 60–90 jours selon système ; rumen fonctionnel = starter + eau + foin.
Exemple : agneau Barbarin de 45 jours à 80 g/j → attendre : sevrer maintenant, c'est 2 semaines de retard.
Réf. : INRA (2018) ; NRC (2007).

## growth.fcr_target

### title
IC attendu : {fcr}

### body
Pourquoi : l'indice de consommation (kg MS/kg gain) est le premier poste de coût en engraissement ; chaque point pèse sur la marge.
Conduite : {sy}, race {br} → repère ≈ {fcr} ; au-dessus, vérifiez densité énergétique, gaspillage, parasites et boiteries.
Repères : IC 4–6 en finition intensive ; feedlot bien conduit < 5 ; pesez aliment distribué et refus.
Exemple : orge ad libitum sans fibre → acidose, IC dégradé : ajoutez foin et fractionnez.
Réf. : NRC (2007) ; FAO.

## growth.feed_cost_share

### title
Aliment : {pc} % du coût

### body
Pourquoi : l'aliment domine le coût de production ; c'est le levier n°1 de marge, avant la génétique et le sanitaire.
Conduite : en {sy} pour un {a}, repère ≈ {pc} % des dépenses ; suivez ce ratio mensuellement dans le module Économie.
Repères : au-delà de 75 %, renégociez l'achat, réduisez le gaspillage (mangeoire, hauteur, granulométrie) et contrôlez l'IC.
Exemple : finition Aïd à l'orge importé → achat groupé hors saison et sous-produits locaux (grignon, son) pour baisser la facture.
Réf. : FAO ; INRA (2018).

## growth.acidosis_prevention

### title
Transition {d} : +{pc} %

### body
Pourquoi : le rumen s'adapte en 2–3 semaines ; un concentré brutal fait chuter le pH → acidose, fourbure, mortalité.
Conduite : au {d} de transition en {sy}, n'augmentez le concentré que de {pc} %/jour ; fibre longue à volonté, eau permanente.
Repères : pH ruminal < 5,5 = acidose subaiguë ; refus, diarrhée grise, boiterie → stoppez la hausse, bicarbonate sur avis vétérinaire.
Exemple : agneaux de souk mis à l'orge pure dès l'arrivée → décès en 48–72 h ; transition 14 jours obligatoire.
Réf. : NRC (2007) ; Pugh & Baird (2012).

## growth.fiber_minimum

### title
NDF minimum : {ndf} %

### body
Pourquoi : la fibre entretient rumination, pH et santé du pied ; trop peu de NDF = acidose et fourbure même avec un bon GMQ.
Conduite : {c} en {sy} → gardez ≥ {ndf} % de NDF en MS ; foin ou paille longue toujours disponible, concentré fractionné.
Repères : mouture trop fine (< 2–3 mm) ne compte pas comme fibre efficace ; refus triés = signal de ration déséquilibrée.
Exemple : feedlot à 80 % orge concassé fin → ajoutez 15–20 % de foin haché long pour sauver le rumen.
Réf. : NRC (2007) ; INRA (2018).

## growth.ca_p_ratio

### title
Ca:P : viser 1,5–2

### body
Pourquoi : un ratio Ca:P inversé (trop de phosphore) fabrique des calculs urinaires chez les mâles et fragilise le squelette.
Conduite : ratio actuel {r} pour {c} → cible 1,5–2:1 ; corrigez avec calcium (carbonate) si < 1,5, surtout sur rations orge/son riches en P.
Repères : plage acceptable 1,2–2,5 ; au-delà de 2,5, vérifiez les apports ; eau et sel permanents.
Exemple : agneaux mâles à l'orge + son (Ca:P ≈ 0,3) → carbonate de calcium 1–2 % de la ration, avis vétérinaire.
Réf. : NRC (2007) ; Merck Veterinary Manual.

## growth.urolithiasis

### title
Calculs : {uc}

### body
Pourquoi : les calculs urinaires bloquent l'urètre des mâles engraissés ; c'est douloureux, souvent mortel et largement évitable.
Conduite : mesure {uc} chez un {a} ; chlorure d'ammonium ≈ {pc} % de la MS, Ca:P ≥ 1,5, eau propre permanente, sel en libre accès.
Repères : efforts urinaires, gouttes de sang, ventre tendu = urgence vétérinaire ; castration très précoce et concentré fin augmentent le risque.
Exemple : feedlot d'agneaux mâles à l'orge → NH4Cl préventif et eau tiédie en hiver pour soutenir la boisson.
Réf. : Pugh & Baird (2012) ; Merck Veterinary Manual.

## growth.copper_safety

### title
Cuivre : {cu}

### body
Pourquoi : le mouton accumule le cuivre dans le foie ; un excès déclenche une crise hémolytique mortelle, parfois des semaines après l'erreur.
Conduite : pour {c}, {cu} ; n'utilisez QUE des aliments et minéraux ovins (≤ 15 ppm Cu).
Repères : besoins ≈ 5–10 mg/kg MS ; toxicité possible au-delà de 25 mg/kg MS selon race et durée ; ictère, urines porto = urgence.
Exemple : minéral bovin « dépannage » sur agneaux → intoxication retardée : jamais d'aliment d'une autre espèce.
Réf. : NRC (2007) ; Merck Veterinary Manual.

## growth.selenium_vite

### title
Sélénium : zone {rg}

### body
Pourquoi : Se et vitamine E protègent le muscle ; la carence donne myopathie blanche et mortalité néonatale, l'excès est toxique.
Conduite : zone {rg}, {a} → repère ≈ {mg} mg Se/kg MS ; toute complémentation sur avis vétérinaire (analyse sang/fourrage).
Repères : marge étroite : au-delà de ≈ 5 mg/kg MS, toxicité ; raideur, agneaux blancs morts à 2–6 semaines = suspicion de carence.
Exemple : parcours du Maghreb semi-aride souvent carencés → injection Se/E des agneaux à la naissance selon protocole vétérinaire.
Réf. : NRC (2007) ; Pugh & Baird (2012).

## growth.coccidiosis

### title
Coccidiose : {w} semaines

### body
Pourquoi : les coccidies détruisent l'intestin des jeunes en lot ; diarrhée sombre, retard de GMQ et mortalité à la clé.
Conduite : {a} en {sy} → vigilance ≈ {w} semaines après stress/entrée en lot ; litière sèche, densité réduite, abreuvoirs surélevés (crottes).
Repères : diarrhée sanglante ou noire = coprologie + traitement sur prescription (diclazuril, toltrazuril) ; pas de traitement de masse aveugle.
Exemple : agneaux sevrés entassés en hiver → 3 cas en 48 h : isoler, assécher, traiter le lot sur avis vétérinaire.
Réf. : Pugh & Baird (2012) ; Merck Veterinary Manual.

## growth.parasite_growth

### title
Parasites : −{pc} % GMQ

### body
Pourquoi : les strongles volent jusqu'à un cinquième du GMQ sans signe spectaculaire ; c'est une perte invisible mais massive.
Conduite : {a} en {s} → perte potentielle ≈ {pc} % ; coprologie ciblée (5–10 animaux), FAMACHA, traitement sélectif, pas de vermifugation systématique.
Repères : garder un refugia ralentit la résistance ; maigreur + œil pâle = traiter ce jour.
Exemple : anténaires sur parcours irrigué en été → OPG élevé : traiter les parasités, laisser les sains en refugia.
Réf. : Sargison (2008) ; Merck Veterinary Manual.

## growth.compensatory_growth

### title
Rattrapage : {w} semaines

### body
Pourquoi : après restriction (sécheresse, parcours maigre), le rumen et le foie sont fragiles ; réalimenter brutalement tue (acidose, œdème).
Conduite : NEC {bc}, race {br} → fenêtre de rattrapage ≈ {w} semaines ; remontez l'énergie par paliers de 5–10 %/jour, fibre longue d'abord.
Repères : le GMQ compensateur peut dépasser la cible 2–4 semaines ; surveillez œdèmes, diarrhée, boiterie.
Exemple : Barbarines maigres après été sec → orge progressive + foin à volonté : rattrapage avant vente Aïd.
Réf. : INRA (2018) ; NRC (2007).

## growth.target_by_age

### title
Objectif {ag} : {kg} kg

### body
Pourquoi : un objectif de poids daté transforme le GMQ en pilotage : on sait à l'avance si le lot sera prêt pour le marché visé.
Conduite : race {br} à {ag} → repère ≈ {kg} kg (indicatif) ; ajustez selon sexe, saison et système dans le module Croissance.
Repères : écart > 10 % à mi-parcours → corrigez ration/parasites maintenant, pas à la fin.
Exemple : agneau Ouled Djellal à 90 jours ≈ 19–20 kg → finition 120–150 jours pour 40–45 kg à l'Aïd.
Réf. : INRA (2018) ; FAO.

## growth.lot_homogeneity

### title
Lot homogène : ±{pc} %

### body
Pourquoi : dans un lot hétérogène, les dominants mangent et les petits maigrissent ; le GMQ moyen cache des agneaux en danger.
Conduite : en {sy}, groupez les {a} à ±{pc} % de poids ; triez à l'entrée et à chaque pesée, mangeoire suffisante (30–45 cm/tête).
Repères : queue de lot < 80 % du poids médian = lot de rattrapage dédié, ration plus dense.
Exemple : 60 agneaux de 18 à 32 kg → 3 lots de poids : les 18 kg retrouvent 200 g/j au lieu de 80.
Réf. : Sargison (2008) ; FAWC.

## growth.commercial_weight

### title
Sortie : {kg} kg vif

### body
Pourquoi : au-delà du poids commercial, le gain devient surtout gras : coût alimentaire en hausse, rendement et prix en baisse.
Conduite : race {br} en {sy} → sortie ≈ {kg} kg vif, rendement carcasse ≈ {pc} % ; planifiez la vente au pic (Aïd) avec le pipeline du tableau de bord.
Repères : Barbarine 40–45 kg, Ouled Djellal 42–48 kg, D'man 30–35 kg ; queue grasse = rendement à ajuster.
Exemple : agneau à 43 kg en octobre → vendre maintenant plutôt que nourrir 30 jours de gras avant un marché creux.
Réf. : FAO ; INRA (2018).
