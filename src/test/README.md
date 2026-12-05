# Regression suite

Run from the repository root:

~~~powershell
mvn test
~~~

Use `mvn -o test` when Maven dependencies/plugins are already cached. The Maven configuration discovers classes named `Test*`. Tests use JUnit Jupiter API/engine already declared in the project; no new dependencies are required.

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

`testsupport.ChessFixtures` loads explicit valid FEN fixtures into the object engine independently of the disabled production FEN codec. It intentionally does not represent FEN clocks, which the object model does not yet store.

Perft fixtures and expected counts come from [Chess Programming Wiki](https://chessprogramming.org/Perft_Results). These test move generation and legality; they do not establish evaluation strength.

## Session boundaries

`application.GameSession` now owns position, history and revision. Its 21 tests verify late-result rejection after move/undo/reset/settings changes, duplicate completion rejection, tokens from another session, cancelled or stale promotion choices, and removing exactly one history entry. Those checks run without constructing `Table` or a JFrame.

GameController now owns search jobs, turn advancement, terminal notifications and promotion acceptance. Its 31 headless checks use manual search completions and injectable chooser/listener implementations. They cover cancelled jobs delivering success/failure anyway, replacement ownership, duplicate/illegal results, setup/reset/undo during work, and reset/setup inside a promotion prompt. No sleeps or private-field reflection are required.

## Remaining application boundaries

These are outstanding behavioral checks, not silently passing or disabled placeholder tests:

- The thin Swing adapter must deliver callbacks on the event thread and forward cancellation to the actual SwingWorker.
- The real dialog buttons/close action must map to the tested chooser choices/null cancellation.
- Actual rendering and menu/event wiring should remain consistent with controller events.
- Empty-history menu commands cannot throw, and disabled FEN actions cannot reset a session.

The current Table constructor still creates a visible singleton JFrame. Session and controller policies are headless and tested. Table is now an adapter/view: it supplies SwingWorker execution, JOptionPane choices and listener rendering. Native window/widget behavior itself is not exercised by the headless suite.

Do not bypass construction with Unsafe, test source text instead of behavior, or introduce sleep-based GUI tests to claim native window coverage.

Six-field FEN and draw counters/repetition now have tests. Material detection is conservative; intended-next-move claim UI and arbitrary locked dead-position solving remain outside this scope. Full PGN round trips and bitboard parity remain roadmap work.
