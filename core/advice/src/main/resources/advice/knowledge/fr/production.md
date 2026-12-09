---
type: knowledge
lang: fr
scope: production
---

# Dictionary

| key | text |
| --- | --- |
| th_wool | Laine & tonte |
| th_milk | Lait & traite |
| th_economics | Économie |
| th_withdrawal | Délais d'attente |
| sl_fine | fine |
| sl_medium | moyenne |
| sl_coarse | grossière |
| sl_kemp | jarreuse |
| wg_fine | fine |
| wg_medium | moyenne |
| wg_coarse | grossière |
| wg_stained | tachée |
| sh_disinfect | désinfection |
| sh_blades | lames affûtées |
| sh_cuts | gestion des coupures |
| sh_order | ordre sain→malade |
| sh_wound | soin des plaies |
| sh_tetanus | statut tétanos |
| sh_store | stockage propre |
| ws_dry | local sec |
| ws_ventilated | ventilation |
| ws_bags | sacs respirants |
| ws_pests | anti-mites |
| mh_wash | lavage des trayons |
| mh_dry | séchage papier unique |
| mh_strips | premiers jets |
| mh_filter | filtration |
| mh_chill | refroidissement |
| mh_clean | nettoyage matériel |
| mh_teats | désinfection post-traite |
| mc_fat | taux butyreux |
| mc_protein | taux protéique |
| mc_lactose | lactose |
| mc_solids | extrait sec |
| mw_abx | antibiotique |
| mw_nsaid | anti-inflammatoire |
| mw_macro | macrocyclique |
| mw_coccidio | anticoccidien |
| mr_date | date |
| mr_animal | animal |
| mr_volume | volume |
| mr_fat | TB |
| mr_protein | TP |
| mr_day | jour de lactation |
| mr_note | observation |
| mp_stand | quai fixe |
| mp_pit | fosse de traite |
| mp_bucket | seau |
| mp_mobile | salle mobile |
| mf_once | 1 traite/j |
| mf_twice | 2 traites/j |
| mf_thrice | 3 traites/j |
| mf_irregular | irrégulière |
| mq_cmt | CMT |
| mq_scc | cellules |
| mq_culture | culture |
| mq_antibio | résidus antibiotiques |
| pf_shear_date | date de tonte |
| pf_fleece | poids toison |
| pf_quality | qualité |
| pf_milk_date | date de traite |
| pf_liters | litres |
| pf_fat | TB |
| pf_protein | TP |
| va_cheese | fromage |
| va_yogurt | yaourt |
| va_craft | artisanat laine |
| va_manure | fumier composté |

# Templates

## production.shearing_timing

### title
Tonte {br} : tous les {mo} mois

### body
Pourquoi : une toison épaisse en été augmente la charge thermique, abrite les parasites et se déprécie ; la tonte annuelle est un acte de bien-être autant qu'économique.
Conduite : race {br}, saison {s} — tondez tous les ≈ {mo} mois, idéalement au printemps avant les fortes chaleurs ; gardez 2–3 cm de laine protectrice, jamais à ras.
Repères : reportez sur brebis à moins de 3 semaines du terme ; après tonte, abri contre le froid nocturne et le soleil 1–2 semaines.
Exemple : Barbarine tondue en avril–mai au Maghreb → moins de stress thermique et laine vendue avant la campagne.
Réf. : FAO ; FAWC.

## production.shearing_weather

### title
Tonte : ≥ {t} °C

### body
Pourquoi : tondre un animal mouillé ou par temps froid expose à l'hypothermie ; une toison humide moisit en stockage et perd sa valeur.
Conduite : {a} en {s} — tondez par temps sec, température ≥ {t} °C, animaux secs depuis 24 h, abri disponible après la tonte.
Repères : jamais de tonte sous pluie ou vent froid ; laine mouillée = séchage avant ensachage, jamais de sac fermé humide.
Exemple : tonte d'hiver après une pluie → attendez 24–48 h et un local sec, sinon perte de toison et risque respiratoire.
Réf. : FAWC ; FAO.

## production.fleece_weight

### title
Toison {br} : {kg} kg

### body
Pourquoi : le poids de toison est la base du prix et un critère de sélection ; sans pesée individuelle, aucune amélioration n'est mesurable.
Conduite : race {br}, {a} → repère ≈ {kg} kg de toison ; pesez chaque toison juste après la tonte, avant tri, et notez la qualité.
Repères : races locales 1–2 kg, Mérinos jusqu'à 3,5 kg ; la première tonte d'antenaire est plus légère ; toison tachée = déclassement.
Exemple : 100 brebis Barbarine × 1,5 kg = 150 kg à trier en lots homogènes plutôt qu'à vendre en vrac.
Réf. : FAO ; INRA (2018).

## production.staple_length

