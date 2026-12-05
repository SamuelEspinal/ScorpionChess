# ScorpionChess progress

Last updated: December 5, 2026.

Current focus: finish the legal-highlight/menu/resource checkpoint before measured AI work.

Read alongside [working instructions](../AGENTS.md), [roadmap](ROADMAP.md), [architecture](ARCHITECTURE.md), and [original audit](PROJECT_AUDIT.md).

## Resume here

1. The human-move notification and empty-history guard edits in `Table.java` are present and source-reviewed. The existing 30-test suite passes with these edits and the terminal-evaluator changes; focused GUI behavior checks remain outstanding.
2. Promotion getter, explicit-type factory overload, and lookup compatibility correction are implemented. Lookup again covers `board.getAllLegalMoves()`; `Player.makeMove()` enforces turn/legality. The human chooser is implemented and source-reviewed, including legality before prompting, cancellation, and board/revision checks.
3. PGN promotion parsing and the engine fixes now have focused regressions. Six new test classes plus fixture support add 155 checks: the complete suite has 185 tests, zero failures/errors/skips. See [test coverage and remaining boundaries](../src/test/README.md).
4. New finding F12 is fixed: `Player.makeMove()` rejects move objects owned by another board snapshot (and handles null safely). The stale-move regression reproduced a rollback of unrelated knight moves before this fix and passes afterward.
5. Session extraction is implemented: `application.GameSession` is the sole owner of position, history and revision; Table routes moves, undo, reset and stale-result acceptance through it. Immutable history lists replace Table.MoveLog in panels/export.
6. Session checkpoint `9e0bbfa` was committed and pushed to `feat/chess-bugfix-checkpoint` as requested, retaining the documentation exclusions.
7. Continued with GameController extraction: search ownership, cancellation, turn advancement, promotion acceptance and terminal notification policies are outside Swing. Table supplies worker/dialog/listener adapters; legacy observer/AIThinkTank coordination is removed.
8. Controller checkpoint `cbe890c` and FEN/result checkpoint `a1aefa7` are committed/pushed. Board counters, shared results, repetition identity, and working FEN load/paste/export are implemented. The FEN checkpoint passed 279 headless tests and JAR packaging.
9. PGN checkpoint `7ef6e9e` is committed/pushed: single-game mainline import/export, legal SAN, custom starting FEN, numbering, preserved tags, recorded results and UI file actions. Failed imports preserve the session and active search; saves replace UTF-8 files safely. It passed 352 headless tests and JAR packaging. Comments, annotations and variations are accepted but not retained.
10. Build foundation checkpoint `1890c92` is committed locally: checksum-pinned Maven 3.9.16 wrapper, UTF-8, Java 17 release targeting, JDK/Maven enforcement, pinned verification plugins, stable archive timestamps, CI configuration and build/run documentation. Generated dependency-reduced POM is removed and no longer produced.
11. Build-foundation verification passed 352 unit/regression checks plus two packaged-JAR checks on JDK 17 and JDK 21. The JAR starts outside the source tree, validates the engine and all 13 images, and rejects missing artwork. Consecutive JDK 17 packages had identical hashes. Hosted CI has not run.
12. User authorized direct highlight/menu/resource fixes and requested a commit before AI work. Highlights now use current-player candidates validated through makeMove, including castles and legal en passant, with promotion destinations deduplicated. Empty destinations use dots; capture destinations use rings. Color choices and the highlight toggle redraw immediately.
13. Unavailable piece sets, opening-book play and exchange analysis are disabled and explained. Evaluate Board and Current State open readable dialogs; state lists legal moves for the side to move. Undo/Claim Draw availability is refreshed when opening Options; claims are rejected on computer turns or ended games. Setup applies only after OK, restores current settings on reopening, and validates typed positive whole-number depth.
14. Board/capture icons share a decoded/scaled cache with closed resource streams and preserved aspect ratio. This increment adds 39 headless checks: 15 highlight/policy, six real Swing menu, three setup form and 15 image checks. Clean verify passes 391 Surefire checks plus two packaged-JAR checks (393 total), zero failures/errors/skips. Native top-level dialogs and visual layout remain source-reviewed rather than interactively tested.
15. This checkpoint commits the UI work before AI changes; no AI search/evaluation files were changed. Next: define a measured evaluation baseline and individual conditions for proposed bonuses. Keep native Swing acceptance, disconnected debug feedback, dependency review and Windows release automation outstanding. Bitboard integration stays deferred until parity gates pass. No push was requested for these two local commits.

