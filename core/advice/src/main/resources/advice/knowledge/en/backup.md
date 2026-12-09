---
type: knowledge
lang: en
scope: backup
---

# Dictionary

| key | text |
| --- | --- |
| th_backup | Backup |
| th_security | Security |
| th_data | Data quality |
| th_sync | Sync |
| th_settings | Settings & configuration |
| pw_length | length |
| pw_unique | uniqueness |
| pw_secret | secrecy |
| pw_store | storage |
| pw_change | change |
| pw_backup | backup |
| pw_restore | restore |
| bk_full | full |
| bk_incremental | incremental |
| bk_auto | auto |
| bk_pre | pre-restore |
| dm_flock | flock |
| dm_repro | reproduction |
| dm_health | health |
| dm_nutrition | nutrition |
| dm_production | production |
| dm_econ | economics |
| dm_infra | infrastructure |
| rec_birth | birth |
| rec_mating | mating |
| rec_weighing | weighing |
| rec_treatment | treatment |
| rec_sale | sale |
| rec_death | death |
| rec_movement | movement |
| at_photo | photo |
| at_vet | vet report |
| at_lab | lab result |
| at_invoice | invoice |
| at_contract | contract |
| at_id | identification |
| at_other | other |
| st_files | files |
| st_db | database |
| st_prefs | preferences |
| st_cache | cache |
| st_backup | backups |
| st_reports | reports |
| st_audit | audit |
| sh_file | file |
| sh_email | email |
| sh_messenger | messenger |
| sh_usb | USB |
| set_language | language |
| set_currency | currency |
| set_farm | farm |
| set_milk | milk |
| set_contrast | contrast |
| set_advice | advice |
| set_backup | backup |

# Templates

## bak.bak_three_two_one

### title
{n}-2-1 rule

### body
Why: a single copy on the same device is not a backup.
How: in {sy}, on {d}: apply the {n}-2-1 rule, that is {n} copies, 2 media, 1 offsite.
Benchmarks: theft, fire, failure: only the offsite copy survives; check it regularly.
Ref.: FAO; WOAH.

## bak.bak_daily_auto

### title
Daily automatic backup

### body
Why: a failure without a backup erases years of data.
How: in {sy}, on {d}: enable the daily encrypted automatic backup.
Benchmarks: the key is device-bound; to transfer, make a manual password backup.
Ref.: FAO; WOAH.

## bak.bak_password_portable

### title
Password: ≥ {n} characters

### body
Why: without a password the archive is restorable only on this device.
How: rule {pw} in {sy}: at least {n} characters for a portable archive; the password is never stored.
Benchmarks: lost means unrecoverable archive; keep it off the device, in a safe place.
Ref.: FAO; WOAH.

## bak.bak_device_bound

### title
Device-bound key

### body
Why: an exportable key could be copied along with the archive.
How: in {sy}, on {d}: automatic backup uses a non-exportable key bound to the device.
Benchmarks: restore possible only here; change device via a password archive.
Ref.: FAO; WOAH.

## bak.bak_verify_before_restore

### title
Verify before restoring

### body
Why: a corrupted archive must never overwrite healthy data.
How: kind {bk}, on {d}: verify full integrity before any restore.
Benchmarks: the check decrypts and recomputes every hash without applying anything.
Ref.: FAO; WOAH.

## bak.bak_safety_before_restore

### title
Safety backup

### body
Why: a failed restore can leave the database half modified.
How: kind {bk}, on {d}: a safety backup is created automatically before applying.
Benchmarks: if it fails the restore is cancelled; you can roll back.
Ref.: FAO; WOAH.

## bak.bak_incremental_chain

### title
Incremental: chain

### body
Why: an incremental holds only the changes since its base.
How: kind {bk}, marker {w}: keep the full base and the order of the chain.
Benchmarks: without the base the incremental is unusable; on a new device prefer a full archive.
Ref.: FAO; INRA (2018).

## bak.bak_selective_merge

### title
Merge {dm}: by identifier

### body
Why: replacing a whole domain would destroy linked local records.
How: domain {dm} in {sy}: selective merge matches by identifier and preserves local children.
Benchmarks: a missing reference makes the merge refuse: select the dependent domains.
Ref.: FAO; INRA (2018).

## bak.bak_full_replace

### title
Full replacement

### body
Why: full replacement overwrites everything, including today's entries.
How: kind {bk}, on {d}: verify the archive, then confirm knowingly.
Benchmarks: a safety backup is created first; note the date of the restored archive.
Ref.: FAO; WOAH.

## bak.bak_schema_version

### title
Schema: version

### body
Why: an archive created by a newer version describes fields unknown here.
How: in {sy}, marker {w}: update the app before restoring.
Benchmarks: refusal is protection; never force the import of a newer schema.
Ref.: FAO; INRA (2018).

