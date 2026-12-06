# ScorpionChess progress

Last updated: December 6, 2026.

Current focus: opt-in profiling and reuse of already-known game results are implemented and verified on feat/ai-improvements.

Read alongside [working instructions](../AGENTS.md), [roadmap](ROADMAP.md), [architecture](ARCHITECTURE.md), and [original audit](PROJECT_AUDIT.md).

## Resume here

Latest profiling increment (December 6): user authorized implementation, explanation, commit and push on feat/ai-improvements. Added SearchProfiler and IterativeSearch.profile, returning immutable per-search timing/call-count snapshots separately from SearchResult. Normal gameplay does not enable timing instrumentation. Categories are game-result checks, evaluation, explicit search/SEE move validation, SEE, sorting and cache work. Nested measured work is subtracted from its caller, avoiding double-counting; validation internal to result checks/cache rebinding stays charged to those respective subsystems. These are wall-clock boundary measurements, not allocation samples or instrumentation of every engine method. Profiling can itself slow a deadline-limited search.

Measurements identified repeated result/legality scans as a major cost. Search had already computed GameResult for each immutable position, but StandardBoardEvaluator.evaluate recomputed it. Added a package-private known-result evaluation overload; search passes its current position's adjudication directly. Public standalone evaluation still computes and honors terminal results. No weights, ordering, pruning, cache keys or budget policy changed. SEE accepts an internal validation callback to attribute its validation work correctly; its public behavior is unchanged.

Opt-in SearchBenchmark uses three fixed-depth fixtures, three warm-up pairs and seven alternating-order unprofiled baseline/optimized pairs per fixture, then separate instrumented profiles. Two fresh-JVM local runs preserved scores/nodes and showed approximately 12–22% lower median wall times than the same-binary duplicate-check reference mode. Second-run medians (ms baseline/optimized): opening depth 4 54.529/47.161; tactical depth 3 31.112/27.342; pawn ending depth 5 13.890/11.267. Result checks decreased 4439 to 2562, 3915 to 2176 and 3174 to 1833 respectively. This is a small warmed Java 17/Windows 11 sample, not a statistical strength claim or guaranteed platform-wide speedup. Reports are regenerated under target/search-profile-*.txt; README/test instructions document the command. Reference mode exists only for tests/benchmarks.

Verification: clean headless wrapper verify passed 482 Surefire checks plus two packaged-JAR checks (484 total), zero failures/errors/skips; playable JAR rebuilt. Thirteen new checks cover deterministic nested timing, exceptional paths, immutable snapshots, fresh profiling state, profiler-on/off search equivalence, eight known-result/public evaluator cases (both mate colours, stalemate, insufficient material and 75-move draws included), before/after search equality with exact removed-check counts, and tiny-budget fallback. Log: target/profiling-verification.log. Existing tactical, cancellation, SEE and cache checks also pass. Architecture updated locally; supporting AI documents remain excluded except progress. A pre-existing whitespace-only edit in BoardEvaluator.java is preserved and excluded from this commit.

Checkpoint integration: AI checkpoint `8d4d391` is committed and pushed to `feat/chess-bugfix-checkpoint`. Latest main `c6eea66` was reviewed; its changes since the common baseline were project README content and comments in the retired AI worker. Integration preserves the original description, project website and credits alongside current build/run documentation, and retains the verified controller/SwingWorker implementation. Resolved source/test/POM trees match the AI checkpoint exactly. Clean verification of the resolved merge passed all 471 checks again (`target/merge-verification.log`). User authorized main integration and a fresh continuation branch named `feat/ai-improvements`; keep supporting AI files excluded except progress, with architecture updated locally. Older uncommitted/checkpoint descriptions below are historical.

Latest SEE/architecture increment (December 6): user authorized direct implementation, architecture refresh, commit/push of the checkpoint, safe integration into main and a fresh feat/ branch for continued AI work. Added StaticExchangeEvaluator as a material-only least-valuable-legal-recapturer model on one target square. It uses validated immutable transitions to handle pins, king safety, revealed sliders, en passant and promotion gains; recaptures may be declined in the material model. Equal-cost choices use promotion gain then source coordinate for deterministic ordering. It is an approximation, not a proof of tactical value or a substitute for answering check. No SEE pruning or board-evaluation changes are enabled.