### title
Mèche {sl} : {cm} cm

### body
Pourquoi : la longueur de mèche conditionne la filature ; des mèches irrégulières ou cassées se paient moins, même à poids égal.
Conduite : race {br}, type {sl} → longueur ≈ {cm} cm ; mesurez sur 10 mèches prises à l'épaule, mi-flanc et cuisse.
Repères : la régularité vaut plus que la longueur ; une cassure en milieu de mèche (rupture nutritionnelle) décote le lot entier.
Exemple : restriction alimentaire en hiver → mèche cassée au printemps : la toison est déclassée malgré son poids.
Réf. : FAO ; INRA (2018).

## production.wool_grade

### title
Grade {wg} : {um} µm

### body
Pourquoi : le diamètre de fibre fixe le prix ; jarres, taches et fibres grossières font chuter la valeur d'un lot entier.
Conduite : grade {wg}, race {br} → finesse ≈ {um} µm ; triez à la tonte par finesse et propreté, en lots homogènes.
Repères : fin ≤ 22 µm (textile), moyen ≈ 28 µm, grossier ≥ 35 µm (tapis) ; les jarres ne prennent pas la teinture.
Exemple : laine grossière du Maghreb → filière tapis et artisanat local plutôt que filature fine.
Réf. : FAO ; INRA (2018).

## production.shearing_hygiene

### title
Tonte : {sh}

### body
Pourquoi : une plaie de tonte s'infecte vite et les lames transmettent les maladies par le sang d'un animal à l'autre.
Conduite : étape {sh} en {sy} — désinfectez les lames entre animaux, tondez les sains d'abord, désinfectez toute coupure immédiatement.
Repères : vérifiez le statut tétanos du troupeau ; matériel propre et sec, laine stockée hors sol.
Exemple : un animal abcédé tondu entre deux sains → lot suivant contaminé : l'ordre sain puis malade est impératif.
Réf. : Merck Veterinary Manual ; FAWC.

## production.shearing_stress

### title
Tonte sans stress : {a}

### body
Pourquoi : la tonte est une contention prolongée ; mal conduite, elle provoque blessures, avortements et refus alimentaire.
Conduite : {a} en {s} — contention courte, sol antidérapant, jamais de traction sur la laine, gestes calmes.
Repères : reportez les gestantes proches du terme ; après tonte, eau et abri immédiats, pas de parcours en plein soleil.
Exemple : brebis gestante tondue par force → stress et risque d'agnelage prématuré : mieux vaut attendre.
Réf. : FAWC ; Sargison (2008).

## production.wool_storage

### title
Laine : {ws}

### body
Pourquoi : la laine est hygroscopique ; humide, elle moisit, jaunit et perd l'essentiel de sa valeur en quelques semaines.
Conduite : mesure {ws}, race {br}, en {s} — humidité ≤ {pc} %, sacs respirants, sur palette hors sol, local sec et ventilé.
Repères : jamais de sac plastique fermé ; contrôlez mites et rongeurs ; séparez lots fins, grossiers et tachés.
Exemple : laine ensachée humide après une tonte pluvieuse → toison invendable au bout d'un mois.
Réf. : FAO ; Merck Veterinary Manual.

## production.milk_hygiene

### title
Traite : {mh}

### body
Pourquoi : le lait de brebis est très riche et tourne vite ; la propreté de la traite décide de la flore, du prix et de la réussite fromagère.
Conduite : étape {mh} en {sy} — trayons lavés et séchés (papier unique), premiers jets écartés, filtration, refroidissement ≤ {t} °C en 2 h.
Repères : matériel nettoyé et désinfecté après chaque séance ; trempage des trayons après la traite.
Exemple : lait laissé à 25 °C pendant deux heures → flore explosive, refus à la laiterie et fromage raté.
Réf. : Merck Veterinary Manual ; FAO.

## production.milk_yield

### title
Lait {br} : {l} L/j

### body
Pourquoi : la courbe de lactation pilote l'alimentation, le sevrage et la vente ; sans enregistrement, la baisse passe inaperçue.
Conduite : race {br}, {ma} de lactation → repère ≈ {l} L/j (ordre de grandeur, races à viande) ; enregistrez chaque traite.
Repères : pic vers 2–3 semaines puis baisse régulière ; une chute brutale signale mammite, alimentation ou stress.
Exemple : une Sicilo-Sarde bien conduite dépasse nettement ces repères : adaptez la référence à la race laitière.
Réf. : INRA (2018) ; NRC (2007).

## production.milk_composition

### title
{mc} : {pc} %

