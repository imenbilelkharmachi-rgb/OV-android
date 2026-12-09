---
type: knowledge
lang: fr
scope: settings
---

# Dictionary

| key | text |
| --- | --- |
| th_settings | Réglages & configuration |
| th_data | Qualité des données |
| th_economics | Économie |
| th_security | Sécurité |
| th_backup | Sauvegarde |
| th_sync | Synchronisation |
| th_milk | Lait & traite |
| th_gmq | GMQ & pesées |
| th_withdrawal | Délais d'attente |
| th_vaccination | Vaccination |
| lg_fr | français |
| lg_ar | arabe |
| lg_en | anglais |
| lg_system | système |
| cur_tnd | TND |
| cur_dzd | DZD |
| cur_mad | MAD |
| cur_eur | EUR |
| tx_feed | alimentation |
| tx_vet | vétérinaire |
| tx_sale | vente |
| tx_purchase | achat |
| tx_labor | main-d'œuvre |
| tx_invest | investissement |
| tx_other | autre |
| fp_name | nom |
| fp_owner | responsable |
| fp_country | pays |
| fp_currency | devise |
| fp_language | langue |
| fp_created | date de création |
| fp_id | identifiant |
| ct_tn | Tunisie |
| ct_dz | Algérie |
| ct_ma | Maroc |
| ct_other | autre |
| thm_light | clair |
| thm_dark | sombre |
| thm_dynamic | dynamique |
| thm_contrast | contraste élevé |
| pw_length | longueur |
| pw_unique | unicité |
| pw_secret | secret |
| pw_store | conservation |
| pw_change | changement |
| pw_backup | sauvegarde |
| pw_restore | restauration |
| st_files | fichiers |
| st_db | base |
| st_prefs | préférences |
| st_cache | cache |
| st_backup | sauvegardes |
| st_reports | rapports |
| st_audit | audit |
| un_kg | kg |
| un_liter | litre |
| un_pct | % |
| un_mj | MJ |
| un_g | g |
| un_cm | cm |
| un_days | jours |
| fd_forage | fourrage |
| fd_energy | énergétique |
| fd_protein | protéique |
| fd_byproduct | sous-produit |
| fd_mineral | minéral |
| fd_milk | lait |
| fd_starter | démarrage |
| wd_abx | antibiotique |
| wd_nsaid | anti-inflammatoire |
| wd_anthelm | vermifuge |
| wd_coccidio | anticoccidien |
| vc_entero | entérotoxémie |
| vc_pasteurella | pasteurellose |
| vc_clostridial | clostridioses |
| vc_ppr | PPR |
| task_feed | alimentation |
| task_water | abreuvement |
| task_vaccine | vaccination |
| task_deworm | vermifugation |
| task_shear | tonte |
| task_lambing | agnelage |
| task_mating | lutte |

# Templates

## set.set_language_rtl

### title
Langue {lg} : RTL

### body
Pourquoi : une interface illisible en ferme ne sert à rien.
Conduite : langue {lg}, repère {w} : l'arabe bascule toute l'interface en RTL, alignements miroités automatiquement.
Repères : le changement est immédiat et persistant ; chiffres et dates suivent la langue active.
Réf. : FAO ; INRA (2018).

## set.set_currency_choice

### title
Devise {cur} : choisir tôt

### body
Pourquoi : changer de devise en cours d'année rend les totaux incomparables.
Conduite : {cur}, repère {w} : choisissez AVANT la première transaction ; le changement ultérieur ne convertit pas l'existant.
Repères : TND 3 décimales, DZD/MAD/EUR 2 ; toute conversion exige un taux daté et tracé.
Réf. : FAO ; INRA (2018).

## set.set_currency_no_mix

### title
{cur} / {tx} : ne pas mixer

### body
Pourquoi : additionner deux devises produit un total faux.
Conduite : devise {cur}, transaction {tx} : la devise active s'applique aux nouvelles saisies uniquement.
Repères : pour comparer, convertissez à un taux daté et conservez la devise d'origine sur chaque ligne.
Réf. : FAO ; INRA (2018).

## set.set_farm_profile

### title
Profil : {fp}

### body
Pourquoi : un profil incomplet fragilise rapports, exports et sauvegardes.
Conduite : champ {fp} en {sy} : complétez le profil d'exploitation dès l'installation.
Repères : nom, responsable, pays, devise et date de création voyagent dans la sauvegarde complète.
Réf. : FAO ; INRA (2018).

## set.set_country_default

### title
Pays {ct} : devise par défaut