Full search orders preferred moves, non-losing tactics, killer/history quiets, then losing tactics. Quiescence orders by exchange estimate but still searches its eligible captures/promotions/evasions. Estimates are computed once per tactical candidate per node, with budget/interruption checkpoints, rather than repeatedly inside comparators. SEE internal recapture work is not included in visited search-node counts and may add CPU overhead. The package-private comparison switch can disable SEE without changing other settings.

Verification: clean headless wrapper verify passes 469 Surefire checks plus two packaged-JAR checks (471 total), zero failures/errors/skips; playable JAR rebuilt. Twenty SEE tests cover undefended/defended/equal/winning exchanges, declining losses, least attacker selection, x-rays, pins, king recaptures, legal/illegal en passant, all promotion types, initial/recapture promotion gains, read-only behavior/cancellation, order preservation and five SEE-on/off search comparisons with legal PVs and identical scores. Logs: target/see-verification.log and target/see-comparison.txt. In those comparisons node counts improved in three cases and were unchanged in two; elapsed time varied, so no broad speed or strength claim is made.

docs/ARCHITECTURE.md now describes the current state owners, EDT/worker/session lifecycle, codecs/results, phased evaluation, iterative/quiescence search, quiet hints, SEE and cache safeguards. It replaces stale claims that Table owns history or the GUI uses the old fixed-depth engine. The architecture file remains local under the existing exclusion policy; only this progress tracker among supporting AI documents is staged. Entries below retain historical checkpoint/working-tree status from when each step was performed. The current save includes all verified AI increments since the UI checkpoint.

Latest quiet-ordering increment (December 6): user explicitly authorized implementation and requested focused tests and compact formatting (group related variables, avoid unnecessary indentation, one blank line between sections). Added per-search history indexed by side/from/to, rewarded only on legal quiet cutoffs outside check. Reward is depth squared capped at 256; the bounded update approaches 16384 without overflow. Killer priority remains above even saturated history; preferred and tactical moves remain in higher categories. Captures/promotions never enter either learning table, and quiescence ordering is unchanged. Existing killer code was moved into package-private QuietMoveOrdering so slot replacement, snapshot identity and sorting can be tested directly without reflection or exposing search internals. Each Run owns a fresh helper; history persists across its depth iterations but not across separate move searches. No board evaluation terms changed.

Verification: full headless wrapper verify passes 449 Surefire checks plus two packaged-JAR checks (451 total), zero failures/errors/skips; playable JAR rebuilt. Eleven new checks cover two distinct killer slots and duplicate handling, depth rewards, saturation, killer/history ranking, exclusion of captures and both promotion forms, side/snapshot handling, fresh/disabled history, input bounds and actual preferred/tactical/killer/history sorting. Integration compares five positions with history disabled/enabled (killers/cache otherwise identical), validates PV legality and verifies repeat searches reset hints. Scores match; nodes: initial 837/837, White poisoned-capture fixture 2303/2209, Black fixture 1909/1904, mate fixture 560/560, pawn ending 1858/1832 (off/on). Improvements are fixture-specific, not a rating claim. Logs: `target/history-verification.log`, `target/history-comparison.txt`. Existing cancellation, deadline, fallback, tactical-oracle and cache tests also pass. This and prior AI work remain uncommitted/unpushed. Default collaboration remains code-in-chat unless explicitly asked to edit; this request authorized the current edits.

Latest cache increment: user authorized implementation. Added a per-search, 16384-bucket transposition table. Full string keys are compared after hashing, so bucket/hash collisions cannot substitute another position. Stored keys include piece placement, side, raw en-passant target, every piece's first-move flag, and king castled/castling-capability flags used by the existing engine/evaluator. Entries contain depth, normalized score, EXACT/LOWER/UPPER bound and coordinate/promotion descriptors rather than Board-bound Move objects. Cached lines are legally rebound to current snapshots with budget/interruption checks. Table allocation resets on each search call, bounds retained entry count, and holds no board references.

