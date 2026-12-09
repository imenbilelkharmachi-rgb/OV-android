---
type: knowledge
lang: fr
scope: sync
---

# Dictionary

| key | text |
| --- | --- |
| th_sync | Synchronisation |
| th_security | Sécurité |
| th_data | Qualité des données |
| th_backup | Sauvegarde |
| rec_birth | naissance |
| rec_mating | saillie |
| rec_weighing | pesée |
| rec_treatment | traitement |
| rec_sale | vente |
| rec_death | mortalité |
| rec_movement | mouvement |
| cf_edit | édition |
| cf_delete | suppression |
| cf_price | prix |
| cf_weight | poids |
| cf_health | santé |
| cf_move | transfert |
| cf_note | note |
| at_photo | photo |
| at_vet | rapport vétérinaire |
| at_lab | résultat labo |
| at_invoice | facture |
| at_contract | contrat |
| at_id | identification |
| at_other | autre |
| pm_bluetooth | Bluetooth |
| pm_nearby | appareils à proximité |
| pm_wifi | Wi-Fi |
| pm_location | localisation |
| sd_breed | race |
| sd_feed | aliment |
| sd_location | emplacement |
| sd_lot | lot |
| sd_partner | partenaire |
| sd_med | médicament |
| sd_vaccine | vaccin |
| ck_count | effectifs |
| ck_code | codes |
| ck_weight | poids |
| ck_health | santé |
| ck_price | prix |
| ck_file | fichiers |
| ck_conflict | conflits |

# Templates

## syn.syn_pair_verify

### title
Appariement : code {n} chiffres

### body
Pourquoi : un appareil inconnu pourrait intercepter la connexion et lire vos données.
Conduite : en {sy}, au {d} : vérifiez le même code à {n} chiffres sur les DEUX écrans avant d'approuver.
Repères : codes différents, refusez ; la confiance vient du code, jamais du nom affiché.
Réf. : WOAH ; FAO.

## syn.syn_same_schema

### title
Schéma : même version

### body
Pourquoi : deux versions de base différentes peuvent interpréter les mêmes champs différemment.
Conduite : en {sy}, repère {w} : mettez les deux applications à jour avant de synchroniser.
Repères : la synchronisation est refusée si les schémas diffèrent ; c'est une protection, pas une panne.
Réf. : FAO ; INRA (2018).

## syn.syn_incremental_cursor

### title
Curseur : incrémental

### body
Pourquoi : retransférer tout l'historique à chaque fois est lent et fragile.
Conduite : en {sy}, repère {w} : la synchronisation ne tire que les versions au-delà du curseur enregistré.
Repères : le curseur est conservé par appareil ; une coupure reprend là où elle s'était arrêtée.
Réf. : FAO ; INRA (2018).

## syn.syn_tombstone_propagate

### title
Suppression {rec} : propager

### body
Pourquoi : supprimer physiquement une ligne empêche les autres appareils d'apprendre la suppression.
Conduite : enregistrement {rec} en {sy} : la suppression logique se propage comme marqueur.
Repères : la ligne reste en base avec sa date de suppression ; elle disparaît des listes et des totaux.
Réf. : FAO ; INRA (2018).

## syn.syn_conflict_keep_both

### title
Conflit {cf} : deux versions

### body
Pourquoi : écraser une version sans la montrer fait perdre une saisie.
Conduite : conflit {cf} en {sy} : les deux versions sont conservées et affichées côte à côte.
Repères : aucune version n'est perdue en silence ; c'est vous qui tranchez, pas l'algorithme.
Réf. : FAO ; INRA (2018).

## syn.syn_conflict_resolve

### title
Conflit {cf} : résoudre

### body
Pourquoi : un conflit non résolu laisse deux vérités circuler.
Conduite : conflit {cf} en {sy} : choisissez la version à garder ; elle devient officielle et se propage.
Repères : la version écartée reste tracée dans le conflit ; résolvez avant de publier un rapport.
Réf. : FAO ; Sargison (2008).

## syn.syn_lww_deterministic

### title
Départage : déterministe

### body
Pourquoi : sans règle de départage identique des deux côtés, les appareils divergent.
Conduite : en {sy}, repère {w} : l'horodatage puis l'identifiant d'appareil départagent, dans le même ordre partout.
Repères : convergence garantie sans coordination ; une édition concurrente reste signalée comme conflit.
Réf. : FAO ; INRA (2018).

## syn.syn_file_resume

### title
Fichier {at} : reprise

### body
Pourquoi : retransférer un fichier entier après une coupure gaspille du temps et de la batterie.
Conduite : fichier {at} en {sy} : la reprise repart de la taille déjà reçue.
Repères : l'empreinte est vérifiée avant publication ; un fichier partiel n'est jamais publié tel quel.
Réf. : FAO ; WOAH.

## syn.syn_file_hash

### title
Fichier {at} : empreinte

### body
Pourquoi : un fichier altéré en transit doit être refusé, pas enregistré.
Conduite : fichier {at} en {sy} : l'empreinte SHA-256 est vérifiée à la réception.
Repères : empreinte différente, fichier refusé et retransfert ; aucun binaire publié en silence.
Réf. : FAO ; WOAH.

## syn.syn_no_server

### title
Direct : sans serveur

### body
Pourquoi : un serveur tiers verrait toutes vos données d'élevage.
Conduite : en {sy}, au {d} : la synchronisation est directe entre appareils, sans Internet ni serveur.
Repères : les données ne quittent jamais le réseau local ; aucune connexion infonuagique n'est utilisée.
Réf. : WOAH ; FAO.

## syn.syn_permissions

### title
Permission {pm} : proximité

