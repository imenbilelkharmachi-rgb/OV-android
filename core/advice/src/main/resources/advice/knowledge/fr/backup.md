---
type: knowledge
lang: fr
scope: backup
---

# Dictionary

| key | text |
| --- | --- |
| th_backup | Sauvegarde |
| th_security | Sécurité |
| th_data | Qualité des données |
| th_sync | Synchronisation |
| th_settings | Réglages & configuration |
| pw_length | longueur |
| pw_unique | unicité |
| pw_secret | secret |
| pw_store | conservation |
| pw_change | changement |
| pw_backup | sauvegarde |
| pw_restore | restauration |
| bk_full | complète |
| bk_incremental | incrémentale |
| bk_auto | automatique |
| bk_pre | pré-restauration |
| dm_flock | cheptel |
| dm_repro | reproduction |
| dm_health | santé |
| dm_nutrition | nutrition |
| dm_production | production |
| dm_econ | économie |
| dm_infra | infrastructure |
| rec_birth | naissance |
| rec_mating | saillie |
| rec_weighing | pesée |
| rec_treatment | traitement |
| rec_sale | vente |
| rec_death | mortalité |
| rec_movement | mouvement |
| at_photo | photo |
| at_vet | rapport vétérinaire |
| at_lab | résultat labo |
| at_invoice | facture |
| at_contract | contrat |
| at_id | identification |
| at_other | autre |
| st_files | fichiers |
| st_db | base |
| st_prefs | préférences |
| st_cache | cache |
| st_backup | sauvegardes |
| st_reports | rapports |
| st_audit | audit |
| sh_file | fichier |
| sh_email | e-mail |
| sh_messenger | messagerie |
| sh_usb | USB |
| set_language | langue |
| set_currency | devise |
| set_farm | exploitation |
| set_milk | lait |
| set_contrast | contraste |
| set_advice | conseils |
| set_backup | sauvegarde |

# Templates

## bak.bak_three_two_one

### title
Règle {n}-2-1

### body
Pourquoi : une seule copie sur le même appareil n'est pas une sauvegarde.
Conduite : en {sy}, au {d} : appliquez la règle {n}-2-1, soit {n} copies, 2 supports, 1 hors site.
Repères : vol, incendie, panne : seule la copie hors site survit ; vérifiez-la régulièrement.
Réf. : FAO ; WOAH.

## bak.bak_daily_auto

### title
Sauvegarde auto quotidienne

### body
Pourquoi : une panne sans sauvegarde efface des années de données.
Conduite : en {sy}, au {d} : activez la sauvegarde automatique chiffrée quotidienne.
Repères : la clé est liée à l'appareil ; pour transférer, faites une sauvegarde manuelle avec mot de passe.
Réf. : FAO ; WOAH.

## bak.bak_password_portable

### title
Mot de passe : ≥ {n} caractères

### body
Pourquoi : sans mot de passe, l'archive n'est restaurable que sur cet appareil.
Conduite : règle {pw} en {sy} : au moins {n} caractères pour une archive portable ; le mot de passe n'est jamais stocké.
Repères : perdu, archive irrécupérable ; conservez-le hors de l'appareil, dans un lieu sûr.
Réf. : FAO ; WOAH.

## bak.bak_device_bound

### title
Clé liée à l'appareil

### body
Pourquoi : une clé exportable pourrait être copiée avec l'archive.
Conduite : en {sy}, au {d} : la sauvegarde automatique utilise une clé non exportable liée à l'appareil.
Repères : restauration possible uniquement ici ; changez d'appareil via une archive à mot de passe.
Réf. : FAO ; WOAH.

## bak.bak_verify_before_restore

### title
Vérifier avant restaurer

### body
Pourquoi : une archive corrompue ne doit jamais écraser des données saines.
Conduite : type {bk}, au {d} : vérifiez l'intégrité complète avant toute restauration.
Repères : le contrôle déchiffre et recalcule chaque empreinte sans rien appliquer.
Réf. : FAO ; WOAH.