Score reuse is deliberately conservative: both the stored position and current position must have halfmove clock zero, and remaining search depth must match exactly. A pawn move/capture resets the reversible history window, making earlier repetition history irrelevant. At nonzero clocks or other depths, cached moves only guide ordering; their values cannot produce cutoffs. Terminal/draw checks precede probing, mate values normalize root distance, and quiescence values are not cached. This avoids treating a position-only key as a complete draw-history key. It also limits opportunities for reuse; broader caching needs a verified history-context design.

Verification: wrapper headless verify passes 438 Surefire checks plus two packaged-JAR checks (440 total), zero failures/errors/skips; playable JAR rebuilt. Thirteen new cache tests cover capacity/collisions, mate normalization, bound-window/depth/history gates, legal snapshot rebinding/underpromotion, evaluator/movement flags, cached/uncached equality across five fixtures, near-75-move positions, repetition history and fresh search isolation. A pawn-ending depth-five fixture returned identical move Kf2, score 10 and legal PV with 6271 uncached nodes versus 3180 cached nodes; 341 cache hits and 55 score cutoffs. One-slot cache also preserves the fixture's score. This is a fixture-specific node reduction, not an Elo or general speed claim. Logs: `target/cache-verification.log`, `target/cache-comparison.txt`. Debug output now includes cache hits/cutoffs. Changes remain uncommitted/unpushed; next focus is profiling and further ordering improvements, while automated match testing remains deferred.

Latest search increment: user authorized continuing. Gameplay now uses IterativeSearch with typed SearchLimits/SearchResult, completed depth, nullable fallback score, visited search-node count, elapsed time, principal variation and stop reason. Iterations search depth 1 upward, ordering the previous completed PV first. Time/node exhaustion preserves the last completed iteration; if none finishes, returns the first legal root move with no claimed score/PV. Interruption propagates cancellation and never returns a playable obsolete result. The original AlphaBetaWithMoveOrdering remains as a regression/reference implementation; it is no longer the desktop search route.

Tactical leaves now search legal captures and promotions with stand-pat only outside check; checked nodes search all legal evasions. Capture ordering uses victim value and attacker cost, with promotion priority. Quiet capture search is capped at eight tactical plies; checks extend past that until resolved. A hard 32-ply quiescence safety cap aborts that iteration rather than evaluating an unresolved checked node. Terminal/draw results are handled before static scoring, and search mate values prefer fewer root plies. Transposition tables, optional draw-claim choice and advanced pruning remain absent.

Desktop budgets: maximum configured depth (1–64), 100000 search nodes, or 3000 ms per move, whichever stops first. Limits are cooperative checks between operations; board construction/evaluation and initial fallback validation can add overhead, so this is not a hard real-time deadline. Setup now describes maximum depth and validates 1–64. The debug panel reports completed depth, node count, elapsed milliseconds, stop reason and White-perspective score or fallback status. Search cancellation/acceptance continues through the existing controller adapters.

Verification: headless wrapper verify passes 425 Surefire checks plus two packaged-JAR checks (427 total), zero failures/errors/skips; playable JAR built. Thirteen new tests cover node fallback, last-completed preservation, deterministic fake-clock timeout, interruption, both-colour poisoned-queen avoidance, mate/PV legality/immutability, terminal roots, invalid limits and four independent unpruned tactical-oracle comparisons (initial depth two, poisoned captures for both colours, promotion). The oracle includes quiescence and check evasions; old fixed-depth oracle tests remain reference coverage only. Log: `target/tactical-verification.log`. No automated match strength claim is made. This and prior AI increments remain uncommitted/unpushed. Next: bounded transposition storage with hash/state/draw safeguards and continued tactical fixtures; automated match runner stays deferred.

