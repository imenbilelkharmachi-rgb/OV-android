---
type: knowledge
lang: en
scope: sync
---

# Dictionary

| key | text |
| --- | --- |
| th_sync | Sync |
| th_security | Security |
| th_data | Data quality |
| th_backup | Backup |
| rec_birth | birth |
| rec_mating | mating |
| rec_weighing | weighing |
| rec_treatment | treatment |
| rec_sale | sale |
| rec_death | death |
| rec_movement | movement |
| cf_edit | edit |
| cf_delete | delete |
| cf_price | price |
| cf_weight | weight |
| cf_health | health |
| cf_move | transfer |
| cf_note | note |
| at_photo | photo |
| at_vet | vet report |
| at_lab | lab result |
| at_invoice | invoice |
| at_contract | contract |
| at_id | identification |
| at_other | other |
| pm_bluetooth | Bluetooth |
| pm_nearby | nearby devices |
| pm_wifi | Wi-Fi |
| pm_location | location |
| sd_breed | breed |
| sd_feed | feed |
| sd_location | location |
| sd_lot | lot |
| sd_partner | partner |
| sd_med | medication |
| sd_vaccine | vaccine |
| ck_count | headcounts |
| ck_code | codes |
| ck_weight | weights |
| ck_health | health |
| ck_price | prices |
| ck_file | files |
| ck_conflict | conflicts |

# Templates

## syn.syn_pair_verify

### title
Pairing: {n}-digit code

### body
Why: an unknown device could intercept the connection and read your data.
How: in {sy}, on {d}: verify the same {n}-digit code on BOTH screens before approving.
Benchmarks: different codes, reject; trust comes from the code, never from the displayed name.
Ref.: WOAH; FAO.

## syn.syn_same_schema

### title
Schema: same version

### body
Why: two different database versions may interpret the same fields differently.
How: in {sy}, marker {w}: update both apps before syncing.
Benchmarks: sync is refused when schemas differ; that is protection, not a fault.
Ref.: FAO; INRA (2018).

## syn.syn_incremental_cursor

### title
Cursor: incremental

### body
Why: re-transferring the whole history every time is slow and fragile.
How: in {sy}, marker {w}: sync pulls only versions beyond the stored cursor.
Benchmarks: the cursor is kept per device; a cut resumes where it stopped.
Ref.: FAO; INRA (2018).

## syn.syn_tombstone_propagate

### title
Deletion {rec}: propagate

### body
Why: physically deleting a row prevents other devices from learning the deletion.
How: record {rec} in {sy}: logical deletion propagates as a marker.
Benchmarks: the row stays in the database with its deletion date; it leaves lists and totals.
Ref.: FAO; INRA (2018).

## syn.syn_conflict_keep_both

### title
Conflict {cf}: two versions

### body
Why: overwriting a version without showing it loses an entry.
How: conflict {cf} in {sy}: both versions are kept and shown side by side.
Benchmarks: no version is lost silently; you decide, not the algorithm.
Ref.: FAO; INRA (2018).

## syn.syn_conflict_resolve

### title
Conflict {cf}: resolve

### body
Why: an unresolved conflict lets two truths circulate.
How: conflict {cf} in {sy}: choose the version to keep; it becomes authoritative and propagates.
Benchmarks: the discarded version stays traced in the conflict; resolve before publishing a report.
Ref.: FAO; Sargison (2008).

## syn.syn_lww_deterministic

### title
Tie-break: deterministic

### body
Why: without an identical tie-break rule on both sides, devices diverge.
How: in {sy}, marker {w}: timestamp then device identifier break ties, in the same order everywhere.
Benchmarks: convergence guaranteed without coordination; a concurrent edit is still flagged as a conflict.
Ref.: FAO; INRA (2018).

## syn.syn_file_resume

### title
File {at}: resume

### body
Why: re-transferring a whole file after a cut wastes time and battery.
How: file {at} in {sy}: resume restarts from the size already received.
Benchmarks: the hash is verified before publishing; a partial file is never published as is.
Ref.: FAO; WOAH.

## syn.syn_file_hash

### title
File {at}: hash

### body
Why: a file altered in transit must be refused, not stored.
How: file {at} in {sy}: the SHA-256 hash is verified on receipt.
Benchmarks: different hash, file refused and re-transferred; no binary published silently.
Ref.: FAO; WOAH.

## syn.syn_no_server

### title
Direct: no server

### body
Why: a third-party server would see all your farm data.
How: in {sy}, on {d}: sync is direct between devices, no Internet and no server.
Benchmarks: data never leaves the local network; no cloud connection is used.
Ref.: WOAH; FAO.

## syn.syn_permissions

