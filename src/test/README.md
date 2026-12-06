# Regression suite

Run from the repository root:

~~~powershell
.\mvnw.cmd test
~~~

On Linux/macOS use `sh ./mvnw test`. Add `--offline` when the wrapper distribution and Maven dependencies/plugins are already cached. Surefire discovers classes named `Test*`; Failsafe runs `*IT` after packaging during `verify`. Tests use the existing JUnit Jupiter API/engine dependencies.

## Coverage

| Test class | Behavioral coverage |
| --- | --- |
| Existing five test classes | Original movement, castling, board, checkmate, and player cases |
| TestPositionSnapshots | Builder isolation, protected collections, illegal/stale moves and pins, exact undo for ordinary moves/captures/castling/en passant, en-passant expiry/restoration, repeated-move history |
| TestPromotionRegression | Both colours, all four types, quiet/capture promotions, factory compatibility/default, identity/hash distinctions, resulting material/side, undo, PGN matching and rejection of illegal promotion |
| TestCastlingRights | Both colours, individual rights, king/rook history and locations, blockers/attacked squares, pawn attacks, relocation and rights after castling |
| TestTerminalScoring | Both-colour stalemate/mate, score perspective, mate-distance preference, bounded scores, terminal search result |
| TestSearchRegression | Real reached depth, invalid depths, legal selected moves, independent unpruned score oracle, interrupt handling and cancellation of running computation |
| TestGameSession | Transactional move/history updates; immutable history snapshots; repeated-move undo; reset roots; stale/duplicate/foreign-session results; settings invalidation; cancelled/stale promotion tokens; Swing-independent PGN export |
| TestGameController | Exclusive search ownership, late/duplicate/reentrant callbacks, captured settings, reset/undo/configure cancellation, rejected results, AI turn chaining, notification order/deduplication, and promotion cancellation/invalidation |
| TestPerftRegression | Six canonical reference fixtures at bounded depths, including castling, pins, promotions, checks, and en passant |
| TestFenUtilities | Six-field round trips, malformed FEN rejection, exact counter updates/restoration, rights/en-passant metadata, safe file replacement and non-destructive failed import |
| TestDrawRules | Current-position 50-move/3-fold claims versus automatic 75-move/5-fold draws; mate precedence, conservative insufficient material, repetition identity, undo/reset |
| TestPgnCodec | Legal SAN/disambiguation, castling/check/mate/en passant, all promotions, custom Black-to-move roots, numbering, escaped/preserved tags, results, malformed data, safe file replacement, transactional session/controller imports, and deterministic generated-game round trips |
| TestLegalMoveHighlights | Pins, check evasions, unsafe king moves, both castles/colours, attacked castle paths, legal/pinned en passant, deduplicated promotion destinations, selection/turn/result guards and read-only draw availability |
| TestEvaluationBaseline | Nine fixed score baselines including both-colour passed-pawn endings, reproducible per-term report, raw material separation, component totals and terminal overrides. Writes `target/evaluation-baseline.txt`; these are characterization checks, not strength benchmarks |
| engine.Player.ai.TestMobilityAnalyzer | Linear per-piece activity, pins/check evasions, excluded pawn/promotion/castling moves, snapshot/king-capture guards and colour/turn symmetry; independent transition-plus-pawn-geometry oracle over fixtures and 50 seeded playout positions |
| engine.Player.ai.TestPawnSafeMobility | 6144 enemy-pawn/destination geometry cases inside one exhaustive check, all four weights, defended/undefended captures, pinned pawns, pawn pushes/friendly pawns/other attackers, turn/colour symmetry and read-only diagnostics |
| TestProtectedPassedPawns | Both-colour friendly pawn-pair oracle over 1128 placements, single/double support, direction/edges/invalid ranks, frontmost/passed eligibility, pinned/non-passed supporters, phase/clamping/blockade, move/undo, diagnostics and terminal overrides |
| TestPassedPawns | Relative-rank advancement, strict ahead/adjacent geometry, all 2256 distinct pawn pairs and colour reflections, frontmost doubled pawns, edge files, phase/blocked blending, promotion blockades, diagnostics and terminal overrides |
| engine.Player.ai.TestConnectedRooks | 1891 two-rook placements against an independent occupancy oracle, rank/file edges, both-colour blockers of every type, triples/four-rook pair counting, pinned/promoted rooks, move/undo, additive bonuses and diagnostic/terminal consistency |
| TestRookStructure | Pawn-defined open/semi-open files, blockers, doubled/promoted/opposing rooks, relative seventh rank, back-rank king/pawn-target conditions, target-ray blockers/edges, additive scoring, read-only diagnostics and terminal overrides |
| TestCastlingEvaluation | Equal scores regardless of castled flag at three material phases/both colours, four legal castles with rights/counter/exact undo checks, current shelter and endgame activity |
| TestOpeningBook | 123 checks: every eligible source edge, identity/transpositions, live rebinding, all promotions, caps/profile clamping, explicit weights/deduplication, seeded variety, filtering, invalid data and cancellation |
| TestComputerPlayer | Book hit without search metrics; disabled/missing/corrupt/out-of-book fallback; terminal/cancellation behavior |
| TestBookController | Real book decisions through controller ownership: both colours, AI chaining, reset/undo/import/toggle stale results and deviation fallback |
| TestOpeningRepertoireData | 104 source-backed PGN path/depth/metadata checks plus catalog uniqueness, 36-family and four-root coverage; source validation independent of active book selection |
| TestBishopPair | Zero through four bishops on same/both square colours for both sides, rank/file parity, non-bishop exclusion, eight real bishop-underpromotion/undo cases, scoring/report agreement and terminal overrides |
| TestEvaluationConfig | Fingerprints for all 13 relocated positional tables (including legacy colour asymmetries), material defaults and phase scales |
| TestPawnShield | Near/advanced/missing shelter, doubled pawns, blockers, open/semi-open files, enemy material fade, promotion cap, edge/colour symmetry, active kings, score/report agreement and terminal overrides |
| TestKingSafety | Fixed piece-pressure weights, king exclusion, blocker handling, knight jumps, pawn diagonals, edge/colour symmetry, geometric pinned attacks and capped promoted-piece stress pressure |
| TestKingPosition | Material phase endpoints/weights, opening shelter and endgame activity, gradual blending, all-square colour reflection at three phases, promotion clamping and displayed/evaluated component agreement |
| engine.Player.ai.TestPositionBenchmark | 24 versioned tactical/endgame/terminal/quiet positions, repeated deterministic searches and PV replay; corpus provenance/target legality, promotion rationale, incomplete-horizon rejection and report output |
| engine.Player.ai.TestCountermoveOrdering | Fresh-snapshot reply binding, previous side/piece/destination and promotion context, blocked/pinned/castling-right legality, excluded learning, ordering tiers, fresh/disabled tables; cached/uncached fixed-horizon score and node comparisons with repeated legal PVs |
| engine.Player.ai.TestPawnStructureCache | Exact pawn keys/collisions/bounds, independent cache instances, enemy/friendly pawn-pair parity, invalid ranks, live phase/kings/blockers/rights/EP/results, moves/captures/promotions/undo, seeded full-component parity and disabled/tiny/default search comparisons |
| engine.Player.ai.TestIterativeSearch | Active gameplay search: completed-iteration preservation, node fallback, fake-clock timeout, interruption, poisoned captures for both colours, mate/PV legality, terminal roots, limit validation and four independent unpruned tactical-oracle comparisons |
| engine.Player.ai.TestTranspositionTable | Bounded/colliding buckets, mate normalization, exact/lower/upper bound gates, depth/history guards, first-move/castling flags, snapshot/underpromotion rebinding, cache-on/off equality, draw/repetition contexts and a reproducible node-count comparison |
| engine.Player.ai.TestQuietMoveOrdering | Killer slot replacement/deduplication, side/snapshot handling, bounded depth-weighted history, capture/promotion exclusion, sorting hierarchy, search resets and five history-on/off score/node/PV comparisons |
| engine.Player.ai.TestStaticExchangeEvaluator | Legal least-attacker exchange estimates, recapture choice/decline, blockers/x-rays, pins, king recapture safety, en passant, promotions, cancellation/read-only behavior and SEE-on/off ordering/search comparisons |
| engine.Player.ai.TestNodeTransitions | Exact move/snapshot reuse, SEE child identity, uncached recaptures, illegal/legal en passant, all promotion types, quiet/disabled/fresh paths, cancellation, node budgets and on/off search/profile comparisons |
| engine.Player.ai.TestSearchProfiler | Exclusive nested timing, exception propagation, immutable/fresh measurements, profiling/search equivalence, known-result evaluation parity including terminal draws/mates, exact redundant-check removal and budget fallback |
| gui.TestPreferencesMenu | Real Swing menu clicks on EDT: three colour choices, cancellation, immediate highlight redraw, flip callbacks, live book toggling and explained disabled features |
| gui.TestGameSetupForm | Settings load/restore, typed-depth acceptance, discarded edits including invalid text, and rejection of fractional/malformed/out-of-range depth |
| gui.TestPieceImages | All 12 bundled piece types at normal/captured sizes, cache reuse across redraws and piece positions, resource closure on success/failure and preserved aspect ratio |
| engine.Player.ai.TestSearchControl | Graceful stop after completed publication, legal root-restricted fallback/search and invalid restriction rejection |
| protocol.TestUciEngine | Handshake/readiness, transactional moves/FEN/promotion/castling/EP, clock selection, stale-result ownership, replacement/EOF/quit, restricted moves, score perspective, infinite-stop gating and worker-error fallback |
| PackagedApplicationIT (Failsafe, `verify`) | Executable manifest, Java 17 bytecode, absence of test libraries, a separate JVM launched outside the source tree that verifies engine startup and all 13 bundled images, legal bundled-book lookup, rejection of JARs with missing artwork or repertoire, and an interactive headless UCI subprocess exercising handshake/readiness/stop/legal/restricted/promotion moves |