Latest continuation: user deferred automated strength matches and chose to play against the engine while we continue focused improvements. Added KingPositionEvaluator: non-pawn material determines a 0–24 phase (knight/bishop 1, rook 2, queen 4 across both sides, clamped after promotions). King placement blends a home-rank/shelter-oriented middlegame table with the existing centralized endgame table. Both evaluator scoring and displayed breakdown use the same helper, and diagnostics show the material phase. Pawn counts do not keep the engine in opening mode. This is placement preference, not a pawn-shield model. Existing pressure, castling and other terms remain unchanged in this increment.

Verification: full headless wrapper verify passes 412 Surefire checks plus two packaged-JAR checks (414 total), zero failures/errors/skips; playable JAR built. Eight new tests cover phase endpoints/material weights, opening shelter preference, endgame activity, intermediate blending, all-square colour reflection at three phases, promotion clamping and evaluator/report consistency. All seven recorded total-score baselines remain unchanged (their kings have symmetric placement or terminal overrides); individual king placement now responds to phase. Log: `target/king-position-verification.log`. Changes remain uncommitted/unpushed. No strength gain or rating is established. Next is controlled search limits/iterative deepening and tactical quiescence, following the staged audit plan; match-runner work is deferred at the user's request.

Latest implementation: user explicitly authorized applying the king-zone pressure code supplied in chat. Replaced material-weighted nearest-destination tropism with geometric enemy attacks into the king's square and surrounding squares. Weights: pawn 1, knight/bishop 2, rook 3, queen 4, king excluded; multiply pressure by 2 and cap the penalty at 75 per side. Sliding rays stop at blockers; pawn diagonals count even when empty, pawn pushes do not; pinned attackers still contribute geometric pressure. No phase/pawn-shield/defender model is claimed. Other scoring terms and search behavior remain unchanged.

Verification: wrapper headless verify passes 404 Surefire checks plus two packaged-JAR checks (406 total), zero failures/errors/skips; shaded JAR built. Added 11 king-safety checks for piece weights, blockers of either side, knight jumps, edge/colour symmetry, pinned pressure, king exclusion and a synthetic promoted-queen cap stress position. Log: `target/king-safety-verification.log`. Extra-queen baselines changed from +/-1806 to +/-1231: old distance differential +/-591 was replaced with direct pressure differential +/-16. The other five recorded totals are unchanged. These are correctness/characterization results, not measured strength gains. Baseline/audit and this correction remain uncommitted; no push performed. Next: phase-aware king positioning, with focused opening/endgame comparisons, then the staged search plan below.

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

Latest continuation: UI checkpoint `5aa12c3` is committed locally, following build checkpoint `1890c92`. The user requested the next step. Added a typed evaluation breakdown and expanded Evaluate Board diagnostics to include material, positioning, bishop pair, mobility, checks, attacks, castling, pawns, king safety, raw difference and final adjudicated score. The active evaluate/search formula and all weights are unchanged. Seven fixed positions now have exact score characterization gates; the report is regenerated at `target/evaluation-baseline.txt`. These checks establish reproducibility, not playing strength. This baseline increment is uncommitted.

Evaluation findings: mobility uses candidate counts and an integer ratio, attacks count candidate captures, and the existing king-distance term examines enemy move destinations. In the extra-queen fixture it awards White 600 king-safety units from the enemy king's material value and distance; the total is 1806 despite only 900 extra material. This term is not a full king-danger model and should be corrected before adding bonuses. The inactive rook analyzer counts all pieces for open-file classification and ignores intervening blockers for connected rooks; keep it inactive until repaired. Bishop-pair bonus currently requires exactly two bishops. Castling bonus uses castled history, which FEN cannot reconstruct. Retain these as explicit baseline limitations rather than silently tuning around them.

Baseline depth-0 scores (positive favors White): initial 0; symmetric knight development 0; extra White queen 1806; extra Black queen -1806; rook ending 740; Black checkmated 1000000; stalemate 0. Full wrapper verify passes 393 Surefire checks plus two packaged-JAR checks (395 total), zero failures/errors/skips. Log: `target/evaluation-verification.log`. Two baseline tests cover the seven fixed positions, component sums, reproducibility, material separation and terminal override.