### body
Pourquoi : une permission inutile élargit la surface d'exposition.
Conduite : permission {pm}, repère {w} : n'accordez que les permissions d'appareils à proximité.
Repères : aucune permission de localisation n'est demandée par l'application ; refusez toute demande inhabituelle.
Réf. : WOAH ; FAO.

## syn.syn_keep_screen_on

### title
Écran allumé : session

### body
Pourquoi : en arrière-plan, le système peut couper la liaison radio.
Conduite : en {sy}, au {d} : gardez l'écran allumé et l'application au premier plan pendant la session.
Repères : deux appareils côte à côte, batterie suffisante ; une coupure se reprend, elle ne perd rien.
Réf. : FAO ; INRA (2018).

## syn.syn_backup_before

### title
Sauvegarder avant sync

### body
Pourquoi : une synchronisation peut créer des conflits qu'il faut pouvoir défaire.
Conduite : en {sy}, au {d} : faites une sauvegarde chiffrée avant toute synchronisation.
Repères : en cas de conflit majeur, la sauvegarde permet de revenir à l'état précédent.
Réf. : FAO ; WOAH.

## syn.syn_idempotent_replay

### title
Rejeu : sans doublon

### body
Pourquoi : rejouer une session ne doit jamais dupliquer une écriture.
Conduite : en {sy}, repère {w} : le journal distant est miroité par identifiant ; réappliquer ne change rien.
Repères : relancez sans crainte après une coupure ; les compteurs ne doivent pas gonfler.
Réf. : FAO ; INRA (2018).

## syn.syn_version_floor

### title
Plancher : ne pas reculer

### body
Pourquoi : si le compteur local régresse, les autres appareils ignorent vos futures écritures.
Conduite : en {sy}, repère {w} : le plancher de versions local ne recule jamais, même après restauration.
Repères : après une restauration, vérifiez que vos nouvelles saisies remontent bien chez le pair.
Réf. : FAO ; INRA (2018).

## syn.syn_attachment_private

### title
Pièce {at} : stockage privé

### body
Pourquoi : un document vétérinaire n'a pas à être lisible par d'autres applications.
Conduite : pièce {at} en {sy} : les fichiers reçus vont en stockage privé.
Repères : aucun fichier métier ne transite par un dossier public ; le partage passe par un lien temporaire.
Réf. : WOAH ; FAO.

## syn.syn_partial_clean

### title
Partiel : nettoyer

### body
Pourquoi : un fichier partiel orphelin occupe de la place et peut être publié par erreur.
Conduite : en {sy}, au {d} : les partiels sont nettoyés après succès, repris ou supprimés sinon.
Repères : jamais de publication d'un partiel ; l'empreinte est vérifiée avant tout enregistrement.
Réf. : FAO ; INRA (2018).

## syn.syn_direction_both

### title
Deux directions

### body
Pourquoi : un appareil seulement lecteur ne transmet jamais ses propres saisies.
Conduite : en {sy}, repère {w} : chaque session tire PUIS sert ; les deux appareils convergent.
Repères : ouvrez l'écran sur les deux appareils ; l'un partage, l'autre recherche.
Réf. : FAO ; INRA (2018).

## syn.syn_timeout_retry

### title
Délai dépassé : relancer

### body
Pourquoi : un appareil qui ne répond plus bloque la session.
Conduite : en {sy}, au {d} : relancez ; la reprise est automatique depuis le curseur enregistré.
Repères : rapprochez les appareils, vérifiez batterie et permissions ; aucune donnée n'est perdue.
Réf. : FAO ; INRA (2018).

## syn.syn_untrusted_refuse

### title
Non approuvé : refuser

### body
Pourquoi : approuver un appareil non vérifié ouvre l'accès à tout le cheptel.
Conduite : en {sy}, au {d} : un appareil non approuvé est refusé.
Repères : la confiance s'établit par le code de sécurité, jamais par le nom ; révoquez un pair perdu.
Réf. : WOAH ; FAO.

## syn.syn_audit_log

### title
Audit : sans données

### body
Pourquoi : un journal contenant des noms ou des montants devient lui-même une fuite.
Conduite : en {sy}, repère {w} : le journal trace les opérations, sans données sensibles.
Repères : il sert à diagnostiquer, pas à reconstituer l'élevage ; rotation automatique.
Réf. : WOAH ; FAO.

## syn.syn_seed_ids

### title
Référence {sd} : identifiant stable

### body
Pourquoi : deux appareils qui créent chacun leurs références produisent des doublons.
Conduite : référence {sd} en {sy} : les données préchargées portent des identifiants déterministes.
Repères : même race, même aliment, même identifiant partout ; aucune fusion manuelle nécessaire.
Réf. : FAO ; INRA (2018).

## syn.syn_changelog_mirror

### title
Miroir : sans doublon

### body
Pourquoi : sans miroir du journal distant, une réapplication crée des doublons.
Conduite : en {sy}, repère {w} : le journal distant est copié par identifiant, une seule fois.
Repères : rejouer une session laisse les compteurs identiques ; c'est le test à faire après une coupure.
Réf. : FAO ; INRA (2018).

## syn.syn_session_resume

### title
Session : reprise

### body
Pourquoi : une session perdue oblige à tout recommencer.
Conduite : en {sy}, au {d} : l'état de session est enregistré pour reprise après interruption.
Repères : les deux appareils n'ont pas besoin d'être disponibles en même temps ; relancez plus tard.
Réf. : FAO ; INRA (2018).

## syn.syn_post_sync_check

### title
Après sync : {ck}

### body
Pourquoi : sans contrôle après synchronisation, une divergence passe inaperçue.
Conduite : contrôle {ck} en {sy} : vérifiez après chaque session que les deux appareils concordent.
Repères : effectifs, codes, poids et fichiers doivent correspondre ; sinon relancez et examinez les conflits.
Réf. : Sargison (2008) ; FAO.