Working arrangement: explain concrete edits in chat; the user normally changes application code. Direct edits are appropriate when explicitly requested. The user requested this progress document and previously authorized the castling alignment. Routine manual testing assignments are not part of the workflow.

The user authorized direct implementation and separate tested checkpoint commits/pushes for the controller, result/position-metadata with FEN, and the following PGN step on this branch, followed by a detailed explanation. Supporting AI documents remain excluded as requested.

The subsequent UI request authorizes direct highlight/menu/resource work and commits before moving to AI. The already verified build foundation is saved separately; this UI checkpoint follows it. AI changes are not part of either checkpoint.

## Status meanings

- **Implemented:** inspected code contains the change; targeted behavioral verification may remain.
- **Verified:** the stated check ran and passed on the described revision of the working tree.
- **Pending:** discussed but not yet present, or not yet confirmed.
- **Outstanding:** planned work that has not started.
- **Deferred:** retained in the roadmap for a later stage.

No roadmap phase is complete yet. Some immediate fixes span phases 1, 2, and 3; this is intentional containment of active bugs, not completion of those phases.

## Audit finding coverage

| Finding | Status | Implemented change or remaining scope | Verification still required |
| --- | --- | --- | --- |
| F1 — Search depth | Implemented and regression-tested | Reached depths 1–4, nonpositive input rejection, independent unpruned score comparisons for White/Black/endgame cases pass; depth decrement and spinner minimum repaired | Additional tactical fixtures and stronger-search work remain future extensions |
| F2 — Broken FEN commands | Implemented and regression-tested | Load/paste/export use validated six-field FEN, exact clocks, effective rights and en-passant state; failed parsing preserves the live session/search | Native file chooser/dialog wiring; historical reachability beyond structural and immediate legality checks is outside this codec |
| F3 — Undo state loss | Implemented and regression-tested | Exact restoration passes for ordinary moves/captures, pawn jumps, both castles/colours, en passant, promotions, previous transitions, and repeated engine history; en-passant expiry and pin cases also pass | Session/UI history entry removal remains an application-boundary check |
| F4 — Stale AI results | Controller/session policies regression-tested | Exclusive active-job ownership, captured settings, revoked ownership before cancel, obsolete success/error suppression, duplicate/illegal-result rejection and turn chaining pass with manual completions. Session/search cancellation checks also pass | Thin SwingWorker adapter/native event-thread integration |
| F5 — Bitboard blockers | Deferred | Experimental code remains disconnected; constructor, primitive mutation, shifts, indexing, lists, history, hashing, magics, and generator issues remain | Full state invariants, attack oracle comparisons, make/unmake, hash parity, and perft before integration |
| F6 — Castling rights | Implemented and regression-tested | 58 checks cover rights combinations, original/moved/returning king and rook, missing/wrong rooks, blockers, attacked paths and pawn attacks, relocation and rights after castling | General attack-map redesign remains separate work; perft also passes the tested fixtures |
| F7 — PGN and promotion | Mainline codecs and promotion/session policies regression-tested | Legal SAN handles ambiguity, captures, castling, checks/mate and all promotion types. PGN preserves custom roots, tags, numbering and results; malformed input, safe overwrite and session boundaries pass. Six deterministic generated games also round-trip | Native chooser/file wiring; comments/annotations/variations are discarded on import, and multi-game archives are unsupported |
| F8 — Terminal/draw state | Shared model implemented and regression-tested | Mate/stalemate, exact draw scoring, bounded mate preference, counters/repetition, current-position 50-move/3-fold claims, automatic 75-move/5-fold draws, conservative insufficient material and recorded PGN outcomes | Intended-next-move claim UI, optional draw claims by AI, and arbitrary locked dead-position detection remain future work |
| F9 — Mutable snapshots | Implemented and regression-tested | Builder reuse cannot change prior board/piece/move data; stored collections reject mutation and detached combined collections do not affect positions | Preserve these invariants in future state-model changes |
| F10 — UI/control gaps | Highlight/menu/cache policies implemented and regression-tested | Legal destination filtering includes pins/check/castling/en passant/promotions; immediate preference redraws; real Swing menu controls tested on EDT; unavailable features disabled; readable diagnostics; cached images with closed streams. Existing controller notification/lifecycle checks pass | Native top-level dialog/rendering integration and disconnected search/debug events remain. Opening book, additional artwork and real exchange analysis are future implementations |
| F11 — Build/release process | Build foundation implemented and locally verified | Pinned wrapper/checksum and plugins, explicit UTF-8, JDK/Maven enforcement, Java 17 API/bytecode targeting, stable archive timestamps, build/run README and configured CI. 352 regressions plus two packaged-JAR checks pass on JDK 17/21 | Hosted CI execution, native GUI startup/acceptance, release metadata/EXE process, and dependency advisory/update review remain |
| F12 — Stale move context (found during regression work) | Fixed and regression-tested | Player rejects null or different-board move objects; controller/session stale-result cases also pass | Preserve these layered checks in future engine/UI changes |
| F13 — Setup edits/validation (found during menu work) | Fixed; form policies regression-tested, modal wiring source-reviewed | Cancel/close returns no replacement settings; reopening restores committed values including invalid uncommitted text. Typed depth is validated exactly; a regression first reproduced `1.5` being accepted as `1` by the default formatter | Native modal OK/Cancel/close and focus interactions remain integration coverage work |

