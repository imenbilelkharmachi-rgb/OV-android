---
type: knowledge
lang: fr
scope: health
---

# Dictionary

| key | text |
| --- | --- |
| th_withdrawal | Délais d'attente |
| th_vaccination | Vaccination |
| wd_abx | antibiotique |
| wd_nsaid | anti-inflammatoire |
| wd_bz | benzimidazole |
| wd_macro | macrocyclique |
| wd_oxytocin | ocytocine |
| wd_steroid | corticoïde |
| wd_coccidio | anticoccidien |
| du_d1 | 1 jour |
| du_d3 | 3 jours |
| du_d5 | 5 jours |
| du_d7 | 7 jours |
| vc_entero | entérotoxémie |
| vc_pasteurella | pasteurellose |
| vc_chlamydia | chlamydiose |
| vc_toxo | toxoplasmose |
| vc_border | maladie de Border |
| vc_clostridial | clostridioses |
| vc_ppr | PPR |
| vt_pre_mating | avant lutte |
| vt_late_gest | fin gestation |
| vt_lamb | agneau |
| vt_booster | rappel |
| bk_primary | primo |
| bk_first | 1er rappel |
| bk_annual | annuel |
| bk_outbreak | foyer |
| cc_transport | transport glacière |
| cc_fridge | réfrigérateur dédié |
| cc_temp | thermomètre |
| cc_freeze | ne pas congeler |
| cc_light | abri lumière |
| cc_mix | reconstitution propre |
| cc_use | usage rapide |
| ro_sc | sous-cutanée |
| ro_im | intramusculaire |
| ro_iv | intraveineuse |
| ro_oral | orale |
| an_bz | benzimidazole |
| an_lev | lévamisole |
| an_macro | macrocyclique |
| an_combo | association |
| fm_12 | 1–2 (rouge) |
| fm_3 | 3 (rose) |
| fm_4 | 4 (pâle) |
| fm_5 | 5 (blanc) |
| ep_low | < 200 |
| ep_mid | 200–500 |
| ep_high | 500–1000 |
| ep_very | > 1000 |
| ls_0 | 0 (normal) |
| ls_1 | 1 (léger) |
| ls_2 | 2 (net) |
| ls_3 | 3+ (sévère) |
| dc_ecoli | E. coli |
| dc_crypto | cryptosporidiose |
| dc_rota | rotavirus |
| dc_clostridium | clostridiose |
| ts_normal | normale |
| ts_fever | fièvre |
| ts_hypo | hypothermie |
| ts_critical | critique |
| nd_ppr | PPR |
| nd_pox | clavelée |
| nd_fmd | fièvre aphteuse |
| nd_bluetongue | bluetongue |
| nd_anthrax | charbon |
| nd_rabies | rage |
| nd_brucella | brucellose |
| vr_date | date |
| vr_animal | animal |
| vr_drug | médicament |
| vr_dose | dose |
| vr_batch | n° de lot |
| vr_withdrawal | fin d'attente |
| vr_vet | vétérinaire |
| ab_culture | culture |
| ab_sensitivity | antibiogramme |
| ab_narrow | spectre étroit |
| ab_duration | durée complète |

# Templates

## health.withdrawal_meat

### title
Attente viande {wd} : ≈ {d} j

### body
Pourquoi : après un {wd} sur {du}, des résidus persistent dans les tissus ; vendre avant la fin du délai expose à un refus sanitaire et à un risque pour le consommateur.
Conduite : comptez ≈ {d} j après la DERNIÈRE administration (ordre de grandeur classe × durée) ; la notice du produit et l'ordonnance font foi. Notez la date de fin dans le module Santé et identifiez l'animal.
Repères : traitement prolongé = délai décalé d'autant ; plusieurs produits = retenir le plus long.
Exemple : avant une vente d'Aïd, planifiez les soins pour que l'attente soit levée le jour J.
Réf. : WOAH ; Merck Veterinary Manual.

## health.withdrawal_milk

### title
Attente lait {wd} : ≈ {d} j

### body
Pourquoi : un {wd} administré sur {du} passe dans le lait ; les résidus sont interdits en vente, transformation et consommation familiale.
Conduite : écartez le lait ≈ {d} j après la dernière administration (indicatif ; la notice prime, même si le calcul donne 0). Trayez à part, seau et filtre dédiés, notez la date de levée.
Repères : le lait d'attente ne va ni à la laiterie ni au fromage ; son usage pour les agneaux se discute avec le vétérinaire.
Exemple : brebis laitière traitée en début de semaine → reprise de la collecte uniquement après contrôle de la date de fin.
Réf. : Merck Veterinary Manual ; WOAH.

