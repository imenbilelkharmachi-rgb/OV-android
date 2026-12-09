---
type: knowledge
lang: fr
scope: infrastructure
---

# Dictionary

| key | text |
| --- | --- |
| th_infra | Infrastructure & maintenance |
| th_economics | Économie |
| th_wool | Laine & tonte |
| th_milk | Lait & traite |
| cal_zero | tare à zéro |
| cal_weight | poids étalon connu |
| cal_level | niveau et stabilité |
| cal_platform | plateau antidérapant |
| cal_battery | batterie et alimentation |
| cal_clean | propreté du plateau |
| cal_record | consignation du contrôle |
| mh_wash | lavage des trayons |
| mh_dry | séchage papier unique |
| mh_strips | premiers jets |
| mh_filter | filtration |
| mh_chill | refroidissement |
| mh_clean | nettoyage matériel |
| mh_teats | désinfection post-traite |
| eq_feeder | mangeoire |
| eq_waterer | abreuvoir |
| eq_fence | clôture |
| eq_scale | bascule |
| eq_shearing | matériel de tonte |
| eq_ventilation | ventilation |
| eq_gate | portail |
| hz_sharp | arête vive |
| hz_slip | sol glissant |
| hz_electric | fil électrique |
| hz_gap | ouverture coincante |
| hz_dark | zone sombre |
| hz_noise | bruit excessif |
| hz_protrusion | saillie dangereuse |

# Templates

## infrastructure.infra_space_check

### title
Surface : {m2} m²/tête

### body
Pourquoi : la densité décide du repos, de l'accès à l'auge et de la pression microbienne ; un bâtiment saturé transforme une bergerie saine en foyer.
Conduite : pour {c} en {sy}, prévoyez ≈ {m2} m²/tête de surface paillée ; ajoutez une aire d'exercice et isolez les cases d'agnelage.
Repères : test du genou — si vous êtes humide après 60 s à genoux, la litière est insuffisante ; comptez large pour les femelles pleines.
Exemple : 50 brebis taries en intensif → 65 m² paillés minimum, sinon boiteries et mammites à l'agnelage.
Réf. : FAWC ; FAO.

## infrastructure.infra_ventilation

### title
Ventilation : {ach} vol/h