`testsupport.ChessFixtures` loads explicit valid FEN movement fixtures independently of the production FEN codec. It intentionally ignores clocks; `TestFenUtilities` exercises the production parser and stored counters directly.

Latest verification passes 969 Surefire checks plus four packaged-application integration checks (973 Java checks), zero failures/errors/skips. Nineteen Python reporting/configuration/match/review/rating/account/stop checks pass separately. Pre-live work adds shared UCI book options, sorted-reference exchange parity and guarded null-move/LMR experiments; selective features stay off by default pending stronger playing evidence. Fixed baselines remain +/-961 for extra queens and +/-242 for single passers. All 24 position-pack objectives pass; comparisons record score/node/PV changes without claiming Elo. See [PROGRESS.md](../../docs/PROGRESS.md) for per-step evidence and limits. Run `.\mvnw.cmd "-DargLine=-Djava.awt.headless=true" clean verify` to include packaging checks. `test` alone does not build or launch the JAR.

## Tactical and endgame position pack

The test-only [position corpus](resources/benchmarks/positions.tsv) has 12 locally constructed tasks plus their colour/rank reflections (24 rows). [Its guide](resources/benchmarks/README.txt) documents provenance, individual objectives, depth/node limits and comparison rules. Twenty rows check explicit tactical/endgame/terminal objectives; four quiet-ending rows observe choices without asserting optimal play. Promotion checks distinguish immediate shallow promotion from valid deeper king-first routes.

