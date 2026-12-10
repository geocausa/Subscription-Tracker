# Outflow engineering quality gates

Audit baseline: v1.1 (10 December 2026). No production release is published without a verified signed update and a documented test result.

## Reliability patch (v1.1.1)
- D01: preserve database files on open/migration failure; test corrupted database. Rescue export and disk-full tests remain open.
- D02/D04/D05/D09: shared validation, bounded CSV parser, strict header/row widths, reject invalid whole import. Legacy invalid-record rescue, JSON fuzzing and input preview remain open.
- D03: explicit CSV and JSON export success/failure, no timestamp before successful close, in-app feedback and private backup result notification. Provider/disk-full and actual notification UI verification required.
- D06/D07: transactional database restore, verified atomic recovery and interrupted-restore journal; recover settings to match the committed database. Test real process kill at each phase, multiple generations and explicit purge semantics.
- F01: separate history totals by currency; do not combine exchange rates. F02: make all currencies visible in current/report totals; define paid-by-others and trial semantics. F03: transactional renewals and stale duplicate-tap guard.
- Date picker uses UTC. Annual leap day anchor preserved. Test date picker UI across time zones.
- Reminder workers re-read records; distinct trial/renewal notification tags; reschedule on boot, time changes, package replacement. Test timing changes, reconciliation after process death, denied permissions, OEM battery restrictions and notification channel behavior.
- Exclude private recovery files from platform backup. Narrow FileProvider paths, improve log sanitization, and test privacy policy.
- U05/U06: remove stale history mirror and move database opening off main thread. Remaining lifecycle, accessibility, rendering and performance work requires dedicated testing.

## Next increments
- Preserve historic payments via archive/cancel state and explicit deletion, add database integrity/indexes and precise monetary model with tested migrations.
- Group all reports by currency, support ISO currency representation, define rounding and trial/paid-by-others semantics.
- Establish Android API 31–36 emulator matrix, Samsung/foldable/large-font/TalkBack tests, storage faults, notification/Doze tests, and signed upgrade tests.
- Stage Android SDK and dependency upgrades independently, lock and verify dependencies, maintain SBOM and run advisory checks. Do not automatically merge upgrades.
- Improve Compose state restoration, localization, resource warnings, release shrink rules, performance benchmarks and documentation.
- Owner-controlled encrypted offline signing-key backup; never commit or disclose key/password. Preserve mapping files and public certificate fingerprint.
- Protect main after CI checks are verified. No secrets in PR jobs.

## Release checklist
1. Clean source checkout, pinned wrapper, unit/instrumentation tests, lint (zero errors), review warnings, validate all supported migration paths.
2. Test exact signed APK on emulator and supported physical devices, including installing over prior release with retained records; verify backup/restore, reminders and error paths.
3. Verify package, version, certificate, permissions and SHA-256; retain signed artifact, test evidence, mapping and dependency inventory.
4. Tag tested source, upload to GitHub draft, verify remote digest, publish and independently download/re-hash. Keep previous releases.
5. Close relevant issues with release link and limitations.

## Reliability milestone 2
- Dashboard estimates are grouped by stored currency, independent of search, and use decimal intermediate sums. Reports include all currencies found in subscriptions or history. No currency conversion is performed. Existing trial/paid-by-others treatment remains a projected contract cost, not a claim of actual payment.
- Normal backups retain strict validation. For legacy invalid records, Settings offers a private unencrypted rescue ZIP containing typed SQLite table rows and preferences. When the database cannot open, the failure screen offers best-effort raw database and recovery-file export without deleting anything. These archives are not normal import files and may require expert manual recovery.
- Two local recovery generations are retained. Rotation validates the older copy before overwriting; failures abort the destructive operation. External backups are still required.
- Backup notifications include the provider display filename where available and record counts. A document provider may not expose its storage path.
- CI now provisions Android SDK explicitly with pinned actions; external pull requests run on GitHub-hosted hardware, not the signing machine.