## bak.bak_safety_before_restore

### title
Sauvegarde de sécurité

### body
Pourquoi : une restauration ratée peut laisser la base à moitié modifiée.
Conduite : type {bk}, au {d} : une sauvegarde de sécurité est créée automatiquement avant d'appliquer.
Repères : si elle échoue, la restauration est annulée ; vous pouvez revenir en arrière.
Réf. : FAO ; WOAH.

## bak.bak_incremental_chain

### title
Incrémentale : chaîne

### body
Pourquoi : une incrémentale ne contient que les changements depuis sa base.
Conduite : type {bk}, repère {w} : conservez la base complète et l'ordre de la chaîne.
Repères : sans la base, l'incrémentale est inutilisable ; sur un nouvel appareil, préférez une complète.
Réf. : FAO ; INRA (2018).

## bak.bak_selective_merge

### title
Fusion {dm} : par identifiant

### body
Pourquoi : remplacer un domaine entier détruirait les enregistrements locaux liés.
Conduite : domaine {dm} en {sy} : la fusion sélective fusionne par identifiant et préserve les enfants locaux.
Repères : une référence manquante fait refuser la fusion : sélectionnez les domaines dépendants.
Réf. : FAO ; INRA (2018).

## bak.bak_full_replace

### title
Remplacement complet

### body
Pourquoi : le remplacement complet écrase tout, y compris les saisies du jour.
Conduite : type {bk}, au {d} : vérifiez l'archive, puis confirmez en connaissance de cause.
Repères : une sauvegarde de sécurité est créée avant ; notez la date de l'archive restaurée.
Réf. : FAO ; WOAH.

## bak.bak_schema_version

### title
Schéma : version

### body
Pourquoi : une archive créée par une version plus récente décrit des champs inconnus ici.
Conduite : en {sy}, repère {w} : mettez l'application à jour avant de restaurer.
Repères : le refus est une protection ; ne forcez jamais l'import d'un schéma plus récent.
Réf. : FAO ; INRA (2018).

## bak.bak_tombstone_preserve

### title
Suppression logique {rec} : conservée

### body
Pourquoi : perdre les marqueurs de suppression ferait réapparaître des lignes supprimées.
Conduite : enregistrement {rec} en {sy} : les suppressions logiques voyagent dans l'archive.
Repères : après restauration, les lignes supprimées restent exclues des listes et des totaux.
Réf. : FAO ; INRA (2018).

## bak.bak_identity_excluded

### title
Identité d'appareil : exclue

### body
Pourquoi : restaurer l'identité d'un autre appareil casserait la synchronisation.
Conduite : en {sy}, au {d} : l'identité d'appareil n'est jamais incluse dans l'archive.
Repères : sur un nouvel appareil, l'identité propre est conservée ; les pairs vous reconnaissent à nouveau.
Réf. : FAO ; INRA (2018).

## bak.bak_attachments_hash

### title
Pièce {at} : empreinte

### body
Pourquoi : une pièce jointe modifiée ne doit pas être publiée comme authentique.
Conduite : pièce {at} en {sy} : chaque fichier est vérifié par son empreinte SHA-256.
Repères : empreinte différente, fichier refusé ; un binaire absent laisse la ligne mais pas le document.
Réf. : FAO ; WOAH.

## bak.bak_encrypt_aes

### title
Chiffrement AES-{n}

### body
Pourquoi : une archive en clair expose tout l'élevage à qui la trouve.
Conduite : en {sy}, repère {w} : l'archive est chiffrée en AES-{n}-GCM authentifié.
Repères : chaque bloc est lié à l'en-tête ; toute altération ou troncature est détectée.
Réf. : WOAH ; FAO.

## bak.bak_kdf_argon

### title
Dérivation : {n} Mio

### body
Pourquoi : un mot de passe court se devine par essai massif.
Conduite : règle {pw} en {sy} : la dérivation Argon2id utilise {n} Mio de mémoire et plusieurs passes.
Repères : le coût ralentit l'attaque ; choisissez malgré tout un mot de passe long et unique.
Réf. : FAO ; WOAH.

