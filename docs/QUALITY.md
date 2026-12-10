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

## Reliability milestone 3 — fault injection and reminders
- The Android instrumentation suite enforces SQLite `max_page_count`, proves a direct write returns SQLITE_FULL, then verifies a failed restore retains all original rows and settings after reopening the DB. This is a database storage quota test, not a complete-device ENOSPC test.
- `scripts/test-restore-faults.sh emulator-5554` runs two real process-death checks on the installed debug APK and instrumentation APK: after preferences commit but before database commit, and after database commit but before clearing the journal. The script refuses non-emulator serials. The normal instrumentation invocation skips this deliberate termination test; run it separately.
- Reconciliation checks the persisted subscriptions and WorkManager schedules on launch, reboot/time change, and periodically (six-hour requested interval). Stable delivery keys suppress repeated posts for the same reminder; a crash between notification posting and the ledger write may still repeat the same notification. Android may delay background work, so exact-time delivery is not guaranteed.
- Settings exposes a notification-permission warning and Android notification settings. Backup completion feedback remains visible in-app even if notifications are blocked. Delivery is retried by reconciliation when permissions are restored and the reminder date is still eligible.
- Remaining verification: actual filesystem/provider ENOSPC, power-loss/storage-device durability, OEM battery restrictions and full Android-version/device matrix; inspect accessibility and large-data scheduling performance. The local and GitHub-hosted build gates remain mandatory.

## Reliability milestone 4 — layout and editor
- Signed 8b785ad build upgraded from v1.1 with all data intact. API34 home navigation and totals passed at 200% font, 320dp narrow, tablet-like 1029dp and landscape. A scheduled reminder appeared once in forced deep idle. Six locale resource sets each have 218 entries; this is completeness, not a linguistic review.
- Rotation previously discarded unsaved subscription drafts. Editor state is now held by the Activity ViewModel, which survives configuration changes without storing large notes in a saved-state Bundle. This does not guarantee unsaved input survives process death. Regression script: scripts/test-editor-rotation.py emulator-5554 (dedicated test emulator only).

## Foldable and Android 17 release gates
- API36 generic 7.6-inch fold-in AVD: verified CLOSED, HALF_OPENED and OPENED hinge states using emulator controls. Headless display did not resize automatically, so an independent 884x2208 cover-width override and reset to 1768x2208 exercised configuration changes. Unsaved editor name and open Settings/Spending reports survived. This is not proof of physical Samsung cover-screen or hinge geometry behavior. Reproduce with scripts/test-foldable.py emulator-5554 on an installed debug APK in an isolated foldable AVD.
- Test API37.0, split-screen, horizontal-fold/flip posture and actual cover-to-inner continuity on a physical device where available. Use standard Android window size and posture, not manufacturer checks. Small external flip displays may have vendor restrictions.

## Signed candidate and horizontal fold test
- Candidate built from 509d52f, SHA256 791c194c709f47dd188d7d6f9c67e580701de4b7c5989cefac449c447f947b06, same signing certificate as v1.1; exact in-place upgrade and full JSON data comparison passed on API34.
- Rotation regression now locks and verifies the actual display rotation, scrolls the editor if required and checks keyboard visibility before Back. Signed API34 passed. Generic API36 6.7-inch horizontal fold AVD verified actual hinge states using direct sensor controls and separate 1080x1318 viewport override; signed draft, Settings, reports and rotation tests passed. Earlier rotation tests did not independently assert actual orientation.
- API37.0 generic fold image installed and booted. Default 800MB userdata was too small; disposable AVD expanded to 6GB. System SurfaceFlinger/RegionSampling crashes and package service broken pipe prevented app installation across SwiftShader, ANGLE and disabled GLDMA/GLDMA2 attempts. Android 17 app compatibility remains unverified; emulator crash logs retained off-repo.

## Android 17 verification
- Updated command-line tools to 24.0 alongside 12.0; recreated AVD with target=android-37.0, 6GB userdata, software renderer. Graphics stability check passed and APK installation succeeded; prior invalid android-0 AVD plus older tools were a likely contributor, not a separately isolated causal proof. API37 ordinary integration suite passed (11 executed, one deliberate process-termination case skipped and run separately); both real process-death recovery phases passed. Signed candidate from 509d52f passed generic book-style hinge states, independent 884x2208 and full-size viewport transitions, Settings and Spending reports retention; verified actual landscape and portrait rotation retained the draft. UIAutomator intermittently returns null root during transitions; fresh hierarchy retry prevents stale dump reuse. One rotation run failed before rotation because text entry was not verified; independent rerun passed. Physical Samsung and manufacturer-specific covers remain untested.

