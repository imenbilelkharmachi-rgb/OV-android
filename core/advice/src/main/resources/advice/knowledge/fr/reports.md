---
type: knowledge
lang: fr
scope: reports
---

# Dictionary

| key | text |
| --- | --- |
| th_data | Qualité des données |
| th_kpi | Indicateurs & décision |
| th_economics | Économie |
| th_withdrawal | Délais d'attente |
| th_gmq | GMQ & pesées |
| th_backup | Sauvegarde |
| th_sync | Synchronisation |
| per_month | mois |
| per_30d | 30 jours |
| per_year | année |
| per_season | saison |
| per_lactation | lactation |
| per_campaign | campagne |
| per_batch | lot |
| vk_measured | mesurée |
| vk_estimated | estimée |
| vk_calculated | calculée |
| vk_mixed | mixte |
| kp_fertility | fertilité |
| kp_prolificacy | prolificité |
| kp_mortality | mortalité |
| kp_adg | GMQ |
| kp_margin | marge |
| kp_feedshare | part aliment |
| kp_milk | lait |
| wd_abx | antibiotique |
| wd_nsaid | anti-inflammatoire |
| wd_anthelm | vermifuge |
| wd_coccidio | anticoccidien |
| vr_date | date |
| vr_animal | animal |
| vr_drug | médicament |
| vr_dose | dose |
| vr_batch | n° de lot |
| vr_withdrawal | fin d'attente |
| vr_vet | vétérinaire |
| tx_feed | alimentation |
| tx_vet | vétérinaire |
| tx_sale | vente |
| tx_purchase | achat |
| tx_labor | main-d'œuvre |
| tx_invest | investissement |
| tx_other | autre |
| cur_tnd | TND |
| cur_dzd | DZD |
| cur_mad | MAD |
| cur_eur | EUR |
| fmt_csv | CSV |
| fmt_json | JSON |
| fmt_pdf | PDF |
| fmt_print | impression |
| sh_file | fichier |
| sh_email | e-mail |
| sh_messenger | messagerie |
| sh_usb | USB |
| ol_weight | poids |
| ol_price | prix |
| ol_milk | lait |
| ol_epg | OPG |
| ol_litter | portée |
| ol_cost | coût |
| ol_date | date |
| un_kg | kg |
| un_liter | litre |
| un_pct | % |
| un_mj | MJ |
| un_g | g |
| un_cm | cm |
| un_days | jours |
| lg_fr | français |
| lg_ar | arabe |
| lg_en | anglais |
| lg_system | système |
| rec_birth | naissance |
| rec_mating | saillie |
| rec_weighing | pesée |
| rec_treatment | traitement |
| rec_sale | vente |
| rec_death | mortalité |
| rec_movement | mouvement |
| dec_cull | réforme |
| dec_treat | traitement |
| dec_feed | alimentation |
| dec_mate | lutte |
| dec_sell | vente |
| dec_vaccinate | vaccination |
| dec_move | transfert |

# Templates

## rep.rep_period_align

### title
Période {per} : aligner

### body
Pourquoi : comparer des périodes de longueurs ou de saisons différentes fabrique de fausses tendances.
Conduite : en {sy}, période {per} : comparez à une période de même durée et même saison, et affichez les bornes.
Repères : 30 jours n'est pas un mois calendaire ; une campagne se compare à la campagne précédente, pas à l'année entière.
Réf. : FAO ; INRA (2018).

## rep.rep_measured_vs_est

### title
{vk} : étiqueter

### body
Pourquoi : présenter une estimation comme une mesure détruit la confiance dans le rapport.
Conduite : valeur {vk}, repère {w} : étiquetez chaque chiffre mesuré, estimé ou calculé, avec la méthode.
Repères : un poids interpolé reste estimé ; une moyenne de taux non pondérée par les litres est trompeuse.
Réf. : INRA (2018) ; FAO.

## rep.rep_denominator_check

### title
Indicateur {kp} : dénominateur

### body
Pourquoi : le dénominateur décide du chiffre ; le mauvais dénominateur donne un faux indicateur.
Conduite : en {sy}, indicateur {kp} : écrivez la formule et le dénominateur à côté du résultat.
Repères : fertilité = mises bas / mises en lutte ; prolificité = nés vivants / mises bas ; jamais l'effectif total.
Réf. : FAO ; Sargison (2008).

## rep.rep_zero_denominator

### title
Indicateur {kp} : zéro → —