### body
Pourquoi : le lait de brebis se paie à la qualité ; TB et TP déterminent le rendement fromager bien plus que le volume seul.
Conduite : race {br}, paramètre {mc} ≈ {pc} % (référence) ; mesurez sur un échantillon représentatif, pas sur une seule traite.
Repères : TB ≈ 7 %, TP ≈ 5,5 %, lactose ≈ 4,8 %, extrait sec ≈ 18 % ; il faut 4–5 L pour 1 kg de fromage.
Exemple : négocier à TB 7,5 % contre 6,5 % → écart de prix justifié par le rendement, pas à l'intuition.
Réf. : INRA (2018) ; FAO.

## production.mastitis_milk

### title
Mamelle : {us}, {d}

### body
Pourquoi : une mamelle compromise affame l'agneau, fait perdre le quartier à vie et contamine le tank.
Conduite : signe {us}, {d} post-agnelage — palpez (chaleur, induration, asymétrie), vérifiez les premiers jets ; écartez le lait et traitez sur avis vétérinaire.
Repères : bouchon de cire : libérez le trayon immédiatement ; respectez le délai d'attente lait du produit utilisé.
Exemple : agneau qui pousse sans boire → vérifier le trayon avant de conclure au rejet par la mère.
Réf. : Pugh & Baird (2012) ; Merck Veterinary Manual.

## production.milk_withdrawal

### title
Attente lait {mw} : {dd} j

### body
Pourquoi : les résidus passent dans le lait et inhibent les ferments fromagers ; le lait traité est interdit à la vente et à la transformation.
Conduite : classe {mw}, jour de traitement {d} → écartez ≥ {dd} j après la dernière administration (indicatif ; la notice prime).
Repères : trayez à part, seau dédié, notez la date de levée ; plusieurs produits = retenir le délai le plus long.
Exemple : brebis traitée en cours de lactation → lait écarté du tank, sinon le lot de fromage entier est déclassé.
Réf. : Merck Veterinary Manual ; WOAH.

## production.milk_replacer_prod

### title
Allaitement {bw} : {pc} % PV