### title
Permission {pm}: nearby

### body
Why: an unnecessary permission widens the exposure surface.
How: permission {pm}, marker {w}: grant only nearby-device permissions.
Benchmarks: the app requests no location permission; refuse any unusual request.
Ref.: WOAH; FAO.

## syn.syn_keep_screen_on

### title
Screen on: session

### body
Why: in the background the system may cut the radio link.
How: in {sy}, on {d}: keep the screen on and the app in the foreground during the session.
Benchmarks: two devices side by side, enough battery; a cut resumes and loses nothing.
Ref.: FAO; INRA (2018).

## syn.syn_backup_before

### title
Back up before sync

### body
Why: a sync can create conflicts you must be able to undo.
How: in {sy}, on {d}: make an encrypted backup before any sync.
Benchmarks: on a major conflict the backup lets you return to the previous state.
Ref.: FAO; WOAH.

## syn.syn_idempotent_replay

### title
Replay: no duplicate

### body
Why: replaying a session must never duplicate a write.
How: in {sy}, marker {w}: the remote journal is mirrored by identifier; reapplying changes nothing.
Benchmarks: retry freely after a cut; counters must not inflate.
Ref.: FAO; INRA (2018).

## syn.syn_version_floor

### title
Floor: never regress

### body
Why: if the local counter regresses, other devices ignore your future writes.
How: in {sy}, marker {w}: the local version floor never goes back, even after a restore.
Benchmarks: after a restore, check that your new entries do reach the peer.
Ref.: FAO; INRA (2018).

## syn.syn_attachment_private

### title
Attachment {at}: private storage

### body
Why: a veterinary document should not be readable by other apps.
How: attachment {at} in {sy}: received files go to private storage.
Benchmarks: no business file passes through a public folder; sharing uses a temporary link.
Ref.: WOAH; FAO.

## syn.syn_partial_clean

### title
Partial: clean up

### body
Why: an orphan partial file wastes space and could be published by mistake.
How: in {sy}, on {d}: partials are cleaned after success, otherwise resumed or deleted.
Benchmarks: never publish a partial; the hash is verified before any storage.
Ref.: FAO; INRA (2018).

## syn.syn_direction_both

### title
Both directions

### body
Why: a read-only device never transmits its own entries.
How: in {sy}, marker {w}: each session pulls THEN serves; both devices converge.
Benchmarks: open the screen on both devices; one shares, the other searches.
Ref.: FAO; INRA (2018).

## syn.syn_timeout_retry

### title
Timeout: retry

### body
Why: a device that stops responding blocks the session.
How: in {sy}, on {d}: retry; resume is automatic from the stored cursor.
Benchmarks: bring devices closer, check battery and permissions; no data is lost.
Ref.: FAO; INRA (2018).

## syn.syn_untrusted_refuse

### title
Unapproved: refuse

### body
Why: approving an unverified device opens access to the whole flock.
How: in {sy}, on {d}: an unapproved device is refused.
Benchmarks: trust is established by the security code, never by the name; revoke a lost peer.
Ref.: WOAH; FAO.

## syn.syn_audit_log

### title
Audit: no data

### body
Why: a log containing names or amounts becomes a leak itself.
How: in {sy}, marker {w}: the log traces operations, without sensitive data.
Benchmarks: it serves diagnosis, not rebuilding the farm; automatic rotation.
Ref.: WOAH; FAO.

## syn.syn_seed_ids

### title
Reference {sd}: stable identifier

### body
Why: two devices each creating their own references produce duplicates.
How: reference {sd} in {sy}: preloaded data carries deterministic identifiers.
Benchmarks: same breed, same feed, same identifier everywhere; no manual merge needed.
Ref.: FAO; INRA (2018).

## syn.syn_changelog_mirror

### title
Mirror: no duplicate

### body
Why: without a mirror of the remote journal, reapplying creates duplicates.
How: in {sy}, marker {w}: the remote journal is copied by identifier, once only.
Benchmarks: replaying a session leaves counters identical; that is the test after a cut.
Ref.: FAO; INRA (2018).

## syn.syn_session_resume

### title
Session: resume

### body
Why: a lost session forces you to start over.
How: in {sy}, on {d}: session state is stored for resume after interruption.
Benchmarks: both devices need not be available at the same time; retry later.
Ref.: FAO; INRA (2018).

## syn.syn_post_sync_check

### title
After sync: {ck}

### body
Why: without a check after syncing, a divergence goes unnoticed.
How: check {ck} in {sy}: verify after each session that both devices agree.
Benchmarks: headcounts, codes, weights and files must match; otherwise retry and review conflicts.
Ref.: Sargison (2008); FAO.