### body
Pourquoi : un pourcentage inventé sur dénominateur nul est une donnée fausse.
Conduite : en {sy}, indicateur {kp} : dénominateur nul, affichez « — », jamais 0 %.
Repères : « — » signifie non calculable ; 0 % signifie mesuré nul. Les deux ne se confondent pas.
Réf. : FAO ; INRA (2018).

## rep.rep_mortality_window

### title
Mortalité : fenêtre 0–{d} j

### body
Pourquoi : la mortalité néonatale ne se compare que sur une fenêtre identique.
Conduite : portée {li} : comptez les décès de 0 à {d} jours sur les agneaux NÉS VIVANTS de la période.
Repères : mort-nés exclus du dénominateur ; un décès au-delà de la fenêtre sort du calcul ; datez chaque décès.
Réf. : FAO ; Pugh & Baird (2012).

## rep.rep_fertility_denom

### title
Fertilité : brebis exposées

### body
Pourquoi : compter les brebis présentes au lieu des brebis exposées dilue la fertilité.
Conduite : en {sy}, race {br} : dénominateur = brebis exposées au bélier sur la période.
Repères : excluez les agnelles non mises en lutte et les réformées avant la lutte ; notez la durée de lutte.
Réf. : Sargison (2008) ; INRA (2018).

## rep.rep_prolificacy_denom

### title
Prolificité : brebis mises bas

### body
Pourquoi : la prolificité se lit par portée, pas globalement.
Conduite : race {br}, {pa} : dénominateur = brebis mises bas ; numérateur = agneaux nés vivants.
Repères : les mort-nés ne comptent pas comme nés vivants ; une moyenne globale masque les primipares.
Réf. : INRA (2018) ; FAO.

## rep.rep_adg_interval

### title
GMQ : intervalle {d} j

### body
Pourquoi : un GMQ calculé sur deux jours mesure le remplissage digestif, pas la croissance.
Conduite : {a} en {sy} : intervalle de pesée d'environ {d} jours, même heure, avant le repas.
Repères : deux pesées de dates distinctes au minimum ; pesez le lot entier plutôt qu'un animal témoin.
Réf. : NRC (2007) ; INRA (2018).

## rep.rep_withdrawal_export

### title
Export {wd} : {d}

### body
Pourquoi : un registre sanitaire sans dates de fin d'attente est incomplet et non auditable.
Conduite : classe {wd}, repère {d} : exportez animal, produit, numéro de lot, fin d'attente viande et lait.
Repères : la fin se compte depuis la dernière administration ; plusieurs produits, retenez le plus long.
Réf. : WOAH ; Merck Veterinary Manual.

## rep.rep_health_audit

### title
Audit santé : {vr}

### body
Pourquoi : un dossier incomplet bloque une vente, un audit ou une cession.
Conduite : champ {vr} en {sy} : vérifiez la complétude ligne par ligne avant export.
Repères : un champ vide reste vide et se signale ; conservez ordonnances et registre au moins 5 ans.
Réf. : WOAH ; Pugh & Baird (2012).

## rep.rep_econ_reconcile

### title
Économie {tx} : réconcilier

### body
Pourquoi : un total qui ne correspond pas à la somme des catégories cache une erreur de saisie.
Conduite : catégorie {tx} en {sy} : réconciliez somme des catégories et total général avant publication.
Repères : tout écart = transaction mal classée, en double ou manquante ; vérifiez aussi la devise.
Réf. : FAO ; INRA (2018).

## rep.rep_currency_label

### title
Devise {cur} : étiqueter

### body
Pourquoi : un montant sans devise est inutilisable pour décider.
Conduite : devise {cur}, repère {w} : étiquetez chaque montant et n'additionnez jamais deux devises.
Repères : TND 3 décimales, DZD/MAD/EUR 2 ; une conversion exige un taux daté et tracé.
Réf. : FAO ; INRA (2018).

## rep.rep_csv_utf8

### title
Export {fmt} : UTF-8

### body
Pourquoi : un CSV sans marque d'encodage affiche l'arabe en caractères cassés dans un tableur.
Conduite : format {fmt}, repère {w} : CSV en UTF-8 avec BOM ; échappez virgules et guillemets.
Repères : le JSON garde les types ; le PDF paginé convient à l'audit et à la cession.
Réf. : FAO ; INRA (2018).

## rep.rep_share_privacy

### title
Partage {sh} : privé

### body
Pourquoi : un fichier métier déposé en stockage public reste lisible par d'autres applications.
Conduite : canal {sh}, repère {w} : partagez via un lien temporaire en lecture seule, jamais une copie publique.
Repères : le lien expire ; révoquez après usage ; aucun rapport dans un dossier partagé permanent.
Réf. : WOAH ; FAO.

