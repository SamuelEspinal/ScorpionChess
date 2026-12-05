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
| TestPerftRegression | Six canonical reference fixtures at bounded depths, including castling, pins, promotions, checks, and en passant |

`testsupport.ChessFixtures` loads explicit valid FEN fixtures into the object engine independently of the disabled production FEN codec. It intentionally does not represent FEN clocks, which the object model does not yet store.

Perft fixtures and expected counts come from [Chess Programming Wiki](https://chessprogramming.org/Perft_Results). These test move generation and legality; they do not establish evaluation strength.

## Session boundaries

`application.GameSession` now owns position, history and revision. Its 21 tests verify late-result rejection after move/undo/reset/settings changes, duplicate completion rejection, tokens from another session, cancelled or stale promotion choices, and removing exactly one history entry. Those checks run without constructing `Table` or a JFrame.

These establish the session acceptance rules. Actual Swing event routing, worker ownership and dialog behavior still need controller/view integration tests.

## Remaining application boundaries

These are outstanding behavioral checks, not silently passing or disabled placeholder tests:

- A Swing worker finishing after undo/reset/setup must pass its originating snapshot through the tested session acceptance rules.
- Repeated AI notifications cannot create competing active jobs.
- The Swing callback must leave history unchanged when a result is rejected.
- The dialog must map close/cancel to no move and return a choice against its original snapshot.
- Human-versus-human terminal notifications occur once after a successful move; selection/illegal moves produce no move notification.
- Empty-history menu commands cannot throw, and disabled FEN actions cannot reset a session.

The current `Table` constructor creates a visible singleton JFrame. State acceptance has been extracted and tested; callback orchestration remains in private Swing methods. Worker ownership, notification and real dialog wiring need the remaining controller and dialog/search interfaces.

Do not bypass construction with Unsafe, test source text instead of behavior, or introduce sleep-based GUI tests to claim this coverage. Add deterministic completion/dialog fakes when those application interfaces are extracted.

Full PGN round trips, six-field production FEN, draw counters/repetition, and bitboard parity remain roadmap work. Add their acceptance tests with those implementations.
