# ScorpionChess progress

Last updated: December 5, 2026.

Current focus: repair the playable object engine and game lifecycle before evaluation tuning or bitboard integration.

Read alongside [working instructions](../AGENTS.md), [roadmap](ROADMAP.md), [architecture](ARCHITECTURE.md), and [original audit](PROJECT_AUDIT.md).

## Resume here

1. The human-move notification and empty-history guard edits in `Table.java` are present and source-reviewed. The existing 30-test suite passes with these edits and the terminal-evaluator changes; focused GUI behavior checks remain outstanding.
2. Promotion getter, explicit-type factory overload, and lookup compatibility correction are implemented. Lookup again covers `board.getAllLegalMoves()`; `Player.makeMove()` enforces turn/legality. The human chooser is implemented and source-reviewed, including legality before prompting, cancellation, and board/revision checks.
3. PGN promotion parsing is implemented and source-reviewed: anchored promotion patterns and exact matching by destination, promoted type, capture status, origin file, and successful legal transition. Next: consolidate targeted regressions before expanding file workflows or draw rules.
4. Close the targeted verification gaps below as fixes land. Existing test-suite success alone does not close those gaps.

Working arrangement: explain concrete edits in chat; the user normally changes application code. Direct edits are appropriate when explicitly requested. The user requested this progress document and previously authorized the castling alignment. Routine manual testing assignments are not part of the workflow.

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
| F1 — Search depth | Implemented | Recursive depth decrements normally; constructor rejects depth below one; spinner minimum is one; disabled quiescence helper removed | Depth-sensitive positions, reached-ply assertions, invalid-depth regression, small-depth minimax score comparison |
| F2 — Broken FEN commands | Implemented containment | FEN import/export menu actions disabled and destructive placeholder import removed; real codecs remain outstanding | Automated confirmation that disabled/unimplemented import cannot change the session; later codec round trips |
| F3 — Undo state loss | Implemented | Base undo returns the exact prior board; special en-passant undo override removed | Move/undo restores pieces, side, en-passant state, castling flags, and transition history for normal and special moves |
| F4 — Stale AI results | Implemented safeguards | Active worker ownership, captured position/settings/revision, stale-result rejection, successful-transition guard, invalidation, cooperative interruption, and Swing event-thread startup | Deterministic stale completion after reset/undo/setup; overlapping notifications; cancellation; failed move never enters history |
| F5 — Bitboard blockers | Deferred | Experimental code remains disconnected; constructor, primitive mutation, shifts, indexing, lists, history, hashing, magics, and generator issues remain | Full state invariants, attack oracle comparisons, make/unmake, hash parity, and perft before integration |
| F6 — Castling rights | Implemented | Both colours use matching condition structure, explicit side rights, original king squares, rook ownership/type/first-move checks, and existing path/attack checks | Absent/asymmetric rights for both colours, original-square cases, attacked transit/destination cases |
| F7 — PGN and promotion | Partially implemented | Getter, explicit-type factory, compatibility correction, human chooser, and PGN promotion parsing implemented; broader PGN defects remain | Focused all-type/both-colour/capture promotion checks, cancel/stale-dialog handling, FEN/PGN round trips, malformed input, ambiguity, result and root-position handling |
| F8 — Terminal/draw state | Partially implemented | Checkmate/stalemate scored before heuristics; bounded mate preference; mobility zero guard; king-safety null guard; redundant old mate calculation removed | Exact terminal scores/signs and mate preference. Shared result model, counters, repetition, claimable/automatic draw policies, and dead-position handling remain |
| F9 — Mutable snapshots | Implemented | Builder map copied; stored piece collections protected | Reusing a builder cannot change a built board; exposed collections reject mutation without corrupting state |
| F10 — UI/control gaps | Partially implemented | AI safeguards, duplicate undo-log deletion, successful-human-move notifications, and empty-log guard implemented | Focused notification/empty-log checks, reset/selection consistency, legal highlights, disconnected debug events, inactive preferences/book options, asset caching/stream handling |
| F11 — Build/release process | Outstanding, with documentation started | Audit, architecture, roadmap, root instructions, and this tracker exist | Wrapper, UTF-8, Java release/toolchain enforcement, CI, focused regressions, packaged startup, release metadata and EXE process, dependency review |

The duplicate undo-history removal was discovered during implementation: removing by index and then by move equality could delete an older equivalent move. The second removal has been removed; repeated-move history needs a focused regression.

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
| Targeted regressions for repaired audit findings | Outstanding | Existing suite coverage does not establish every fix |

The [original probe output](audit/observed-results.txt) records pre-fix behavior. The standalone [AuditProbe.java](audit/AuditProbe.java) also assumes some old behaviors: depth zero now throws, and mutating protected collections now throws. Adapt those probes into meaningful assertions before using them to verify the repaired code. Do not present historical output as current results.

## Roadmap phase checklist

### Phase 0 — Reproducible baseline

- Implement wrapper, UTF-8, release/toolchain enforcement, and CI.
- Add focused regressions and maintain canonical perft gates.
- Document build/run and Windows release steps; reconcile generated metadata and redundant test dependencies.
- Verify packaged entry point/startup and assets.
- Establish dependency advisory/update checks.

### Phase 1 — Rules, search, and complete position semantics

- Verify implemented depth, immutability, undo, castling, and terminal-scoring fixes.
- Implement explicit promotion identity and distinguish legal moves from movement candidates.
- Establish a shared result/adjudication model.
- Add counters, repetition history, and explicit draw policies.
- Add remaining edge-case fixtures and small-depth search oracle comparisons.

### Phase 2 — Session control and AI lifecycle

- Verify the implemented worker lifecycle safeguards.
- Verify implemented human game-over and empty-history edits with focused automated checks.
- Extract `GameSession` and `GameController`; centralize move, undo, reset, import, and setup transitions.
- Introduce typed state/progress events and connect debug feedback.
- Resolve remaining selection/reset, legal-highlight, inactive-option, and resource-handling issues.

### Phase 3 — Position and game files

- Keep FEN actions disabled until implemented.
- Deliver validated six-field FEN round trips.
- Deliver structured PGN records and SAN parsing/formatting, including promotion identity.
- Preserve the current session on failed imports and report save errors.
- Define encoding, overwrite behavior, tags, numbering, results, and custom starting positions.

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

After each agreed change, record the implementation status, actual automated check results, and remaining verification. Add new defects to the coverage table and link them to the relevant phase. Keep the original audit as a historical snapshot. Update roadmap priorities explicitly if scope or dependencies change.

## Checkpoint scope

The user requested a separate bug-fix checkpoint branch, `feat/chess-bugfix-checkpoint`, containing application changes and this progress tracker. Supporting AI instruction/audit/architecture/roadmap files and the audit harness are kept locally and excluded from this checkpoint, along with IDE metadata. References to those supporting files describe local context; they are not included in this commit.