The duplicate undo-history removal was discovered during implementation: removing by index and then by move equality could delete an older equivalent move. GameSession now owns undo; its repeated-equivalent-move regression verifies that exactly one entry is removed.

Castling condition alignment preserves the existing attack-detection approach. General attack-map correctness and the distinction between candidate and legal moves remain separate work.

## Verification record

| Check | Last observed result | Scope and limits |
| --- | --- | --- |
| Original `mvn -o test` | 30 passed | Original audit baseline, before these repairs |
| Original `mvn -o clean verify` | Passed; shaded JAR built | Original audit baseline; all 13 image assets available |
| Original perft fixtures | Initial depths 1–4, Kiwipete 1–3, endgame position 3 depths 1–4 matched references | Historical move-generation baseline; not rerun against the accumulated repairs |
| `mvn -o test` after castling alignment | 30 passed, no failures/errors/skips | Included preceding depth, snapshot/undo, and AI lifecycle edits; preceded the later terminal-evaluator changes |
| `mvn -o test` after Table notification/history fixes | 30 passed, no failures/errors/skips | Includes terminal-evaluator changes; GUI fixes source-reviewed, but existing tests do not exercise those event paths. Log: `target/table-fixes-tests.log` |
| `mvn -o test` after promotion factory overload | Historical intermediate failure: 29 passed, one failed | `TestPieces.testKnightInCorners`: current-player-only lookup broke inspection of Black's moves. Corrected in the subsequent change. Log: `target/promotion-factory-tests.log` |
| `mvn -o test` after chooser and factory compatibility correction | 30 passed, no failures/errors/skips | Chooser compiles and was source-reviewed; interactive cancellation/selection paths not exercised by the existing suite. Log: `target/promotion-chooser-tests.log` |
| `mvn -o verify` for checkpoint, including PGN promotion edits | Passed; all 30 existing tests passed; shaded JAR generated | Focused promotion/parser and GUI regressions remain outstanding. Log: `target/checkpoint-verification.log` |
| Castling-file whitespace check | Passed | Only the two aligned player files |
| Targeted regressions for repaired audit findings | Engine/search cases now pass; application boundaries outstanding | See the full-suite result and src/test/README.md for coverage and the remaining session/dialog checks |
| Full regression suite after F12 fix: `mvn -o test` | 185 passed, zero failures/errors/skips | Six new classes, 155 additional checks. Log: `target/regression-suite.log`. GUI event/dialog ownership tests remain outstanding; no placeholder or skipped tests claim that coverage |
| Session refactor: `mvn -o verify` | 206 passed, zero failures/errors/skips; shaded JAR built | 21 new GameSession cases cover state/history commits, stale/duplicate/foreign tokens, reset/undo/settings, cancellation inputs and Swing-independent export. Log: `target/session-refactor-verification.log` |
| Explicit headless session run | 21 passed, zero failures/errors/skips | `mvn -o -Dtest=TestGameSession -DargLine=-Djava.awt.headless=true test`; no JFrame or Table instance needed. Log: `target/session-headless-tests.log` |
| Controller extraction: full headless verify | 237 passed, zero failures/errors/skips; shaded JAR built | `mvn -o -DargLine=-Djava.awt.headless=true verify`. Includes 31 controller checks using callback/chooser fakes. Log: `target/controller-verification.log` |
| FEN/result-state increment: full headless verify | 279 passed, zero failures/errors/skips; shaded JAR built | Clock/reset/promotion/castling updates, six-field FEN round trips, malformed-input preservation, save replacement, material/75-move/5-fold automatic draws and current-position 50-move/3-fold claims. Log: `target/fen-verification.log` |
| PGN increment: full headless verify | 352 passed, zero failures/errors/skips; shaded JAR built | `mvn -o -DargLine=-Djava.awt.headless=true verify`. Adds 73 PGN checks for SAN, malformed data, custom roots, results/tags, safe files and transactional session/controller imports. Includes six deterministic generated 24-ply game round trips. Log: `target/pgn-verification.log` |
| Build foundation on JDK 17 | 352 Surefire checks plus two Failsafe checks passed, zero failures/errors/skips | Wrapper clean verification initially passed with one packaged check; verification passed again after adding the missing-artwork rejection case. Logs: `target/build-foundation-verification.log`. Actual separate-JVM JAR startup verifies entry point, Java 17 classes, engine and 13 images without GUI |
| Build foundation on JDK 21 | Clean verification passed: 352 Surefire checks plus two Failsafe checks, zero failures/errors/skips | Installed JDK 21 used with `--release 17`; integration check confirms class format 61. Log: `target/java21-verification.log`. Java 17 remains the release baseline |
| Repeated JDK 17 packaging | Consecutive JAR SHA-256 hashes matched | `394d3132868587d11c6f562cdd8e90b66c16194879ccb7d943e45d1c028da69d`. Same source, plugins and JDK; this does not establish byte equality across different JDKs |
| Wrapper/configuration checks | Windows wrapper downloaded pinned Maven and ran successfully; Unix script syntax and POM XML passed | Maven ZIP checked against published SHA-512, then its SHA-256 pinned in wrapper properties. Unix wrapper execution and hosted matrix remain unverified locally; Git Bash syntax check required escalation because the Windows sandbox blocks its startup |
| Highlight/menu/resource checkpoint: wrapper clean verify on JDK 17 | 391 Surefire checks plus two Failsafe checks passed (393 total), zero failures/errors/skips; shaded JAR built | Adds 39 checks for highlight legality/claims, actual Swing preference controls, setup form edits and asset caching/stream closure. Log: `target/ui-verification.log`. Top-level windows/dialogs and painted layout were not exercised by the headless suite |