## health.withdrawal_record

### title
Traçabilité {wd} : registre

### body
Pourquoi : sans trace écrite, aucun contrôle ni vente n'est défendable ; le registre prouve le respect des délais d'attente.
Conduite : pour chaque {wd}, notez animal (boucle), date, produit et n° de lot, dose, voie, durée, prescripteur et fins d'attente viande/lait.
Repères : conservez ordonnances et registre au moins 5 ans ; en système {sy}, une saisie le jour même évite les oublis des pics d'activité.
Exemple : un lot d'agneaux vendu à l'Aïd doit pouvoir être relié à un registre complet en cas d'inspection.
Réf. : WOAH ; FAO.

## health.vaccine_schedule

### title
{vc} : fenêtre {vt}

### body
Pourquoi : la protection n'existe que si le vaccin est fait au bon moment ; une injection tardive laisse un trou d'immunité dans le lot.
Conduite : établissez avec le vétérinaire le calendrier {vc} selon le risque local ; le moment cible ({vt}) guide la fenêtre — par exemple brebis 4–6 semaines avant agnelage pour l'entérotoxémie, avant lutte pour les causes d'avortement.
Repères : primo = 2 injections à 4–6 semaines d'intervalle ; notez lot, date et rappel dans le module Santé.
Exemple : zone à risque PPR → suivre le calendrier officiel de campagne, jamais l'improvisation.
Réf. : Pugh & Baird (2012) ; WOAH.

## health.vaccine_booster

### title
Rappel {vc} : ≈ {w} sem

### body
Pourquoi : l'immunité décroît ; sans rappel, la couverture du troupeau retombe sous le seuil protecteur.
Conduite : schéma {bk} pour {vc} → rappel à ≈ {w} semaines (rapproché en foyer, sur avis vétérinaire) ; en primo, 2 doses à 4–6 semaines d'intervalle. Rappel des brebis 4–6 semaines avant agnelage : le colostrum protège les agneaux les premières semaines.
Repères : la date de rappel est calculée à la saisie ; surveillez les rappels en retard au tableau de bord.
Exemple : agenda d'automne = rappels clostridioses avant les agnelages d'hiver.
Réf. : Pugh & Baird (2012) ; Merck Veterinary Manual.

## health.cold_chain

### title
Chaîne du froid : 2–{t} °C

### body
Pourquoi : un vaccin réchauffé ou gelé perd son efficacité sans le montrer ; vous vaccinez alors pour rien.
Conduite : étape {cc} — conservez entre 2 et {t} °C, thermomètre dans la glacière, jamais au congélateur, à l'abri de la lumière ; reconstituez proprement et utilisez le vaccin vivant dilué dans l'heure.
Repères : en {s}, si le terrain dépasse 30–40 °C, doublez les pains de glace et limitez les ouvertures ; un flacon entamé non conservé au froid est perdu.
Exemple : tournée de vaccination estivale en Tunisie → glacière dédiée, pas le coffre de la voiture.
Réf. : WOAH ; Merck Veterinary Manual.

## health.injection_route

### title
Voie {ro} chez {a}

### body
Pourquoi : la voie conditionne l'absorption, l'efficacité et les lésions de carcasse ; une erreur de voie peut annuler le traitement ou blesser.
Conduite : voie {ro} — sous-cutanée au pli du cou, intramusculaire dans les muscles du cou (jamais le gigot), intraveineuse lente réservée au vétérinaire, orale au pistolet doseur sur la langue. Site propre, aiguille neuve, contention calme.
Repères : chez un {a}, adaptez le calibre et fractionnez les gros volumes (≤ 5 ml par site IM) ; respectez notice et prescription.
Exemple : un anti-inflammatoire injecté dans le gigot déprécie la carcasse à l'abattage.
Réf. : Merck Veterinary Manual ; Pugh & Baird (2012).

## health.needle_choice

### title
Aiguille {ro} : ≈ {mm} mm

### body
Pourquoi : une aiguille trop courte dépose le produit dans le gras (échec), trop longue risque nerfs et vaisseaux.
Conduite : voie {ro} chez un {a} → longueur indicative ≈ {mm} mm (0 = voie orale, sans aiguille), calibre 18–20 G selon la viscosité du produit.
Repères : changez d'aiguille dès qu'elle est émoussée (environ tous les 10–20 animaux) ; une aiguille par animal si maladie transmissible par le sang.
Exemple : campagne de vaccination → boîte d'aiguilles usagées sécurisée ; jamais d'aiguille réutilisée d'un lot malade vers un lot sain.
Réf. : Merck Veterinary Manual ; Sargison (2008).