## bak.bak_tombstone_preserve

### title
Logical deletion {rec}: kept

### body
Why: losing deletion markers would bring deleted rows back.
How: record {rec} in {sy}: logical deletions travel in the archive.
Benchmarks: after restore, deleted rows stay out of lists and totals.
Ref.: FAO; INRA (2018).

## bak.bak_identity_excluded

### title
Device identity: excluded

### body
Why: restoring another device's identity would break synchronisation.
How: in {sy}, on {d}: device identity is never included in the archive.
Benchmarks: on a new device its own identity is kept; peers recognise you again.
Ref.: FAO; INRA (2018).

## bak.bak_attachments_hash

### title
Attachment {at}: hash

### body
Why: a modified attachment must not be published as authentic.
How: attachment {at} in {sy}: every file is verified by its SHA-256 hash.
Benchmarks: different hash means refused file; a missing binary leaves the row but not the document.
Ref.: FAO; WOAH.

## bak.bak_encrypt_aes

### title
AES-{n} encryption

### body
Why: a plaintext archive exposes the whole farm to whoever finds it.
How: in {sy}, marker {w}: the archive is encrypted with authenticated AES-{n}-GCM.
Benchmarks: each block is bound to the header; any alteration or truncation is detected.
Ref.: WOAH; FAO.

## bak.bak_kdf_argon

### title
Derivation: {n} MiB

### body
Why: a short password is guessed by mass trial.
How: rule {pw} in {sy}: Argon2id derivation uses {n} MiB of memory and several passes.
Benchmarks: the cost slows the attack; still choose a long, unique password.
Ref.: FAO; WOAH.

## bak.bak_retention_auto

### title
Auto retention: {n}

### body
Why: without a limit, backups saturate storage.
How: in {sy}, on {d}: keep {n} automatic backups; the oldest are pruned.
Benchmarks: pruning never touches manual archives or the offsite copy.
Ref.: FAO; INRA (2018).

## bak.bak_retention_pre

### title
Pre-restore retention: {n}

### body
Why: a failed restore must be undoable.
How: in {sy}, on {d}: keep {n} pre-restore backups.
Benchmarks: they let you return to the previous state; do not delete them manually.
Ref.: FAO; INRA (2018).

## bak.bak_offsite_copy

### title
Offsite copy: {s}

### body
Why: the local copy vanishes with the device in theft or fire.
How: in {s}, on {d}: keep an encrypted copy away from the farm site.
Benchmarks: distinct medium, distinct place; test restoring that copy at least once a season.
Ref.: FAO; WOAH.

## bak.bak_test_restore

### title
Test the restore

### body
Why: a never-tested backup is not a reliable backup.
How: in {sy}, marker {w}: test the restore regularly, on a spare device if possible.
Benchmarks: check the password, the integrity and the number of restored rows.
Ref.: FAO; Sargison (2008).

## bak.bak_no_public_storage

### title
Storage {st}: private

### body
Why: a file in public storage is readable by other apps.
How: area {st} in {sy}: no backup file in public storage.
Benchmarks: sharing uses a temporary read-only link; revoke after use.
Ref.: WOAH; FAO.

## bak.bak_share_readonly

### title
Share {sh}: read-only

### body
Why: permanent access to an archive is a lasting leak.
How: channel {sh}, marker {w}: share read-only via a temporary link.
Benchmarks: the link expires; never send the password through the same channel as the archive.
Ref.: WOAH; FAO.

## bak.bak_cursor_floor

### title
Version floor

### body
Why: after a restore, a counter that goes back makes your future writes ignored.
How: in {sy}, marker {w}: the local floor never regresses.
Benchmarks: after restore, check that a new entry does reach the peer.
Ref.: FAO; INRA (2018).

## bak.bak_conflict_note

### title
Conflicts after restore

### body
Why: a restore can recreate concurrent edits.
How: in {sy}, on {d}: review and resolve conflicts after every restore.
Benchmarks: do not publish a report while conflicts remain open.
Ref.: FAO; INRA (2018).

## bak.bak_settings_travel

### title
Setting {set}: kept

### body
Why: without settings a restored archive loses currency, language and targets.
How: setting {set} in {sy}: preferences travel in the full archive.
Benchmarks: device identity is excluded; check the currency before the first restored entry.
Ref.: FAO; INRA (2018).

## bak.bak_log_audit

### title
Log: no data

### body
Why: a log holding sensitive data becomes a risk itself.
How: in {sy}, marker {w}: the audit log traces operations, without names or amounts.
Benchmarks: it serves to diagnose a failure, not to rebuild the farm.
Ref.: WOAH; FAO.