The old promotion test now applies its third move through that move's actual current position, rather than the original board's player, and asserts the resulting pieces. The stale-move test separately verifies that the wrong-position call is rejected.

The [original probe output](audit/observed-results.txt) records pre-fix behavior. The standalone [AuditProbe.java](audit/AuditProbe.java) assumes old behaviors and APIs: depth zero and collection mutation now throw, and Table.MoveLog has been removed. Use the maintained JUnit regressions for current verification. Do not present historical output as current results.

## Roadmap phase checklist

### Phase 0 — Reproducible baseline

- Wrapper, UTF-8, JDK/Maven enforcement, Java 17 release targeting, pinned verification plugins and stable archive timestamps are implemented and locally verified.
- CI is configured for Windows/Linux JDK 17 and Linux JDK 21; hosted execution is still outstanding. Focused regressions and six canonical perft fixtures are included.
- Build/run instructions and Windows release limitations are documented in the root README. Generated reduced POM is removed; no current-source EXE pipeline is claimed.
- Packaged headless startup and all 13 assets pass positive and missing-artwork checks; native GUI acceptance remains outstanding.
- Establish dependency advisory/update checks.

### Phase 1 — Rules, search, and complete position semantics

- Depth, immutability, undo, castling, terminal scoring, promotion parsing, and stale-move context have passing regressions.
- Implement explicit promotion identity and distinguish legal moves from movement candidates.
- Shared result/adjudication, counters, repetition identity/history and explicit claimable/automatic draw policies are implemented and regression-tested; retain the limitations recorded below.
- Add remaining edge-case fixtures and small-depth search oracle comparisons.