## health.deworm_resistance

### title
Résistance {an} : test ≥ {pc} %

### body
Pourquoi : les résistances aux vermifuges explosent quand on traite tout le troupeau en routine ; garder des parasites en refugia ralentit la sélection.
Conduite : classe {an} — pas de rotation aveugle ; test d'efficacité (réduction d'OPG ≥ {pc} % à 10–14 jours) avant de conclure ; traitez les animaux cibles (FAMACHA, OPG, note d'état), pas le lot entier.
Repères : {a} en {s} = surveillance renforcée ; nouveaux entrants → vermifuge efficace pendant la quarantaine.
Exemple : échec confirmé sur benzimidazoles → avis vétérinaire pour une autre classe, jamais un doublement de dose improvisé.
Réf. : Sargison (2008) ; WOAH.

## health.famacha_use

### title
FAMACHA {fm} chez {a}

### body
Pourquoi : Haemonchus contortus tue par anémie ; la couleur de la muqueuse oculaire est un tri rapide et gratuit au champ.
Conduite : score {fm} — ne traitez que les scores 4–5 (pâle à blanc) ; laissez les scores 1–2 non traités (refugia) ; notez le score dans la coprologie du module Santé.
Repères : chez un {a}, réévaluez tous les 10–15 jours en saison à risque (chaleur + humidité ou irrigation) ; complétez par un OPG en cas de doute.
Exemple : agneaux sur herbe irriguée en été → œil pâle + amaigrissement = traiter ce jour, pas à la prochaine tournée.
Réf. : Sargison (2008) ; Merck Veterinary Manual.

## health.fec_threshold

### title
OPG {ep} chez {a}

### body
Pourquoi : le comptage d'œufs mesure le niveau d'infestation ; traiter sur un chiffre brut fabrique de la résistance inutilement.
Conduite : bande {ep} œufs/g (McMaster) — interprétez avec l'âge, la saison ({s}), la note d'état et la clinique ; échantillonnez 5–10 animaux représentatifs du lot.
Repères : adultes en bon état souvent porteurs sans traitement ; agneaux plus sensibles ; au-delà de 1000 œufs/g avec signes = avis vétérinaire et traitement ciblé.
Exemple : anténaires sur parcours sec, OPG modéré sans anémie → surveillance, pas de traitement systématique.
Réf. : Sargison (2008) ; Merck Veterinary Manual.

## health.quarantine_protocol

### title
Quarantaine {o} : {d} j

### body
Pourquoi : un animal acheté porte souvent des agents invisibles (piétin, gale, strongles résistants) ; la quarantaine protège tout le cheptel.
Conduite : {a} d'origine {o} → {d} jours en local séparé, matériel et eau dédiés ; vermifuge efficace, parage et pédiluve, rattrapage vaccinal, observation quotidienne (toux, diarrhée, peau, aplombs).
Repères : circulation du sain vers la quarantaine, jamais l'inverse ; libération seulement après période complète et examen normal.
Exemple : bélier de souk → 28 jours minimum avant la lutte, sinon il contamine les brebis vides.
Réf. : Pugh & Baird (2012) ; WOAH.

## health.footrot

### title
Piétin : bain zinc {pc} %

### body
Pourquoi : le piétin (Dichelobacter nodosus) est contagieux et coûteux : boiteries, amaigrissement, béliers inutilisables ; il prospère sur sols humides.
Conduite : chez un {a} en {s} — parage prudent sans faire saigner, bain de sulfate de zinc ≈ {pc} % (5–10 minutes), puis sol sec 1–2 h ; triez et isolez les boiteux, désinfectez le matériel de parage.
Repères : antibiotique seulement sur avis vétérinaire ; pédiluve régulier en zone humide ou irriguée.
Exemple : printemps pluvieux sur parcours boueux → contrôler les aplombs chaque semaine et traiter dès le premier cas.
Réf. : Sargison (2008) ; Merck Veterinary Manual.

## health.lameness_score

### title
Boiterie {ls} chez {a}

### body
Pourquoi : une boiterie négligée devient chronique et contagieuse, fait chuter l'ingestion ; un bélier boiteux ne saillit plus.
Conduite : notez le score {ls} à chaque manipulation ; score 1 = parage rapide ; score 2 ou plus = parage + recherche de piétin, abcès ou corps étranger ; isolez si lésion contagieuse.
Repères : chez un {a}, visez une prévalence sous 2 % du lot ; recontrôlez les aplombs à 2–3 semaines.
Exemple : brebis qui s'agenouille pour manger → parage le jour même, pas à la prochaine tonte.
Réf. : Sargison (2008) ; FAWC.

## health.mastitis_ewe

### title
Mamelle : {us}, {d}

### body
Pourquoi : une mamelle compromise affame l'agneau en quelques heures et peut coûter la moitié fonctionnelle du pis à vie.
Conduite : au {d} post-agnelage, contrôlez {us} — palpez (chaleur, induration, asymétrie), vérifiez les premiers jets et la tétée effective ; bouchon de cire : libérez le trayon immédiatement.
Repères : mamelle chaude et dure ou lait altéré = avis vétérinaire le jour même, lait écarté ; lésion : nettoyez, désinfectez, surveillez.
Exemple : agneau qui pousse sans boire → vérifier le trayon avant de conclure à un rejet par la mère.
Réf. : Pugh & Baird (2012) ; Merck Veterinary Manual.

## health.pneumonia

### title
Pneumonie : > {t} °C

### body
Pourquoi : la pneumonie (Mannheimia, Pasteurella) explose après stress, transport ou air confiné ; elle tue vite les agneaux et ruine les engraissements.
Conduite : chez un {a} en {s}, alerte si température > {t} °C avec toux, jetage ou respiration accélérée ; isolez, aérez sans courant d'air direct, réduisez densité et poussière ; traitement sur prescription rapide.
Repères : ammoniac et humidité sont les déclencheurs de bergerie ; surveillez le lot 48 h après un transport.
Exemple : agneaux sevrés entassés en hiver → toux en cascade : agir le premier jour, pas attendre la mortalité.
Réf. : Pugh & Baird (2012) ; Merck Veterinary Manual.

## health.neonatal_diarrhea

### title
Diarrhée {dc} à {ah}

### body
Pourquoi : la diarrhée néonatale tue par déshydratation avant l'infection elle-même ; chaque heure compte.
Conduite : cause probable {dc} à {ah} de vie — réhydratez : électrolytes 50–100 ml/kg/jour fractionnés (sonde si l'agneau ne tète plus), espacez lait et électrolytes d'environ 2 h ; hygiène de l'ombilic, de la litière et des biberons ; isolez le malade.
Repères : sang, abattement profond ou plus de 3 cas = vétérinaire (coprologie, diagnostic ciblé) ; pas d'antibiotique à l'aveugle.
Exemple : 3 agneaux diarrhéiques le même jour → revoir colostrum, propreté des cases et température du lait reconstitué.
Réf. : Pugh & Baird (2012) ; Merck Veterinary Manual.

## health.enterotoxemia

### title
Entérotoxémie : {a}

### body
Pourquoi : Clostridium perfringens type D (maladie du rein pulpeux) tue brutalement les meilleurs agneaux après un repas riche ; c'est une maladie de l'abondance mal gérée.
Conduite : chez un {a} en {sy} — transitions alimentaires sur 10–14 jours, fibre toujours disponible ; vaccination : 2 doses à 4–6 semaines d'intervalle, rappel annuel, brebis 4–6 semaines avant agnelage.
Repères : mort subite d'un agneau gras = suspicion ; faites confirmer (autopsie, vétérinaire) et vérifiez le statut vaccinal du lot.
Exemple : passage brutal au concentré en atelier d'engraissement → décès en 24–48 h si le lot n'est pas vacciné.
Réf. : NRC (2007) ; Pugh & Baird (2012).

## health.pregnancy_toxemia_h

### title
Toxémie : {li}, stade {w}

### body
Pourquoi : en fin de gestation, les fœtus déposent l'essentiel de leur croissance ; si l'énergie manque, la brebis mobilise ses réserves et s'intoxique aux cétones.
Conduite : portée {li}, stade {w} — ration dense et appétente sur les 6 dernières semaines, jamais de jeûne ni de stress de transport ; surveillez en priorité les maigres et les portées multiples (D'man).
Repères : abattement, cécité apparente, grincement de dents = urgence ; propylène glycol et perfusion selon protocole vétérinaire, pas d'automédication tardive.
Exemple : triplée à 3 semaines du terme qui refuse l'orge → appeler le vétérinaire le jour même.
Réf. : Pugh & Baird (2012) ; NRC (2007).

## health.hypocalcemia

### title
Hypocalcémie : {li}, stade {w}

### body
Pourquoi : la calcémie s'effondre autour de l'agnelage et au début de la lactation, souvent après un stress ou un jeûne ; elle ressemble à la toxémie mais se traite différemment.
Conduite : portée {li}, stade {w} — tremblements, raideur, décubitus : calcium (borogluconate 20 %, 20–40 ml) sous protocole vétérinaire, en sous-cutané ou en intraveineux lent surveillé.
Repères : réponse rapide au calcium = confirmation ; prévention par une ration minérale équilibrée en fin de gestation et l'absence de jeûne.
Exemple : brebis couchée après un transport de tri → ne pas conclure « toxémie » sans examen : le calcium peut la relever en une heure.
Réf. : Pugh & Baird (2012) ; Merck Veterinary Manual.

## health.body_temp

### title
Température {ts} : {a}

### body
Pourquoi : la température est le premier signe objectif de maladie ; traiter sans la mesurer, c'est soigner à l'aveugle.
Conduite : état {ts} chez un {a} — norme adulte 38,5–39,5 °C (agneau 39–40 °C) ; mesure rectale 30–60 s, thermomètre dédié et désinfecté, valeur notée avant tout traitement.
Repères : fièvre = infection à chercher ; agneau sous 37 °C = réchauffer AVANT le colostrum ; sous 36 °C ou au-delà de 41 °C = urgence vétérinaire.
Exemple : forte chaleur ambiante en été → hyperthermie possible sans infection : distinguer avant d'injecter un antibiotique.
Réf. : Merck Veterinary Manual ; Pugh & Baird (2012).

## health.isolation_sick

### title
Isolement : {v} / {pl}

### body
Pourquoi : piétin, gale, orf et diarrhées circulent par contact et par objets ; un seul malade non isolé suffit à contaminer le lot.
Conduite : infirmerie à l'écart, circulation du sain vers le malade, matériel et pédiluve dédiés ; au point {pl}, maîtrisez le vecteur {v} (nettoyage, désinfection, limitation d'accès).
Repères : litière et eau du malade ne rejoignent jamais le lot sain ; retour après guérison complète et avis vétérinaire.
Exemple : agneau diarrhéique gardé dans la case commune → toute la portée puis le lot suivent en 48–72 h.
Réf. : WOAH ; Sargison (2008).

## health.notifiable

### title
Déclaration : {nd}

### body
Pourquoi : les maladies réglementées se propagent par mouvements d'animaux ; déclarer tôt protège votre cheptel et celui des voisins.
Conduite : suspicion {nd} en {sy} → déclaration immédiate aux services vétérinaires officiels, isolement strict, AUCUN mouvement ni vente ; prélèvements officiels, pas de vaccination à l'aveugle pendant la suspicion.
Repères : brucellose et rage sont des zoonoses → lait cru proscrit, gants aux manipulations ; PPR, clavelée et fièvre aphteuse sont des risques régionaux majeurs (circulation transfrontalière).
Exemple : avortements en série + fièvre → signaler le jour même : la déclaration est une obligation légale.
Réf. : WOAH ; FAO.

## health.vet_record

### title
Registre : {vr}

### body
Pourquoi : le registre d'élevage est exigé aux audits, aux cessions et à l'export ; incomplet, il bloque une vente ou un agrément.
Conduite : champ {vr} obligatoire pour chaque acte en {sy} — identité de l'animal, produit et n° de lot, dose et voie, durée, prescripteur, fins d'attente viande et lait.
Repères : saisie le jour même dans le module Santé ; conservation au moins 5 ans avec ordonnances et factures ; sauvegarde régulière de l'application.
Exemple : contrôle à l'abattoir → un registre complet et daté évite le blocage du lot présenté.
Réf. : WOAH ; FAO.

## health.antibiotic_prudence

### title
{wd} : principe {ab}

### body
Pourquoi : chaque antibiothérapie mal conduite sélectionne des bactéries résistantes ; la résistance menace l'élevage et la médecine humaine (One Health).
Conduite : principe {ab} appliqué à la classe {wd} — antibiotique seulement sur infection bactérienne (jamais virale), prélèvement et antibiogramme si possible, spectre étroit, dose exacte au poids, durée complète sans arrêt à l'amélioration.
Repères : molécules critiques (céphalosporines de 3e et 4e générations, fluoroquinolones, colistine) réservées aux impasses documentées ; respectez les délais d'attente de la classe.
Exemple : diarrhée virale d'agneau « couverte » par antibiotique → coût inutile et résistance en prime.
Réf. : WOAH ; Merck Veterinary Manual.