## rep.rep_empty_period

### title
Période {per} : vide

### body
Pourquoi : afficher zéro pour une période sans activité invente une donnée.
Conduite : en {sy}, période {per} : affichez « aucune donnée », pas 0.
Repères : une absence d'enregistrement n'est pas une absence d'activité ; vérifiez la saisie avant de conclure.
Réf. : FAO ; INRA (2018).

## rep.rep_trend_min_points

### title
Tendance : {n} points minimum

### body
Pourquoi : une tendance tracée sur un seul point n'existe pas.
Conduite : {a} en {sy} : au moins {n} pesées de dates distinctes pour publier une tendance.
Repères : en dessous, affichez « données insuffisantes » ; n'extrapolez pas au-delà d'un horizon raisonnable.
Réf. : NRC (2007) ; INRA (2018).

## rep.rep_outlier_flag

### title
Valeur aberrante {ol} : vérifier

### body
Pourquoi : une valeur aberrante est le plus souvent une erreur de saisie, pas un animal exceptionnel.
Conduite : valeur {ol} en {sy} : signalez, vérifiez la source, corrigez ou justifiez, ne supprimez pas en silence.
Repères : poids doublé, virgule déplacée, date inversée : les contrôles les plus fréquents.
Réf. : FAO ; Sargison (2008).

## rep.rep_unit_consistency

### title
Unité {un} : cohérence

### body
Pourquoi : mélanger les unités fausse tous les calculs du rapport.
Conduite : unité {un} en {sy} : valeurs nutritionnelles par kg de matière sèche, quantités distribuées en kg tel quel.
Repères : litres et kg ne s'additionnent pas, pourcentage et gramme non plus ; affichez l'unité dans chaque en-tête.
Réf. : INRA (2018) ; FAO.

## rep.rep_language_export

### title
Langue {lg} : export

### body
Pourquoi : un rapport en langue étrangère ne se relit pas en ferme.
Conduite : langue {lg}, repère {w} : exportez dans la langue active, dates et nombres localisés.
Repères : gardez le format ISO (AAAA-MM-JJ) dans les noms de fichiers pour éviter toute ambiguïté.
Réf. : FAO ; INRA (2018).

## rep.rep_backup_before_share

### title
Sauvegarder avant partage

### body
Pourquoi : partager sans sauvegarde expose à perdre le rapport et les données en cas de panne.
Conduite : en {sy}, au {d} : faites une sauvegarde chiffrée avant tout export ou partage.
Repères : archive avec mot de passe pour un transfert ; copie hors site pour un sinistre.
Réf. : FAO ; WOAH.

## rep.rep_version_stamp

### title
Export {fmt} : horodater

### body
Pourquoi : un rapport non daté ni versionné ne peut être comparé ni audité.
Conduite : format {fmt}, repère {w} : horodatez, bornez la période et identifiez la version de l'application.
Repères : deux exports du même jour doivent rester distinguables ; conservez l'original.
Réf. : FAO ; INRA (2018).

## rep.rep_conflict_note

### title
Conflits : mentionner

### body
Pourquoi : un rapport bâti sur des données en conflit est provisoire.
Conduite : en {sy}, repère {w} : mentionnez les conflits de synchronisation non résolus en tête du rapport.
Repères : résolvez les conflits puis régénérez ; ne publiez pas un chiffre contesté comme définitif.
Réf. : FAO ; INRA (2018).

## rep.rep_soft_delete_note

### title
Supprimé {rec} : exclure

### body
Pourquoi : compter des enregistrements supprimés gonfle les totaux.
Conduite : enregistrement {rec} en {sy} : les supprimés logiques sont exclus des rapports.
Repères : la suppression logique reste pour la synchronisation, jamais pour les statistiques.
Réf. : FAO ; INRA (2018).

## rep.rep_kpi_target_compare

### title
Cible {br} / {sy}

### body
Pourquoi : appliquer une cible intensive à un système pastoral décourage à tort.
Conduite : race {br} en {sy} : comparez à la cible du MÊME système, de la même saison et du même stade.
Repères : ajustez l'âge, le sexe et la taille du lot ; documentez la source de la cible.
Réf. : INRA (2018) ; FAO.

## rep.rep_decision_log

### title
Décision {dec} : tracer

### body
Pourquoi : sans journal de décisions, on ne peut pas apprendre de ses erreurs.
Conduite : décision {dec} en {sy} : notez date, motif, action et résultat observé.
Repères : relisez le journal à chaque saison ; une décision non tracée se répète à l'identique.
Réf. : Sargison (2008) ; FAO.