`TestPositionBenchmark` runs every row twice with fixed depths (1–4), a 200000-node cap and a frozen deadline clock, then checks legal PV replay and repeated move/score/node/cache results. Timing is measured separately and never gates CI. The report is `target/position-benchmark-regression.txt`; budget exhaustion never counts as solving a task. Opening-book play and desktop SearchConfig are bypassed.

After compiling tests and packaging, run a labeled report in Windows PowerShell:

~~~powershell
& (Join-Path $env:JAVA_HOME 'bin/java.exe') "-Djava.awt.headless=true" -cp "target/test-classes;target/ScorpionChess-1.0-SNAPSHOT.jar" engine.Player.ai.PositionBenchmark current
~~~

On Linux/macOS use `java` and a colon classpath separator. Reports go to `target/position-benchmark-<label>.txt` and include FEN, limits, expectations, completion status, moves, White-positive scores, nodes, cache counters, elapsed time and PV. Use separate labels with identical data/limits when comparing versions; valid evaluation/ordering changes can alter scores, moves and nodes. A failed objective exits nonzero after saving its report. These synthetic tasks are regression/comparison evidence, not an Elo estimate or a replacement for matches. CI artifact upload includes these reports; hosted execution remains a separate verification step. The older warmed profiler below remains separate.

## Protected passed-pawn checks