### body
Pourquoi : l'air vicié se charge en ammoniac, humidité et germes ; c'est le premier facteur de pneumonie en bergerie fermée.
Conduite : en {s} pour un {a}, visez ≈ {ach} renouvellements d'air/heure ; entrée basse, sortie haute (effet cheminée), sans courant d'air direct sur les animaux.
Repères : ammoniac sous 10–15 ppm (si les yeux piquent, c'est trop) ; vitesse d'air sous 0,3 m/s au niveau des agneaux en hiver.
Exemple : bergerie fermée l'hiver sans sortie en faîtage → toux dès le sevrage : ouvrez le faîtage avant de traiter.
Réf. : FAWC ; Merck Veterinary Manual.

## infrastructure.infra_drainage

### title
Drainage : pente {pc} %

### body
Pourquoi : l'humidité stagnante entretient piétin, mammites et hypothermie ; un sol sec vaut mieux qu'un désinfectant.
Conduite : en {s} pour un {a}, donnez ≈ {pc} % de pente vers l'extérieur, évacuez urine et eaux de lavage hors du bâtiment.
Repères : aucune flaque après pluie ou lavage ; caniveau ou fossé en aval, jamais de rejet vers la zone d'agnelage.
Exemple : bergerie en contrebas d'une cour en hiver tunisien → sol boueux permanent : rehaussez et drainez avant l'agnelage.
Réf. : FAWC ; FAO.

## infrastructure.infra_bedding_check

### title
Litière : {kg} kg/j

### body
Pourquoi : la litière isole du froid, absorbe l'urine et protège mamelle et pieds ; c'est la dépense la plus rentable du bâtiment.
Conduite : pour {c} en {s}, comptez ≈ {kg} kg de paille/tête/jour ; retirez les zones mouillées autour des abreuvoirs et rechargez régulièrement.
Repères : test du genou 60 s ; litière épaisse en case d'agnelage ; paille de céréales locale, propre et non moisie.
Exemple : 30 brebis allaitantes en hiver → environ 27 kg de paille/jour, moins cher qu'un lot de mammites.
Réf. : FAWC ; FAO.

## infrastructure.infra_waterer_height

### title
Abreuvoir : {h} cm

### body
Pourquoi : un abreuvoir mal placé réduit la boisson ; moins d'eau, c'est moins d'ingestion, moins de lait et moins de croissance.
Conduite : pour {c} en {sy}, hauteur de buvette ≈ {h} cm ; bord accessible sans effort, sol stable et non glissant autour.
Repères : agneaux 30–35 cm, adultes 50–55 cm ; recontrôlez à chaque changement de lot, les petits ne suivent pas la hauteur.
Exemple : abreuvoir réglé pour les brebis → agneaux sevrés incapables de boire : ajoutez un bac bas.
Réf. : NRC (2007) ; FAWC.

## infrastructure.infra_waterer_flow

### title
Débit : ≥ {l} L/min

### body
Pourquoi : un débit faible fait attendre les animaux ; aux heures chaudes, la file d'attente se traduit par une chute d'ingestion.
Conduite : pour {c} en {sy}, débit ≥ {l} L/min par point d'eau ; vérifiez flotteur, filtre et pression, pas seulement le niveau du bac.
Repères : mesurez au seau gradué sur 30 s ; en été maghrébin, multipliez les points d'eau plutôt que d'attendre.
Exemple : flotteur entartré → 0,3 L/min au lieu de 2 : les dominants boivent, les autres non.
Réf. : NRC (2007) ; Merck Veterinary Manual.

## infrastructure.infra_waterer_clean

### title
Abreuvoir : nettoyer ({d})

### body
Pourquoi : le biofilm et les algues réduisent la boisson et véhiculent les entérobactéries ; un bac sale annule la qualité de l'eau.
Conduite : en {s}, au {d} du contrôle hebdomadaire, brossez parois et flotteur, désinfectez puis rincez abondamment à l'eau potable.
Repères : nettoyage au moins hebdomadaire, quotidien par forte chaleur ; bac à l'ombre pour limiter les algues.
Exemple : bac verdi en août → refus de boire et diarrhées : nettoyage quotidien et ombre.
Réf. : Merck Veterinary Manual ; FAWC.

## infrastructure.infra_feeder_space

### title
Mangeoire : {cm} cm/tête

### body
Pourquoi : le front d'auge décide qui mange ; trop court, les dominantes se servent et les jeunes maigrissent derrière un GMQ moyen trompeur.
Conduite : pour {c} en {sy}, offrez ≈ {cm} cm de front d'auge par tête en nourrissement simultané ; en ration libre, surveillez la queue de lot.
Repères : tous les animaux à l'auge en même temps = bon indicateur ; élargissez pour les races à cornes ou les lots hétérogènes.
Exemple : 40 agneaux sur 8 m d'auge (20 cm/tête) → retardataires : passez à 12–14 m.
Réf. : FAWC ; FAO.

## infrastructure.infra_feeder_height

### title
Mangeoire : {h} cm

### body
Pourquoi : une mangeoire trop basse est souillée et piétinée ; trop haute, elle gaspille et fatigue les jeunes.
Conduite : pour {c} en {sy}, hauteur ≈ {h} cm au bord ; rebord anti-gaspillage, fond nettoyable, aucun angle où l'aliment fermente.
Repères : agneaux environ 25 cm (nourrisseur sélectif), adultes environ 45 cm ; l'animal doit manger sans marcher dans l'auge.
Exemple : auge posée au sol pour agneaux → aliment souillé et coccidiose : surélevez et nettoyez.
Réf. : FAWC ; FAO.

## infrastructure.infra_feeder_clean

### title
Mangeoire : nettoyer ({d})

### body
Pourquoi : les refus humides ferment et moisissent ; ils coupent l'appétit et apportent mycotoxines et germes.
Conduite : en {s}, au {d} du contrôle, retirez les refus, brossez et séchez l'auge ; ne redistribuez jamais un refus moisi.
Repères : nettoyage quotidien par chaleur et humidité ; pesez les refus pour ajuster la ration (objectif 3–5 %).
Exemple : orge mouillé au fond d'auge en été → refus général le lendemain : videz et lavez chaque jour.
Réf. : FAO ; Merck Veterinary Manual.

## infrastructure.infra_fence_check

### title
Clôture : {cm} cm

### body
Pourquoi : une clôture défaillante expose aux prédateurs, aux vols et aux accidents de route ; le mouton passe là où le fil est détendu.
Conduite : pour {c} en {sy}, hauteur utile ≈ {cm} cm ; fils électrifiés vers 30 et 60 cm, piquets solides, tension contrôlée.
Repères : tour de clôture hebdomadaire ; coupez la végétation qui met le fil à la masse ; réparez le jour même.
Exemple : béliers sur une clôture trop basse en lutte → saillies hors lot et consanguinité non maîtrisée.
Réf. : FAO ; FAWC.

## infrastructure.infra_fence_voltage

### title
Clôture : ≥ {kv} kV

### body
Pourquoi : la laine isole ; un mouton ne sent la clôture que si la tension est suffisante. Une tension basse est une clôture décorative.
Conduite : en {s} pour un {a}, visez ≥ {kv} kV mesurés au fil le plus éloigné avec un contrôleur de clôture, jamais au doigt.
Repères : prise de terre correcte (piquet profond, sol humide si possible) ; la végétation est une fuite ; contrôlez après pluie ou vent.
Exemple : 1,5 kV en été sur parcours sec → brebis qui traversent : nettoyez la ligne et refaites la terre.
Réf. : FAO ; FAWC.

## infrastructure.infra_shade_summer

### title
Ombre : {m2} m²/tête

### body
Pourquoi : sans ombre, la charge thermique fait chuter ingestion, croissance et fertilité ; le stress chaleur tue d'abord les animaux gras.
Conduite : pour {c} en {s}, prévoyez ≈ {m2} m² d'ombre par tête, ventilée et orientée pour suivre la course du soleil.
Repères : eau fraîche à l'ombre, sinon l'animal ne s'y déplace pas ; une tôle non isolée chauffe : ajoutez une sous-toiture.
Exemple : atelier d'engraissement en plein soleil à 42 °C en juillet → halètement et ingestion en baisse : ombre, eau, distribution aux heures fraîches.
Réf. : FAWC ; NRC (2007).

## infrastructure.infra_windbreak

### title
Brise-vent : {pc} %

### body
Pourquoi : le vent froid démultiplie la déperdition thermique des agneaux ; un mur plein crée des turbulences pires que le vent.
Conduite : en {s} pour un {a}, porosité ≈ {pc} % (claies, filets, haie) ; hauteur 2–3 m, protection utile jusqu'à environ 10 fois la hauteur sous le vent.
Repères : placez côté vents dominants sans fermer totalement (l'humidité stagnerait) ; combinez avec une litière épaisse.
Exemple : agnelage de février sur plateau venteux → brise-vent à 50 % et case paillée : moins d'hypothermie néonatale.
Réf. : FAWC ; FAO.

## infrastructure.infra_lambing_pen

### title
Case agnelage : {m2} m²

### body
Pourquoi : la case individuelle protège le lien mère-jeune et la tétée précoce ; en case collective, les agneaux se perdent et se font voler le colostrum.
Conduite : portée {li}, au {d} post-agnelage, case ≈ {m2} m², propre, sèche, sans courant d'air, eau et auge de la mère accessibles.
Repères : 24–48 h de lien avant regroupement ; videz, nettoyez et désinfectez entre deux mises bas.
Exemple : triplés D'man dans 1,2 m² → compétition et écrasement : passez à 2 m².
Réf. : FAWC ; Sargison (2008).

## infrastructure.infra_quarantine_zone

### title
Quarantaine : ≥ {m} m

### body
Pourquoi : la distance et le matériel dédié cassent la transmission aérienne et manuportée ; une quarantaine dans le bâtiment commun n'en est pas une.
Conduite : origine {o}, au {d} de quarantaine, local à ≥ {m} m du troupeau, placé pour que le vent n'y porte pas l'air vers les sains, avec eau, auge, pédiluve et bottes dédiés.
Repères : circulation du sain vers la quarantaine, jamais l'inverse ; fumier stocké à part.
Exemple : bélier de souk logé dans la bergerie commune → piétin dans tout le lot en trois semaines.
Réf. : WOAH ; Pugh & Baird (2012).

## infrastructure.infra_footbath

### title
Pédiluve : zinc {pc} %

### body
Pourquoi : le pédiluve ne traite que ce qu'il touche ; sans parage ni temps de contact, il ne fait que mouiller les pieds.
Conduite : en {s} pour un {a}, sulfate de zinc ≈ {pc} %, bac de 3–5 m ou deux passages, profondeur 5–8 cm, puis attente sur sol sec 1–2 h.
Repères : parage préalable, solution renouvelée dès qu'elle est souillée ; un passage éclaboussant n'est pas un traitement.
Exemple : pédiluve d'un mètre franchi au pas de course → aucun effet sur le piétin : allongez et ralentissez.
Réf. : Sargison (2008) ; Merck Veterinary Manual.

## infrastructure.infra_handling_race

### title
Couloir : {cm} cm

### body
Pourquoi : un couloir adapté divise le temps de manipulation et les blessures ; les animaux bloqués se blessent et refusent d'avancer.
Conduite : pour {c} en {sy}, largeur ≈ {cm} cm (un animal, pas deux), parois pleines, sol antidérapant, éclairage sans zone sombre ni cul-de-sac.
Repères : trop large = demi-tour ; trop étroit = coincement ; préférez une courbe douce à un angle droit.
Exemple : couloir de 80 cm pour des béliers → blocages et coups : ramenez à 60 cm avec parois pleines.
Réf. : FAWC ; Sargison (2008).

## infrastructure.infra_scale_cal

### title
Bascule : {cal}

### body
Pourquoi : une bascule faussée invalide GMQ, objectifs, prix de vente et doses médicamenteuses calculées au poids.
Conduite : contrôle {cal} en {sy} avant chaque série ; vérifiez avec un poids étalon connu (20–50 kg) et consignez l'écart.
Repères : écart supérieur à 1 % → recalage ; plateau propre et stable, batterie suffisante, remise à zéro à vide.
Exemple : bascule de souk non contrôlée → 3 kg d'écart sur un agneau de 40 kg : perte sèche à la vente.
Réf. : FAO ; Sargison (2008).

## infrastructure.infra_shearing_area

### title
Tonte : {m2} m²

### body
Pourquoi : une aire de tonte sale contamine la toison et blesse ; un sol glissant fait chuter l'animal et le tondeur.
Conduite : en {sy} pour un {a}, aire ≈ {m2} m², propre, sèche, antidérapante et bien éclairée ; séparez tri de la laine et stockage.
Repères : balayez entre animaux, tondez les sains d'abord, désinfectez les lames, gardez une trousse de premiers soins.
Exemple : tonte sur terre battue humide → laine souillée déclassée et coupures : bâche propre et plancher sec.
Réf. : FAO ; FAWC.

## infrastructure.infra_milking_hygiene

### title
Traite : {mh}

### body
Pourquoi : le local et le matériel de traite décident de la flore du lait ; le lait de brebis, très riche, tourne vite.
Conduite : étape {mh} en {sy} — trayons lavés et séchés, premiers jets écartés, matériel nettoyé et désinfecté après chaque séance, refroidissement ≤ {t} °C en 2 h.
Repères : eau potable, local séparé du fumier, trempage des trayons après la traite.
Exemple : seau simplement rincé entre deux brebis → flore croisée et mammite contagieuse : lavage complet à chaque séance.
Réf. : Merck Veterinary Manual ; FAO.

## infrastructure.infra_feed_store

### title
Stock aliment : ≤ {pc} %

### body
Pourquoi : un grain trop humide moisit et produit des mycotoxines ; les rongeurs consomment et contaminent le stock.
Conduite : en {s} pour un {a}, humidité du grain ≤ {pc} %, local sec et ventilé, sacs sur palettes hors sol, rotation premier entré premier sorti.
Repères : contrôlez l'humidité à la réception ; pièges et étanchéité contre rongeurs et oiseaux ; jamais d'aliment moisi distribué en le diluant.
Exemple : orge stocké à 16 % d'humidité en été → échauffement et refus : séchez ou ventilez avant stockage.
Réf. : FAO ; Merck Veterinary Manual.

## infrastructure.infra_maintenance_plan

### title
Maintenance {eq} : {mo} mois

### body
Pourquoi : une panne en plein pic (agnelage, tonte, traite) coûte bien plus que l'entretien ; le préventif se planifie, le curatif se subit.
Conduite : équipement {eq} en {sy} → contrôle tous les ≈ {mo} mois ; notez date, intervention et coût dans le module Infrastructure.
Repères : abreuvoirs et clôtures en tête (3 mois), bascule annuelle ; programmez hors pics de travail.
Exemple : flotteur d'abreuvoir non contrôlé avant l'été → panne en canicule : contrôle trimestriel systématique.
Réf. : FAO ; Sargison (2008).

## infrastructure.infra_maintenance_cost

### title
Maintenance : {pc} %/an

### body
Pourquoi : sans budget d'entretien, les équipements se dégradent jusqu'à la panne ; la dépense devient imprévisible et urgente.
Conduite : en {sy} pour un {a}, budgétez ≈ {pc} % de la valeur des équipements par an ; suivez le réel dans le module Économie.
Repères : comparez préventif et curatif ; un équipement dont l'entretien dépasse la valeur doit être remplacé.
Exemple : 10 000 DT d'équipements → environ 500 DT/an d'entretien planifié, contre une panne de pompe en pleine canicule.
Réf. : FAO ; INRA (2018).

## infrastructure.infra_safety_check

### title
Sécurité : {hz}

### body
Pourquoi : un bâtiment dangereux blesse l'éleveur autant que les animaux ; la plupart des accidents s'évitent par une inspection.
Conduite : danger {hz} en {sy} → corrigez sans attendre ; tour de sécurité mensuel avec liste écrite (arêtes, sols, fils, ouvertures, éclairage, bruit, saillies).
Repères : réparez ou condamnez immédiatement ; éclairez les couloirs, protégez prises et fils, rendez les sols antidérapants.
Exemple : fil électrique dénudé à hauteur d'agneau → risque d'électrocution : coupez, isolez, recontrôlez.
Réf. : FAWC ; Sargison (2008).