### body
Pourquoi : le pays détermine la devise et les usages de présentation.
Conduite : {ct}, repère {w} : à la première création la devise suit le pays ; les mises à jour suivantes conservent votre choix.
Repères : Tunisie TND, Algérie DZD, Maroc MAD ; vérifiez avant la première écriture.
Réf. : FAO ; INRA (2018).

## set.set_milk_toggle

### title
Lait : activer si traite

### body
Pourquoi : un module inutile encombre l'écran et les rapports.
Conduite : en {sy}, repère {w}, n'activez l'enregistrement lait que si vous trayez réellement.
Repères : désactiver masque l'onglet sans supprimer les traites déjà enregistrées ; sur races à viande, il est inutile.
Réf. : INRA (2018) ; FAO.

## set.set_dynamic_color

### title
Thème {thm} : lisibilité

### body
Pourquoi : la couleur dynamique peut réduire le contraste en plein soleil.
Conduite : thème {thm}, repère {w} : les couleurs dynamiques suivent le système Android.
Repères : en extérieur, préférez le contraste élevé ; le choix est persistant et survit au redémarrage.
Réf. : FAO ; INRA (2018).

## set.set_high_contrast

### title
Contraste {thm} : extérieur

### body
Pourquoi : en bergerie comme au parcours, la lisibilité prime sur l'esthétique.
Conduite : thème {thm}, repère {w} : le contraste élevé améliore la lecture en lumière forte.
Repères : testez au soleil avant de trancher ; grandes cibles tactiles et texte agrandi restent la règle.
Réf. : FAO ; FAWC.

## set.set_advice_toggle

### title
Conseils : activer/désactiver

### body
Pourquoi : l'assistant doit rester un choix, pas une contrainte.
Conduite : en {sy}, repère {w} : désactiver masque l'affichage sans supprimer favoris ni préférences.
Repères : les conseils sont embarqués et fonctionnent hors ligne ; réactivez à tout moment.
Réf. : FAO ; INRA (2018).

## set.set_advice_favorites

### title
Favoris : conservés

### body
Pourquoi : perdre ses repères à chaque réglage décourage l'usage.
Conduite : en {sy}, au {d}, les favoris de conseils survivent à la désactivation du module.
Repères : ils vivent dans un fichier dédié, jamais effacé ; identifiants stables à travers les mises à jour.
Réf. : FAO ; INRA (2018).

## set.set_backup_auto

### title
Sauvegarde auto : quotidienne

### body
Pourquoi : une panne sans sauvegarde efface des années de données.
Conduite : en {sy}, au {d}, activez la sauvegarde automatique chiffrée quotidienne.
Repères : la clé est liée à l'appareil ; pour transférer, faites une sauvegarde manuelle avec mot de passe et gardez une copie hors site.
Réf. : FAO ; WOAH.

## set.set_backup_password

### title
Mot de passe : ≥ {n} caractères

### body
Pourquoi : sans mot de passe, l'archive n'est restaurable que sur cet appareil.
Conduite : règle {pw} en {sy} : au moins {n} caractères pour une archive portable ; le mot de passe n'est jamais stocké.
Repères : perdu = archive irrécupérable ; conservez-le hors de l'appareil, dans un lieu sûr.
Réf. : FAO ; WOAH.

## set.set_sync_trust

### title
Sync : vérifier le code

### body
Pourquoi : un appareil inconnu pourrait intercepter la connexion.
Conduite : en {sy}, au {d}, vérifiez le même code à 4 chiffres sur les DEUX appareils avant d'approuver.
Repères : codes différents = refusez ; la confiance s'établit par le code, jamais par le nom affiché.
Réf. : WOAH ; FAO.

## set.set_device_identity

### title
Identité appareil : unique

### body
Pourquoi : deux appareils avec la même identité cassent la synchronisation.
Conduite : en {sy}, repère {w} : l'identité d'appareil n'est jamais restaurée depuis une archive.
Repères : chaque appareil garde la sienne ; les versions de synchronisation restent monotones par appareil.
Réf. : FAO ; INRA (2018).

## set.set_data_private

### title
Stockage {st} : privé

### body
Pourquoi : des données d'élevage n'ont pas à être lisibles par d'autres applications.
Conduite : zone {st} en {sy} : tout reste en stockage privé ; le partage passe par un lien temporaire en lecture seule.
Repères : aucun fichier métier en stockage public ; les imports sont copiés puis vérifiés par empreinte.
Réf. : WOAH ; FAO.