`TestProtectedPassedPawns` adds ten checks, including 1128 unordered friendly pawn pairs reflected for both colours. Support must come from a friendly pawn one diagonal behind the passer; a second supporter does not double the bonus, and the defender need not itself be passed. Pinned supporters count geometrically. Tests cover frontmost/passed eligibility, false supporters, edge/invalid ranks, phase extremes and blending, immediate blockers, undo and terminal overrides. The contribution uses `EvaluationConfig.PassedPawns.PROTECTED_MIDDLEGAME_BONUS` / `PROTECTED_ENDGAME_BONUS` (10/20 initially), added before phase blending and the existing blocker discount. `target/protected-passers-evaluation.txt` shows the combined passer-term change for both colours/turns; this is a component check, not a solved pawn-race result or Elo measurement.

## Connected-rook evaluation checks

`TestConnectedRooks` exercises the rank/file connection geometry independently from file/seventh-rank scoring. Every unordered rook placement outside the fixture kings is compared against an occupancy oracle; separate cases cover blockers of every piece type/colour, additional promoted rooks, pinned rooks, ordinary moves, promotion and exact undo. The test writes `target/connected-rooks-evaluation.txt`, showing raw rook-activity changes for either colour and either turn (40 -> 50 for one open-file pair with the default weight). These are structural evaluation checks, not proof of a legal recapture or measured playing strength. The default is `EvaluationConfig.Rooks.CONNECTED_PAIR_BONUS = 10`; setting it to zero disables this contribution after rebuilding.

## Mobility cost comparison