## bak.bak_retention_auto

### title
Rétention auto : {n}

### body
Pourquoi : sans limite, les sauvegardes saturent le stockage.
Conduite : en {sy}, au {d} : gardez {n} sauvegardes automatiques ; les plus anciennes sont purgées.
Repères : la purge ne touche jamais les archives manuelles ni la copie hors site.
Réf. : FAO ; INRA (2018).

## bak.bak_retention_pre

### title
Rétention pré-restauration : {n}

### body
Pourquoi : une restauration ratée doit pouvoir être défaite.
Conduite : en {sy}, au {d} : gardez {n} sauvegardes de pré-restauration.
Repères : elles permettent de revenir à l'état d'avant ; ne les supprimez pas manuellement.
Réf. : FAO ; INRA (2018).

## bak.bak_offsite_copy

### title
Copie hors site : {s}

### body
Pourquoi : la copie locale disparaît avec l'appareil en cas de vol ou d'incendie.
Conduite : en {s}, au {d} : gardez une copie chiffrée hors du site d'élevage.
Repères : support distinct, lieu distinct ; testez la restauration de cette copie au moins une fois par saison.
Réf. : FAO ; WOAH.

## bak.bak_test_restore

### title
Tester la restauration

### body
Pourquoi : une sauvegarde jamais testée n'est pas une sauvegarde fiable.
Conduite : en {sy}, repère {w} : testez la restauration régulièrement, sur un appareil de secours si possible.
Repères : vérifiez le mot de passe, l'intégrité et le nombre de lignes restaurées.
Réf. : FAO ; Sargison (2008).

## bak.bak_no_public_storage

### title
Stockage {st} : privé

### body
Pourquoi : un fichier en stockage public est lisible par d'autres applications.
Conduite : zone {st} en {sy} : aucun fichier de sauvegarde en stockage public.
Repères : le partage passe par un lien temporaire en lecture seule ; révoquez après usage.
Réf. : WOAH ; FAO.

## bak.bak_share_readonly

### title
Partage {sh} : lecture seule

### body
Pourquoi : un accès permanent à une archive est une fuite durable.
Conduite : canal {sh}, repère {w} : partagez en lecture seule via un lien temporaire.
Repères : le lien expire ; n'envoyez jamais le mot de passe par le même canal que l'archive.
Réf. : WOAH ; FAO.

## bak.bak_cursor_floor

### title
Plancher de versions

### body
Pourquoi : après restauration, un compteur qui recule fait ignorer vos futures écritures.
Conduite : en {sy}, repère {w} : le plancher local ne régresse jamais.
Repères : vérifiez après restauration qu'une nouvelle saisie remonte bien chez le pair.
Réf. : FAO ; INRA (2018).

## bak.bak_conflict_note

### title
Conflits après restauration

### body
Pourquoi : une restauration peut recréer des éditions concurrentes.
Conduite : en {sy}, au {d} : examinez et résolvez les conflits après chaque restauration.
Repères : ne publiez pas un rapport tant que des conflits restent ouverts.
Réf. : FAO ; INRA (2018).

## bak.bak_settings_travel

### title
Réglage {set} : conservé

### body
Pourquoi : sans les réglages, une archive restaurée perd devise, langue et objectifs.
Conduite : réglage {set} en {sy} : les préférences voyagent dans l'archive complète.
Repères : l'identité d'appareil est exclue ; vérifiez la devise avant la première saisie restaurée.
Réf. : FAO ; INRA (2018).

## bak.bak_log_audit

### title
Journal : sans données

### body
Pourquoi : un journal contenant des données sensibles devient lui-même un risque.
Conduite : en {sy}, repère {w} : le journal d'audit trace les opérations, sans noms ni montants.
Repères : il sert à diagnostiquer un échec, pas à reconstituer l'élevage.
Réf. : WOAH ; FAO.