### body
Pourquoi : l'agneau orphelin ou de portée multiple a besoin d'un lait adapté ; un substitut inadapté provoque diarrhée et retard de croissance.
Conduite : agneau {bw}, {ma} → volume ≈ {pc} % du poids vif par jour, en 4–6 repas tièdes (≈ 39 °C), poudre spéciale agneau.
Repères : jamais de poudre bovine (cuivre toxique pour l'ovin) ; eau propre, biberons nettoyés, progression par paliers.
Exemple : triplé D'man de 2,5 kg → complément après le colostrum, en surveillant la prise et le poids.
Réf. : NRC (2007) ; FAO.

## production.milk_recording

### title
Registre lait : {mr}

### body
Pourquoi : sans registre, ni courbe de lactation, ni prix justifié, ni sélection laitière possible.
Conduite : champ {mr} en {sy} — notez à chaque traite : date, animal, volume, TB/TP s'ils sont mesurés, jour de lactation, observation.
Repères : deux traites le même jour se cumulent honnêtement ; un taux non mesuré reste vide, jamais inventé.
Exemple : baisse de 20 % sur une brebis en 3 jours → alerte mammite détectée par le registre, pas à l'œil.
Réf. : FAO ; INRA (2018).

## production.milk_price

### title
Prix lait : {sy}, {ma}

### body
Pourquoi : le litre seul ne reflète pas la valeur ; le fromager paie la matière utile (TB/TP) et la régularité d'approvisionnement.
Conduite : en {sy}, {ma} — négociez sur TB/TP mesurés, volume régulier et qualité sanitaire ; gardez un écrit daté.
Repères : un taux non mesuré n'applique ni bonus ni pénalité ; la transformation à la ferme capte la marge aval.
Exemple : 100 L par semaine réguliers se négocient mieux que 150 L irréguliers, même à TB égal.
Réf. : FAO ; INRA (2018).

## production.wool_price

### title
Prix laine {wg}

### body
Pourquoi : un lot mélangé se vend au prix du moins bon ; le tri est le seul levier de prix sans produire un gramme de plus.
Conduite : grade {wg}, race {br} — triez par finesse, longueur et propreté ; constituez des lots homogènes et pesez-les.
Repères : jarres, taches et humidité cassent le prix ; laine grossière locale → tapis et artisanat, laine fine → filature.
Exemple : 150 kg en vrac → 3 lots triés : le prix moyen monte sans coût de production supplémentaire.
Réf. : FAO ; INRA (2018).

## production.shearing_cost

### title
Coût tonte : {sy}

### body
Pourquoi : la tonte peut coûter plus qu'elle ne rapporte sur races à laine grossière ; il faut le savoir avant d'engager l'équipe.
Conduite : en {sy} pour un {a}, suivez main-d'œuvre, lames, désinfection et pertes ; rapportez le total au nombre de toisons.
Repères : coût par toison supérieur au prix de la toison → tonte sanitaire assumée (bien-être, parasites), pas une vente rentable.
Exemple : laine locale à faible prix → tonte motivée par la chaleur et les parasites, valorisée ensuite en artisanat.
Réf. : FAO ; Sargison (2008).

## production.milk_parlour

### title
Salle {mp} : {br}

### body
Pourquoi : un poste de traite mal conçu allonge la séance, blesse les brebis et dégrade la propreté du lait.
Conduite : poste {mp} pour race {br} — hauteur adaptée, sol antidérapant, circulation calme, nettoyage après chaque séance.
Repères : eau potable et évacuation des eaux de lavage ; stockage du lait séparé du local de traite.
Exemple : quai trop haut pour des brebis locales → contention forcée, coups de pied et lait souillé.
Réf. : FAO ; FAWC.

## production.milking_frequency

### title
Traite {mf} : {pc} %

### body
Pourquoi : la fréquence fixe le volume ; l'irrégularité fait chuter la production et favorise les mammites par surpression mammaire.
Conduite : fréquence {mf}, {ma} → rendement relatif ≈ {pc} % (base 2 traites) ; gardez des horaires fixes à ± 30 min.
Repères : 1 traite par jour ≈ 70 %, 3 traites ≈ 115 % mais coût de main-d'œuvre ; l'irrégulier plafonne vers 80 %.
Exemple : atelier laitier familial → 2 traites régulières valent mieux que 3 erratiques.
Réf. : INRA (2018) ; Merck Veterinary Manual.

## production.dry_off

### title
Tarissement {li} : {d} j

### body
Pourquoi : la mamelle a besoin de repos avant l'agnelage pour refaire ses tissus et concentrer le colostrum ; tarir trop tard appauvrit le colostrum.
Conduite : portée {li}, stade {w} — tarissez ≈ {d} j avant la mise bas prévue, progressivement : réduisez le concentré, espacez puis arrêtez les traites.
Repères : arrêt brutal sur forte production = engorgement et mammite ; surveillez la mamelle 3–5 jours, avis vétérinaire si chaleur ou induration.
Exemple : brebis encore trayée à 2 semaines du terme → colostrum dilué et agneau fragile.
Réf. : Pugh & Baird (2012) ; Merck Veterinary Manual.

## production.milk_test

### title
Test lait {mq} : {a}

### body
Pourquoi : la mammite subclinique ne se voit pas ; elle fait chuter le lait et le rendement fromager sans aucun symptôme.
Conduite : test {mq} chez un {a} — dépistage régulier (CMT mensuel sur les deux moitiés), confirmé par comptage cellulaire ou culture.
Repères : traitez sur résultat, jamais à l'aveugle ; recherchez les résidus d'antibiotiques avant chaque livraison.
Exemple : CMT positif sur deux brebis → culture ciblée, lait écarté, traitement documenté avec son délai d'attente.
Réf. : Merck Veterinary Manual ; Pugh & Baird (2012).

## production.colostrum_surplus

### title
Colostrum {li} : {ml} ml

### body
Pourquoi : le colostrum est l'assurance-vie des agneaux orphelins ; une portée simple en produit plus que l'agneau n'en boit.
Conduite : portée {li}, {d} post-agnelage → surplus ≈ {ml} ml prélevable après la première tétée (0 = pas de surplus, ne pas prélever).
Repères : congelez en poches datées de 50 ml ; réchauffez au bain-marie sous 50 °C, jamais au micro-ondes.
Exemple : brebis à agneau unique → 200–300 ml mis en banque pour un triplé D'man né la même nuit.
Réf. : Pugh & Baird (2012) ; FAO.

## production.production_records

### title
Registre : {pf}

### body
Pourquoi : la donnée mesurée fonde le prix, la sélection et les rapports ; une donnée reconstituée de mémoire n'a aucune valeur d'audit.
Conduite : champ {pf} en {sy} — enregistrez le jour même chaque tonte (date, poids, qualité) et chaque traite (date, litres, TB/TP).
Repères : mesurez, ne devinez pas ; un champ vide reste vide, jamais rempli par une estimation silencieuse.
Exemple : contrôle ou cession → registre de production complet et daté, exportable en PDF.
Réf. : FAO ; WOAH.

## production.value_added

### title
Valorisation {va} : {br}

### body
Pourquoi : la marge se gagne après la ferme ; transformer capte la valeur aval mais impose hygiène, traçabilité et régularité.
Conduite : filière {va} sur race {br} — évaluez le débouché local, l'agrément sanitaire et le coût de transformation avant d'investir.
Repères : fromage ≈ 4–5 L de lait par kg ; yaourt, artisanat laine et fumier composté diversifient le revenu sans augmenter le cheptel.
Exemple : laine grossière invendue → artisanat local ; fumier composté → vente aux maraîchers voisins.
Réf. : FAO ; INRA (2018).