Conditions for subsequent evaluation work (all proposed changes remain disabled):

| Feature | Required conditions and acceptance gate |
| --- | --- |
| King safety | Replace king-material-weighted nearest-destination scoring with bounded, phase-aware terms; distinguish pawn attacks from pushes, account for blockers, and test mirrored cases and endgame king activity independently |
| Positioning | Use explicit game phase and correct colour orientation; compare against existing piece-square contributions to avoid duplicate rewards |
| Coordinated attack | Count distinct relevant attackers on the same target/king zone; respect blockers and pins where exchange legality matters; bound the reward rather than multiplying duplicate move variants |
| Trade bonus/penalty | Evaluate the actual exchange and resulting position; material advantage alone must not reward losing captures or every available trade |
| Vulnerable pieces | Evaluate attackers, defenders and exchange legality; do not penalize every attacked piece by its full material value or count promotions as independent threats |
| Rook activity | Open/semi-open files depend on pawns of each colour; connected rooks need an unobstructed line; count each relationship deliberately |

Next implementation priority is the king-distance defect with focused before/after fixtures. Follow that with a tactical/position comparison harness before claiming strength improvement. Do not reactivate the commented coordination/trade/vulnerability constants as a group.

## AI audit and difficulty plan — December 5, 2026

Scope: source audit and external research only. No search/evaluation implementation was changed during this audit; the prior uncommitted baseline work is preserved. Reran TestEvaluationBaseline, TestSearchRegression and TestTerminalScoring: 30 checks passed, zero failures/errors/skips (`target/ai-audit-verification.log`). This is regression evidence, not a rating estimate, tournament, or measured speed profile.

Active route: Table.startSearch -> AlphaBetaWithMoveOrdering -> Player.makeMove/new immutable Board -> StandardBoardEvaluator -> controller snapshot acceptance. Existing search regressions verify depth 1–4 and agreement with an unpruned oracle on five bounded cases. Production uses neither the commented IterativeDeepening/Combined drafts nor the experimental bitboard hashing. Quiescence constructor fields in the active engine are unused. There is no active iterative-deepening loop, search deadline/node limit, transposition table, principal-variation result, or calibrated difficulty policy.

Priority findings:

- Critical evaluation distortion: king-distance scoring includes the enemy king's large material value; baseline White king-safety contribution is 600 in the extra-queen fixture. King square tables also reward centralization at every phase. Replace with tested opening/endgame behavior and bounded danger terms.
- Tactical horizon: active leaves call static evaluation immediately, even in nonterminal check or an unfinished exchange. Add bounded quiescence with legal captures/promotions, all legal check evasions, no stand-pat while checked, terminal/draw handling and cancellation/limit checks.
- Ordering: comparator checks each move's source board, so its threatened-board comparison is identical for siblings. Capture ordering prefers expensive attackers, does not distinguish victim value, and lacks PV/hash/killer/history ordering. This is an efficiency limitation; the existing full-width alpha-beta can still return the correct minimax score for its depth/evaluator.
- Evaluation semantics: mobility is a discontinuous candidate-count ratio; attacks count candidate captures without a defended-exchange model. Promotion variants may inflate counts. Castling uses historical isCastled state (cleared on a later king move and unavailable from FEN), so equivalent chess positions can get different heuristic scores. Address evaluator state equivalence before position-only caching. Bishop pair requires exactly two bishops. Pawn doubled-file penalties are a design choice to tune, not an established rule defect.
- Inactive rook code: open/semi-open file tests count all pieces rather than pawns, and connected-rook tests ignore blockers. Keep disabled; commented coordination/trade/vulnerability code is not ready to enable collectively.
- Draws: automatic draws are recognized; optional claims are not searched as an available choice by the AI. Repetition and move-count history must be respected in future caching and match adjudication.
- Metrics/performance: boardsEvaluated counts leaves, not all nodes; cutoff/leaf ratio is not percentage of the tree pruned. Object allocation, repeated terminal scans/history keys and logging are profiling candidates, not measured bottleneck rankings. Do not switch to bitboards solely on assumption.