## Supported Android API matrix completion
- API31, 32 and 33: each passed 11 ordinary on-device integration tests (the deliberate process-termination case is skipped in ordinary invocation); both separate real process-death restore/recovery scenarios passed on each API. Signed 509d52f candidate installed and retained unsaved editor name across verified actual portrait/landscape rotations on each. No Android notification runtime permission grant was attempted on API31/32, where it does not exist. API32 UIAutomator emitted one transient null root; fresh-dump retry succeeded.
- Core integration and restore recovery coverage now spans API31 through API37. This is emulator coverage, not exhaustive device, feature, OEM battery-policy or accessibility certification.

## Actual Android 17 split-screen
- Signed 509d52f candidate tested on API37 book-style foldable alongside Android Settings. Real WindowManager Shell split entry, stage swap and exit; dumpsys confirmed visible multi-window tasks and subsequent fullscreen. Verified three unsaved fields (name, 12.34 amount and notes) before/after each transition by UIAutomator. First automated attempt inadvertently scrolled outside the editor after resizing; restricted scroll to editor ScrollView and reran successfully. Independent initial name-only test also passed. Reproduce with scripts/test-split-screen.py emulator-5554 on a dedicated compatible emulator.
- This does not establish every split ratio, floating-window or physical OEM behaviour; additional adaptive/accessibility tests remain.

## Adaptive editor and dialog continuity
- Reproduced subscription details dismissal on actual landscape rotation in signed 509d52f. Fixed by retaining stable target IDs, resolving current visible subscription rows, and retaining reset and editor picker dialog flags across configuration changes.
- Editor price/billing fields stack for content width below 340dp or font scale >=1.5; reminder choices/toggles and pending actions wrap; chip/toggle selection semantics, persistent text field labels and minimum 48dp touch heights improve accessibility.
- API34 debug build: 27 unit tests and ordinary instrumentation (11 executed plus deliberate skip) passed. Synthetic full backup restore confirmation, details and reset warning/confirmation stages retained through actual rotations, reset cancelled with fixture intact. 320dp/200% font UI hierarchy check passed for name, amount, reminder choices, vibration and notes. Reproduce using scripts/test-adaptive.py with synthetic fixture. External document picker rotation attempt was blocked by UIAutomator/picker issue; only confirmation after picker selection is verified. Visual review, actual TalkBack, full signed regression still pending.

## Release privacy hardening
- Signed 20f49a0 candidate built with release lint/R8, verified certificate, exact public v1.1 upgrade with all fields/history/settings retained and signed adaptive API34 checks passed. Candidate SHA256 4f6ef7d268a9daee893cd4431a78f6abe2c6d03f29ba02a383a1ad7522662c36. Superseded by subsequent privacy changes; do not publish old candidate.
- Narrowed FileProvider roots to exports/ and crashes/ rather than whole private files/cache; CSV cache export now creates exports/. Android tests reject URI creation for unrelated private files and verify allowed synthetic exports/logs can be read. Private pre-import recovery still uses internal file URI.
- Notification launch extras require app-private random capability and matching current delivered renewal plan; consume extra once to prevent replay on rotation. Old notifications without token open the app but cannot force pending state. Android test rejects missing/incorrect tokens and stale/undelivered plans. Actual API34 debug test injected forged launcher extra for a future subscription, verified not pending, then tapped genuine system notification and verified pending.
- New crash traces contain bounded exception class/frame/line data without exception/suppressed messages or thread names. Two unit tests check redaction and bound. Existing older crash logs remain unchanged and may contain raw diagnostic content; only explicit sharing exposes them.
- 29 JVM tests passed, API34 integration 13 executed plus deliberate skip passed, both separately killed restore cases recovered. Evidence privacy-build.log, privacy-api34-instrumentation.log, privacy-api34-faults/, reminder-tap-privacy.log, upgrade-20f49a0.log and signed-adaptive-20f49a0-api34.log. Full fresh signed regression, performance and final accessibility remain pending.