After test compilation/package, run `engine.Player.ai.MobilityBenchmark` using the same Java/classpath command as PositionBenchmark above (no label argument). It compares the previous king-safe mobility calculation against the current pawn filter over three fixed positions, scoring both colours. Each mode warms for 1000 rounds, followed by seven alternating pairs of 500 rounds. `target/mobility-cost-current.txt` records raw old/new mobility and median nanoseconds per side. It measures this evaluation component, not whole-search speed; pawn filtering may skip king-safety scans. Timings are diagnostic and never CI gates. Defaults and weights remain in `EvaluationConfig.Mobility`. Source/reference: [CPW safe mobility](https://chessprogramming.org/Mobility).

## Countermove ordering checks

`TestCountermoveOrdering` adds eight checks. A quiet cutoff outside check records a coordinate/piece reply keyed by the opponent's previous side, resulting piece type and destination. Counters use 2 x 6 x 64 slots, retain no Board/Move snapshots and reset for each search. Captures/promotions are not learned as replies; previous promotion context uses the promoted type. A candidate reply must bind to a matching generated move on the live board and pass legality validation, including pins and castling rights. FEN roots with no previous move have no context.

The stage order is preferred move, non-losing tactics, killers, countermove, history, then losing tactics. Tests keep saturated history below a countermove and both below killers. The existing NodeTransitions cache handles the legality probe, reusing the child when enabled. A package-private IterativeSearch constructor flag isolates countermoves for comparisons; normal gameplay enables them. This is a search-order policy, with no positional evaluation weight.

`target/countermove-comparison.txt` records on/off searches over all 24 corpus positions with cache capacities 0/16384, plus deeper opening, developed-middlegame and pawn-ending positions. A frozen deadline clock and fixed depth/node limits remove timing from score assertions; incomplete horizons cannot count as a successful comparison. Repeated searches on the same engine instance verify fresh hint state and replay legal PVs. The developed middlegame at depth 4 changed 31403 -> 31386 nodes at the same score; other tested fixtures were unchanged. Node savings are fixture-specific, not general throughput or Elo evidence. Reference: [Countermove heuristic](https://chessprogramming.org/Countermove_Heuristic).

## Pawn-cache checks and timing

`TestPawnStructureCache` adds nine checks. It compares the cached path against legacy scans for 2256 enemy pawn pairs plus colour reflection, 1128 friendly pairs plus reflection, and invalid-rank/high-bit cases. Exact two-colour occupancy keys and a forced hash collision exercise one-slot replacement; capacity bounds and independent-cache stats are verified. Equal pawn keys with different kings, material, blockers, path pieces, turn, castling/EP rights and draw counters must produce cached breakdowns identical to uncached ones. Pawn moves, captures, EP, promotion and exact undo recover correct facts even after eviction; pre-interrupted lookups preserve cancellation. A seeded legal playout compares every evaluation component.

`target/pawn-cache-comparison.txt` records all 24 corpus searches with capacity 0, 1 and 4096. Frozen-clock comparisons preserve completed scores, nodes, PVs and stop reasons; repeated calls on the same engine preserve results. Public standalone evaluation remains uncached. Search/profile calls receive their own table; no shared mutable state or Board/Move references are retained. Internal `PawnStructureCache.DEFAULT_CAPACITY` controls storage, and the package-private IterativeSearch constructor permits zero-capacity comparisons independently of the position cache. No evaluation weights changed.

After compiling tests/packaging, run `engine.Player.ai.PawnCacheBenchmark` using the PositionBenchmark Java/classpath command pattern (no label argument). It writes `target/pawn-cache-cost-current.txt`: seven alternating pairs of pawn-term component timings after warm-up, followed by five alternating fresh-search timing pairs per fixture. Search scores/nodes/PVs must remain equal; timing never gates CI. On the recorded Java 17/Windows run, search medians off/on were opening 77.403/68.592 ms, developed middlegame 1683.666/1604.386 ms, and protected-pawn ending 23.046/25.677 ms. The last was slower; these are local diagnostics with JVM/OS variability, not a universal speed or Elo claim. The fixed-position component cache hit count is not a game-wide hit-rate estimate. Reference: [Pawn hash table](https://chessprogramming.org/Pawn_Hash_Table).

## Opt-in search profiling

After building with `verify` (or `package`, which also compiles test helpers), run on Windows:

~~~powershell
java "-Djava.awt.headless=true" -cp "target/test-classes;target/ScorpionChess-1.0-SNAPSHOT.jar" engine.Player.ai.SearchBenchmark current
~~~

On Linux/macOS replace the classpath semicolon with a colon. The helper is test-only and is not shipped inside the application JAR. It warms three fixed-depth fixtures, alternates seven timed pairs of repeated tactical-transition reference versus node-local transition reuse (both reuse game results), verifies scores/moves/principal variations/node counts, and writes `target/search-profile-current.txt`. Separate instrumented profiles give exclusive times/call counts for result checks, evaluation, explicit search/SEE validation, SEE, ordering and cache work. Internal legal scans within result checks remain in that category; these are subsystem boundaries, not exhaustive global method counters. Timings include OS/JIT/GC variability, so CI does not assert a speed threshold. Normal gameplay profiling stays disabled; use ample limits when comparing completed depths.

Gameplay uses `ComputerPlayer` with `OpeningBook` first and `IterativeSearch` fallback; `TestSearchRegression` continues to cover the older fixed-depth alpha-beta reference. The new active-search oracle includes tactical leaf extensions and uses no alpha-beta pruning. Deadline tests use an injected monotonic clock rather than sleeps.

Perft fixtures and expected counts come from [Chess Programming Wiki](https://chessprogramming.org/Perft_Results). These test move generation and legality; they do not establish evaluation strength.

## Session boundaries

`application.GameSession` now owns position, history and revision. Its 21 tests verify late-result rejection after move/undo/reset/settings changes, duplicate completion rejection, tokens from another session, cancelled or stale promotion choices, and removing exactly one history entry. Those checks run without constructing `Table` or a JFrame.

GameController now owns search jobs, turn advancement, terminal notifications and promotion acceptance. Its 31 headless checks use manual search completions and injectable chooser/listener implementations. They cover cancelled jobs delivering success/failure anyway, replacement ownership, duplicate/illegal results, setup/reset/undo during work, and reset/setup inside a promotion prompt. No sleeps or private-field reflection are required.

## Remaining application boundaries

These are outstanding behavioral checks, not silently passing or disabled placeholder tests:

- The thin Swing adapter must deliver callbacks on the event thread and forward cancellation to the actual SwingWorker.
- The real dialog buttons/close action must map to the tested chooser choices/null cancellation.
- Actual rendering and menu/event wiring should remain consistent with controller events.
- Empty-history menu commands must forward safely to the tested controller behavior.
- Actual file chooser/error/overwrite dialogs must forward to the tested FEN/PGN boundaries; invalid imports already preserve session and search in headless tests.

The current Table constructor still creates a visible singleton JFrame. Session/controller policies and the extracted preference menu/setup form are headless and tested. Menu/form tests operate real lightweight Swing controls on the event thread. Table supplies SwingWorker execution, JOptionPane choices and rendering; top-level native dialogs/windows and painted board layout are not exercised by this suite.

Do not bypass construction with Unsafe, test source text instead of behavior, or introduce sleep-based GUI tests to claim native window coverage.

Six-field FEN, mainline PGN and draw counters/repetition have passing round-trip and failure tests. PGN accepts one game; comments/annotations/variations are discarded rather than retained. Material detection is conservative; intended-next-move claim UI, automatic AI choice of optional claims, arbitrary locked dead-position solving and bitboard parity remain outside this scope.

KingPawnDistanceAnalyzer: TestKingPawnDistance adds five tests, including an independent king-walk BFS over 4096 square pairs and phase/blocker/colour/terminal checks. Step 7 clean verify: 905 total checks. The two single-passer evaluation baselines are now +/-242 (previous +/-250), with the new term explicitly isolated.

TestPassedPawnPath adds six tests for current empty-path control, blockers, contested squares, colours/edges and diagnostics/terminal override. Step 8 full verification: 911 checks. Shared GeometricAttacks retains the existing pinned/sliding/pawn king-pressure regressions.

TestKingPressureScaling adds three tests for opponent-only material scales, sparse/check floors, promotion caps, colour/diagnostics and mate scores. Step 9 verification: 914 total checks. Extra-queen totals are intentionally +/-961 after non-check pressure scaling; passer baselines stay +/-242.


## Legal capture-threat checks and cost

TestCaptureThreats adds seven checks: legal positive/neutral/losing exchanges, pinned captures, king targets, capped per-victim deduplication, colour/turn-safe analysis, en passant/promotions, cancellation and diagnostics/terminal override. CaptureThreatAnalyzer uses a temporary side-to-move view for the nonmoving player; its pieces/counters remain immutable and EP is not borrowed from the other side. The evaluator's compatible `attacks` field now reports legal positive-SEE threats.

After test compilation/package, run `engine.Player.ai.CaptureThreatBenchmark` with the same Java/classpath pattern as PositionBenchmark (no arguments). It writes `target/capture-threat-cost-current.txt`: 200 warm rounds per mode followed by seven alternating pairs of 100 rounds on three positions, reporting old/new raw values and component cost. The default SEE-based policy is considerably more expensive on capture positions than the old counter; measurements are diagnostic, not CI speed assertions or Elo evidence. `EvaluationConfig.CaptureThreats.GAIN_PERCENT=0` disables this term after rebuild.

TestPrincipalVariationSearch compares both-colour fixed-horizon scores against full-window search with position cache on/off, exercises actual scout re-searches, replays PVs, and preserves the last complete iteration under node exhaustion. Report: target/pvs-comparison.txt. More/fewer nodes are fixture-dependent; not an Elo claim.

TestAspirationWindows covers failed endpoint widening, mate swings, full-window parity for both colours, real retry counters and budget exhaustion before publication. Report: target/aspiration-comparison.txt. Step 14 verification: 944 total checks.

TestTimeManagement checks allocation from remaining time/increment/moves-to-go, low/huge values and invalid inputs; injected monotonic clocks verify soft iteration-boundary stops and hard-deadline fallback without sleeps. Step 15 verification: 948 total checks.

## UCI lifecycle verification

TestSearchControl separates graceful stop (return last complete result/legal fallback) from interrupt cancellation (throw, preserving desktop behavior). Protocol tests inject a manual executor/searcher to deterministically finish obsolete work after newgame/position/replacement/quit and to prove invalid commands preserve the active position/search. A latch-based worker test verifies infinite completion waits for stop while isready responds. No routine manual testing or sleeps are required.

PackagedApplicationIT now has four checks. Its UCI test launches `java -Djava.awt.headless=true -jar ... --uci` outside the source tree, conducts an interactive handshake, answers readiness during infinite search, stops with a legal root move, restricts searchmoves, verifies knight underpromotion text and exits on quit. Reader timeouts kill the subprocess before closing pipes to avoid hanging failure cleanup. Only protocol-prefixed output is accepted; this is not a Lichess deployment or a match-strength test. Reference: [UCI specification](https://backscattering.de/chess/uci/).

TestUciBook covers legal/deterministic repertoire moves, excluded roots, disabling/failure fallback, option capture and stale-job revocation. TestExchangeSelection compares recapture selection with the sorted reference across corpus/seeded legal play. TestSelectiveSearch covers detached null snapshots, check/material/EP/repetition/clock/mate guards, protected LMR moves, tactical corpus parity, real scouts/cutoffs/researches and interrupted selective iterations retaining the last complete PV. Reports: target/selective-corpus.txt and target/selective-probes.txt. Null/LMR are selective heuristics; these regressions do not prove strength or universal zugzwang safety.

Run `python -m unittest discover -s tools/ai -p "test_*.py"` with tools/ai/requirements.txt installed. Offline installed-bridge/restart checks and recorded paired matches are additional opt-in integration evidence; see tools/ai/README.md. CI now configures Python 3.12 on Windows/Linux and uploads selective-search reports; hosted execution remains unverified locally.

Rating/account tools: mocked public profiles preserve zero-game provisional baselines and provenance; mismatched manifests are rejected before network access; the wrapper records start/exit snapshots around a real harmless child process. Mocked authenticated account reads reject wrong usernames and require explicit upgrade intent for non-BOT accounts. Launcher -CheckOnly is read-only and does not convert/start games.

Pending live clock patch: 18 focused TimeManagement/UCI/SearchControl checks pass, including the 60-second boundary and identical normal 5+3 opening quota. All 17 Python checks pass. The live JAR was not rebuilt; complete verify/packaging should run after graceful shutdown before deployment. Earlier release counts above remain the last packaged release checkpoint.

Deployed clock patch: full offline headless verify passes 969 Surefire + 4 packaged checks (973 Java total). Nineteen Python checks include idempotent single-interrupt requests and no signal on failed console attachment. Background Windows PowerShell read-only preflight passes with .NET SHA256; stop command -CheckOnly identifies the active process without stopping it. Earlier pending-packaging notes are historical.