## set.set_no_cloud

### title
Cloud : désactivé

### body
Pourquoi : la sauvegarde système n'est ni chiffrée par l'application ni maîtrisée.
Conduite : en {sy}, repère {w} : la sauvegarde cloud du système est bloquée ; la sauvegarde officielle est l'archive chiffrée de l'application.
Repères : vous choisissez où va la copie ; aucune donnée ne quitte l'appareil sans votre action.
Réf. : WOAH ; FAO.

## set.set_locale_numbers

### title
Chiffres {lg} : localisés

### body
Pourquoi : des chiffres illisibles font perdre confiance dans les données.
Conduite : langue {lg}, repère {w} : les nombres sont localisés (arabe ٠١٢٣) ; les exports suivent la langue active.
Repères : virgule ou point décimal selon la locale ; les unités restent explicites.
Réf. : FAO ; INRA (2018).

## set.set_date_format

### title
Dates {lg} : localisées

### body
Pourquoi : une date mal lue décale un traitement ou une vente.
Conduite : langue {lg}, repère {w} : les dates suivent la locale ; un rapport arabe affiche des dates en format arabe.
Repères : les fichiers d'export gardent l'ISO (AAAA-MM-JJ) pour éviter toute ambiguïté.
Réf. : FAO ; INRA (2018).

## set.set_units_consistent

### title
Unité {un} : cohérence

### body
Pourquoi : mélanger kg MS et kg tel quel fausse toute ration.
Conduite : unité {un} en {sy} : valeurs nutritionnelles par kg de matière sèche, quantités distribuées en kg tel quel.
Repères : litres ≠ kg, pourcentage ≠ gramme ; vérifiez l'unité avant chaque comparaison ou total.
Réf. : INRA (2018) ; FAO.

## set.set_breed_gestation

### title
Gestation {br} : ≈ {d} j

### body
Pourquoi : la date prévisionnelle d'agnelage dépend directement de ce réglage.
Conduite : race {br}, portée {li} : configurez la durée (repère ≈ {d} j) dans la fiche race.
Repères : 147–151 j selon race ; les portées multiples raccourcissent de 1 à 3 j ; une valeur fausse décale toute la préparation.
Réf. : INRA (2018) ; Pugh & Baird (2012).

## set.set_growth_targets

### title
Objectifs {br} / {sy}

### body
Pourquoi : sans cible, un GMQ ne dit pas si la croissance suffit.
Conduite : race {br} en {sy} : configurez les objectifs de poids par race, sexe et âge.
Repères : ajustez au marché visé (Aïd, boucherie) ; une cible irréaliste décourage et masque les vrais retards.
Réf. : NRC (2007) ; INRA (2018).

## set.set_feed_values

### title
Aliment {fd} : analyse

### body
Pourquoi : les tables génériques cachent des écarts de 20 % entre lots.
Conduite : aliment {fd} en {sy} : les valeurs préchargées sont indicatives ; une analyse laboratoire les remplace.
Repères : MS, énergie, MAT, NDF, calcium, phosphore et prix par kg tel quel ; réanalysez à chaque changement de fournisseur.
Réf. : INRA (2018) ; NRC (2007).

## set.set_medication_defaults

### title
Médicament {wd} : {d}

### body
Pourquoi : des délais par défaut erronés se propagent à chaque traitement.
Conduite : classe {wd}, au {d} : configurez les délais par défaut ; ils préremplissent mais restent modifiables par acte.
Repères : la notice du produit fait toujours foi ; enregistrez le numéro de lot et le prescripteur.
Réf. : WOAH ; Merck Veterinary Manual.

## set.set_vaccine_schedule

### title
Vaccin {vc} : rappel

### body
Pourquoi : un intervalle mal configuré produit des rappels faux.
Conduite : vaccin {vc}, repère {w} : configurez les jours de rappel ; le prochain est calculé et affiché au tableau de bord.
Repères : clostridioses rappel annuel, brebis 4–6 semaines avant agnelage ; ajustez avec le vétérinaire selon le risque local.
Réf. : Pugh & Baird (2012) ; WOAH.

## set.set_review_season

### title
Réglages {s} : {task}

### body
Pourquoi : les réglages dérivent avec la conduite et le marché.
Conduite : en {s}, tâche {task} : revoyez devise, objectifs, délais et calendrier vaccinal à chaque saison.
Repères : une revue avant la lutte et avant l'agnelage évite la plupart des erreurs de saisie.
Réf. : Sargison (2008) ; FAO.