### Phase 2 — Session control and AI lifecycle

- Search interruption, session acceptance and controller job/dialog policies have deterministic passing tests. Native Swing adapters remain integration coverage work.
- Verify implemented human game-over and empty-history edits with focused automated checks.
- GameSession and GameController are extracted and connected to Table; FEN/PGN imports use the same boundary and validate before replacing state.
- Typed listener callbacks replace Table's custom observer mechanism for state, terminal outcome and search errors; connect search progress/debug feedback later.
- Legal highlights, immediate appearance preferences and resource caching/closure are implemented and regression-tested; unavailable options are disabled with explanations. Setup edits commit only on acceptance. Retain native top-level dialog/rendering integration and disconnected search/debug feedback as outstanding work.

### Phase 3 — Position and game files

- Implemented and regression-tested: six-field FEN round trips and enabled load/paste/export actions.
- Implemented and regression-tested: structured single-game mainline PGN and legal SAN, including promotion identity and disambiguation.
- Failed imports preserve the current session/search; file errors are surfaced through the Swing adapter.
- UTF-8 replacement, escaped/preserved tags, numbering, results and custom starting positions have passing checks.
- Native file chooser/menu integration remains unverified by headless tests. Comments/annotations/variations are intentionally not retained, and multi-game archives are outside this increment. Do not treat the phase as fully accepted until its remaining gates are reviewed.

### Phase 4 — Bitboard parity

- Repair construction, bit primitives, colour-qualified indices, derived state, and piece/king lists.
- Repair reversible move/history/counter/hash behavior.
- Establish a slow sliding-attack oracle; repair and exhaustively compare magic tables.
- Complete attack, pin, king, pawn, promotion, and en-passant generation.
- Add explicit coordinate/special-move adapters and compare against the repaired object engine.
- Integrate only after state invariants and parity gates pass.

### Phase 5 — Measured engine strength

- Establish a stable material/position baseline and score breakdown.
- Implement iterative deepening, bounded search limits, principal variation, and proper quiescence.
- Add bounded transposition storage and measure move ordering.
- Revisit phase-dependent positioning, king safety, coordination, trade preferences, and vulnerability individually.
- Define each feature's conditions before tuning constants; commented-out bonuses are not automatically approved for reactivation.
- Use fixed tactical/benchmark positions and automated comparisons.
- Defer advanced pruning and parallel search until the baseline is dependable.

Evaluation features can be developed against the repaired object engine; bitboard integration is not inherently required to begin that work. Preserve the roadmap's correctness and measurement gates.

### Phase 6 — Product features

- Retain reliable local play, clocks/time controls, replay/navigation, saved games, analysis feedback, opening book, puzzles, UCI/external-engine support, and installer/release work in the future feature map.
- Optional online multiplayer requires stable rules, authoritative session handling, clocks, results, and reconnect policies.
- These are future opportunities, not completed or automatically authorized implementations.

## Keeping this tracker current

FEN/result-state scope: FEN stores clocks, side, rights and en-passant target; it cannot reconstruct earlier repetition history. Position identity ignores unusable en-passant targets and clocks. Checkmate takes precedence over automatic draw thresholds. Material detection covers standard sufficient dead-material cases; it does not solve every possible locked dead position. The Claim Draw action currently claims on the existing position; intended-next-move claim UI remains future work. Native file chooser/dialog behavior is outside the headless tests.

PGN scope: one mainline game is validated completely before replacing the session. Legal replay retains its starting position and move history; an explicit nonterminal win/draw may represent resignation or agreement and is preserved as a recorded result. Undo clears that recorded result. Imported comments, numeric annotations and variations are skipped rather than preserved. Repetition before a custom starting FEN cannot be recovered. Optional draw claims are not automatically chosen by the AI.

After each agreed change, record the implementation status, actual automated check results, and remaining verification. Add new defects to the coverage table and link them to the relevant phase. Keep the original audit as a historical snapshot. Update roadmap priorities explicitly if scope or dependencies change.

## Checkpoint scope

The user requested a separate bug-fix checkpoint branch, `feat/chess-bugfix-checkpoint`, containing application changes and this progress tracker. Supporting AI instruction/audit/architecture/roadmap files and the audit harness are kept locally and excluded from this checkpoint, along with IDE metadata. References to those supporting files describe local context; they are not included in this commit.