Implementation sequence and gates:

1. Expand fixed tactical, quiet-position and endgame fixtures; record root scores, nodes, completed depth, elapsed time and chosen line. Fix king-distance/phase and history-dependent scoring one term at a time. Gate: mirrored/phase/terminal/state-equivalence checks and held-out fixtures, no correctness regressions.
2. Introduce typed SearchLimits/SearchResult and one maintained iterative-deepening search. Separate deadline completion (last completed iteration/fallback move) from session cancellation (discard obsolete work). Gate: deterministic node-budget tests and bounded cancellation with legal results.
3. Add capture ordering and proper bounded quiescence. Gate: poisoned captures, recaptures, promotions and check evasions resolve correctly; search still respects limits. Extend the independent oracle for the new leaf contract.
4. Add PV ordering and bounded transposition storage; then killer/history ordering, profiling-led optimizations and optional advanced pruning. Gate: TT-on/off agreement in controlled cases, exact/lower/upper-bound handling, mate-score normalization, safe draw/history contexts and verified hash/move rebinding. Board-bound Move objects cannot be blindly replayed on another snapshot.
5. Add an automated paired-opening, colour-swapped match harness against the previous version and a mixed reference-engine pool. Record versions, time controls, resources, seeds, PGNs, W/D/L and uncertainty. Use fixed nodes for reproducible experiments, fixed time for practical performance. A UCI adapter may be introduced for local testing without undertaking Lichess integration.
6. Add difficulty profiles only after the strongest engine has demonstrated sufficient strength. Separate resource budgets from a seeded root-move selection/error policy. Candidate scores must be comparable exact scores from a completed analysis, not alpha-beta bounds mistaken for exact values. Verify each tier beats lower tiers consistently on held-out games. Recalibrate after engine changes.

700/1000/1500/2000 are target bands, not verified current abilities or depth mappings. Choose a declared rating pool/time control; begin with provisional named levels. Approximate intended experiences are beginner with frequent mistakes, improving player with simpler tactics, intermediate with more consistent tactics/plans, and advanced with deeper calculation/endgame reliability. These descriptions are product goals rather than definitions of human rating bands. Human-like mistakes are a separate design goal from a weaker win rate. Engine matches can calibrate relative engine strength but cannot establish a Lichess human rating by relabelling. A 2000 tier cannot be created until the core engine demonstrably supports it.

Research references:

- [Quiescence search and check handling](https://www.chessprogramming.org/Quiescence_Search): stabilize tactical leaves; checked positions require evasions rather than stand-pat.
- [Iterative deepening](https://www.chessprogramming.org/Iterative_Deepening): completed iterations support time management and move ordering.
- [Transposition tables](https://www.chessprogramming.org/Transposition_Table): reuse searched results with depth and bound types.
- [Stockfish skill behavior](https://official-stockfish.github.io/docs/stockfish-wiki/Stockfish-FAQ.html#how-do-skill-level-and-uci_elo-work): weaker settings deliberately select among evaluated candidates.
- [Stockfish UCI strength calibration](https://official-stockfish.github.io/docs/stockfish-wiki/UCI-Protocol-and-Stockfish-Commands.html): documented Elo settings are tied to defined calibration conditions, not universal ratings.
- [Lichess rating systems](https://lichess.org/page/rating-systems): pool-specific ratings cannot be directly compared across services.
- [Maia](https://www.maiachess.com/): human-style behavior is an explicit modeling objective, separate from maximum strength.
- [Fastchess](https://github.com/Disservin/fastchess) and [OpenBench](https://github.com/AndyGrant/OpenBench): local engine matches and statistical engine-change testing. Adoption is future work, not completed infrastructure.

Lichess networking, accounts and deployment remain explicitly deferred. No Elo result, implementation schedule, or strength gain is claimed by this audit.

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
