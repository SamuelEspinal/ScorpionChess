# Scorpion Chess

### 🕹️ A Chess Engine with AI Built in Java

Scorpion Chess is a powerful chess engine designed to play against you with a smart AI opponent. This project is a personal milestone, inspired by my love for the game of Chess, which has been a beautiful and enriching part of my life. I hope to share this passion with others through this project.

---

## 🌟 Features

- **AI Opponent**: Challenge a smart chess bot built with Alpha-Beta algorithm.
- **Fully Built in Java**: Engineered using the Java programming language.
- **Inspired by Passion**: A heartfelt project celebrating the game of Chess.

---

## 📖 Learn More About the AI

If you’re curious about the inner workings of the AI used in this engine, check out the **Projects** section on my [website](https://samuelespinal.com/projects/scorpion-chess) for a detailed breakdown. You’ll learn about the algorithms, heuristics, and design principles that make Scorpion Chess tick.

---

## 🏆 Credits

- **[Software Architecture and Design](https://www.youtube.com/@amir650)**: Guidance and tutorial for structuring the project.
- **[Sebastian Lague](https://www.youtube.com/c/SebastianLague)**: Tutorials and ideas that expanded my understanding of chess engine development.

---

A Java 17 Swing chess application. Local play and AI use the object-based engine; the experimental bitboard engine is not connected to gameplay.

## Build and verify

Install a JDK version 17 or newer and set `JAVA_HOME` to its installation directory. The wrapper downloads checksum-pinned Maven 3.9.16 on its first run, so a separate Maven installation is unnecessary. Internet access is required initially for Maven and dependencies; subsequent cached builds can use `--offline`.

Windows PowerShell:

```powershell
.\mvnw.cmd --batch-mode "-DargLine=-Djava.awt.headless=true" clean verify
```

Linux/macOS:

```sh
sh ./mvnw --batch-mode -DargLine=-Djava.awt.headless=true clean verify
```

`verify` runs the chess/session/controller/file regressions, builds the executable JAR, then launches that JAR in a separate JVM from a temporary working directory. The packaged check verifies the entry point, Java 17 class format, engine initialization, all 13 bundled images, and a legal opening-book lookup. Missing artwork/book resources are rejected by the smoke diagnostic. It does not open or test the Swing window.

The build enforces JDK 17+ and Maven 3.9 or newer in the 3.x series, compiles against Java 17 APIs using `--release 17`, and uses UTF-8. Build plugins are pinned; archive timestamps use the checked-in `project.build.outputTimestamp`. Change that timestamp deliberately when preparing a release. Application dependency upgrades remain separate from this build configuration.

GitHub Actions is configured to run clean verification on Windows and Linux with Java 17, plus Linux with Java 21. Reports are uploaded even when verification fails. A local successful build does not establish that these hosted jobs have run.

## Run

Use Java 17 or newer in a graphical desktop session:

```sh
java -jar target/ScorpionChess-1.0-SNAPSHOT.jar
```

The JAR includes its runtime dependencies and artwork; it can run outside the repository. For a headless packaging diagnostic:

```sh
java -Djava.awt.headless=true -jar target/ScorpionChess-1.0-SNAPSHOT.jar --smoke-test
```

The diagnostic exits with an error if engine initialization, an image or the opening repertoire fails. Normal startup schedules the Swing UI on the event dispatch thread.

## AI play

AI play uses iterative deepening with legal captures/promotions and check evasions at tactical leaves. Setup Game chooses a maximum depth from 1 to 64; desktop search also has a 100000-node and roughly three-second budget per move, configured in [SearchConfig.java](src/main/java/engine/config/SearchConfig.java). Budget exhaustion returns the last completed iteration, or a legal fallback if none finishes. These cooperative limits can have operation overhead. The debug panel shows completed depth, nodes, elapsed time, stop reason and score. Depth is not an Elo rating.

Search uses a bounded per-search position cache of 16384 entries. Cached move lines are rebound to the current board. Scores are reused only at matching remaining depth after a pawn move/capture resets the reversible history window; otherwise entries assist ordering only. Debug output includes cache hits and cutoffs.

A separate 4096-slot pawn-structure cache belongs to each search. Exact White/Black pawn placements verify every hit; collisions replace entries without reusing mismatched facts. It stores isolated/doubled-pawn counts and passer/protection masks, with no Board/Move references. Phase, kings, non-pawn blockers, path control, en passant and game results remain live. Standalone evaluation keeps an uncached reference path. This changes computation cost, not weights or fixed-work search results; measured speed varies by position. Existing debug cache counters still describe the position cache. See [pawn-cache checks and timing](src/test/README.md#pawn-cache-checks-and-timing).

Quiet move ordering uses two killer hints per ply, a bounded countermove table keyed by the previous side/piece/destination, and history rewards per side/from/to. All reset for each move search. A legal quiet cutoff teaches a reply outside check; a later lookup rebinds and validates that reply against the current snapshot. Promotion context uses the promoted type. Preferred moves and non-losing tactics stay ahead of killers, then countermoves, then history; losing exchanges follow quiet moves. These hints change search order without changing evaluation or discarding moves.

Static exchange evaluation estimates material gain after legal recaptures on a move's destination. Non-losing tactics are searched before quiet hints, and losing exchanges after them; a preferred PV/cache move retains first priority. SEE is used only for ordering and never discards a move. It is a least-attacker approximation; full tactical search still handles checks, threats and sacrifices.

Search reuses the game result already computed for an immutable position when evaluating it, avoiding duplicate rule/legality scans. Optional subsystem profiling and a warmed fixed-position comparison command are documented in [the test README](src/test/README.md#opt-in-search-profiling). Profiling is disabled during normal play; these comparisons measure implementation cost, not Elo. The [tactical/endgame position pack](src/test/README.md#tactical-and-endgame-position-pack) separately records repeatable moves, scores, nodes and legal lines across 24 versioned positions; its fixed-work checks bypass opening-book play.

## Evaluation tuning

All active object-engine evaluation weights and positional tables live in [EvaluationConfig.java](src/main/java/engine/config/EvaluationConfig.java). Future evaluation terms must define their weights there too. Groups document material, general bonuses, mobility, pawn structure, passed pawns, rook activity, king pressure, pawn shield, phase and terminal scoring; private square tables retain their existing colour-specific values. Pawn shelter is reported separately in Evaluate Board and fades with the opponent's remaining material. Search limits and ordering policies are separate from evaluation weights.

Edit the config, rebuild with the Maven wrapper, then restart the application. Gameplay search budgets live separately in `SearchConfig`: `MAX_NODES_PER_MOVE = 100_000` and `MAX_MILLIS_PER_MOVE = 3_000` (milliseconds). Setup Game supplies maximum depth; any one of depth, nodes or time can end the search. Values are fixed during a search; there is no live reload. Material changes also affect SEE/capture ordering. Terminal scales are correctness constraints. After intentional tuning, review the fixed score/table baselines and run verification; update expected values only when the new behavior is understood.

Mobility scores king-safe knight/bishop/rook/queen destinations at 4/4/2/1 points per move. By default, destinations controlled by enemy pawns earn no mobility points, including defended captures; geometric control includes pinned pawns and empty diagonals. Capturing an undefended pawn can still count. `EvaluationConfig.Mobility.EXCLUDE_ENEMY_PAWN_ATTACKS` controls this policy. Pawn and king moves have separate terms. This evaluation filter does not prune legal moves or prove safety from other pieces; tactical search can still choose sacrifices.

King safety uses current placement, pawn shelter and enemy pressure. Castling itself grants no fixed evaluation bonus; the engine retains castling state and exact undo behavior.

Rook activity awards +20 on open files or +10 on semi-open files (no friendly pawns). White's seventh rank / Black's second rank adds +15 when the enemy king is on its back rank or an enemy pawn on that rank is reachable along an unobstructed horizontal line. Each rook is scored once per feature. An unobstructed friendly rook pair on a rank/file adds +10 once per pair; any intervening piece blocks it, so three collinear rooks have two adjacent connections. Promoted and pinned rooks count geometrically; this does not guarantee a legal recapture. Weights live in `EvaluationConfig.Rooks`, including `CONNECTED_PAIR_BONUS`.

Passed pawns receive advancement bonuses that grow toward promotion and increase in endgames. Enemy pawns ahead on the same or adjacent files prevent the bonus; only the frontmost friendly pawn per file scores. Friendly pawn support adds +10 in the middlegame / +20 in the endgame, once per eligible passer even with two supporters. Support means a friendly pawn diagonally behind it; pinned supporters count structurally, and need not themselves be passed. Add support before phase blending; any immediate blocker reduces the combined bonus to 25 percent. Rank tables, support weights and the blocker percentage live in `EvaluationConfig.PassedPawns`, and Evaluate Board displays the term separately. Protection does not guarantee a legal recapture or promotion.

The bishop-pair bonus applies once when friendly bishops occupy both square colours. Promoted bishops count; two same-colour bishops do not qualify. The weight remains `EvaluationConfig.General.BISHOP_PAIR_BONUS = 25`.

## Opening book

AI gameplay now checks the current position against [104 opening paths across 36 families](src/main/resources/book/classical-repertoire.tsv), including replies to `1.e4`, `1.d4`, `1.c4` and `1.Nf3`. Turn, castling rights and legal en passant distinguish positions; transpositions can reach the same continuation. Every selected move is rebound and validated against the live board. Deviations, exhausted depth caps or unavailable/invalid data fall back to normal search.

Preferences -> Use Book Moves toggles book play. The debug panel identifies book moves separately from searched scores. [OpeningBookConfig.java](src/main/java/engine/config/OpeningBookConfig.java) centralizes enablement, global/profile depth ceilings, explicit position-level move weights, seeded variety and optional sharp lines. Defaults favour classical e4/d4 development and mainstream replies; forcing-profile lines, King's Gambit and Benko paths are excluded unless enabled. Source-line frequency never determines move weight.

One ply means one side's move. Profile ceilings are quiet 16 plies (8 full moves), mainline 24 (12), forcing 32 (16), sideline 12 (6); each source path can stop earlier. The earliest of the global cap, profile ceiling, row cap or missing continuation ends book play. These caps count from the game's fullmove number, so imported late-game FENs do not restart the book clock. The first book load runs in the background and is cached; later lookups use the immutable position index. Edit resources/config, rebuild and restart to apply changes.

The repertoire uses selected CC0 [Lichess opening-name data](https://github.com/lichess-org/chess-openings) pinned to revision `48a8c0e733facfdc9a3723fe882e51ec28014074`. Names/legal lines do not certify best moves or playing strength; initial preferences are design choices. See [data format, family inventory and research notes](src/main/resources/book/README.txt).

## Saved games

The File menu supports loading/pasting/exporting six-field FEN and loading/saving one PGN mainline. Failed imports preserve the current game. Saves replace UTF-8 files after complete serialization; overwrite confirmation is handled by the desktop UI.

PGN preserves starting positions, legal SAN moves, tags and results. Comments, annotations and variations are skipped on import rather than retained. FEN contains a position and move counters, so repetition history before an imported FEN is unavailable.

See [regression coverage](src/test/README.md) and [implementation progress](docs/PROGRESS.md) for tested behavior and remaining limits.

## Board preferences and menus

Legal-move highlights use validated moves, including castling and en passant. Empty destinations show dots and captures show rings. Preferences provides tile/highlight colour choices, immediate highlight toggling and board flipping. Piece images are cached for board and capture-panel redraws.

Only the original piece set is bundled. Additional artwork and exchange analysis are disabled with explanations until implemented. Evaluate Board and Current State display in the app. Setup Game applies edits after OK; Cancel/close preserves the current configuration. Undo and Claim Draw are enabled only when available; draw claims are limited to human turns.

## Windows releases

The reproducible artifact from this build is the executable JAR above. Existing `.exe` files and the historical Launch4j log are not regenerated or validated by Maven. A maintained Launch4j configuration, runtime bundling decision, installer/signing process and Windows GUI acceptance checks remain release work; do not treat old executables as builds of the current source.

Passer king access is a separate endgame term: from relative rank 4, compare king distances to the pawn's next square, capped per passer and discounted for blockers. Weights/cap/minimum rank live in `EvaluationConfig.PassedPawns`; geometric distance does not prove promotion.

Passer path control is reported separately: current friendly-only, enemy-only and contested control of empty forward squares is scored until the first blocker, with endgame taper. Policy weights/caps live in `EvaluationConfig.PassedPawns`; occupied squares and future pawn races are distinct.

King-zone pressure now scales with the opponent's remaining non-pawn material. Sparse positions retain a small signal and checked kings retain full pressure; terminal mates remain separate. Scale floors and cap live in `EvaluationConfig.KingPressure`.

Capture threats now reward only legal captures with positive SEE gain, once per victim, using `EvaluationConfig.CaptureThreats` (5 percent of gain capped at 300, at most 15 points per target). Equal/losing/illegal captures and king targets earn nothing. This costs more than the previous candidate counter; set `GAIN_PERCENT = 0` and rebuild to disable. SEE approximates exchanges and does not prove a forced tactical win.

Search uses Principal Variation Search: later alternatives get narrow probes and promising in-window results receive full re-searches. Scores and legal moves are unchanged at an equal completed horizon; node effects depend on the position.

Deeper iterations use aspiration windows around the last completed score, widening failed bounds before publishing a result. `SearchPolicyConfig` stores the initial width and starting depth; node costs can improve or regress depending on score stability.

Clock-aware callers can use `TimeManagement.allocate` for soft/hard budgets from remaining time and increment; policy constants live in `SearchPolicyConfig`. The desktop still uses its fixed per-move limits. Chess FEN move counters are unrelated to these thinking-time clocks.

## Headless UCI mode

UCI now shares the desktop repertoire. `setoption name OwnBook value false` disables it for matches/analysis; `setoption name BookVariety value false` chooses the highest-weight continuation deterministically. Infinite analysis always searches. Book choices are labeled with `info string book` and do not invent an evaluation score. Missing/out-of-book/restricted positions fall back to search. See tools/ai/README.md for offline reports and bridge preparation.

Launch the packaged engine for a chess GUI, bot bridge or match tool with Java 17+:

```sh
java -Djava.awt.headless=true -jar target/ScorpionChess-1.0-SNAPSHOT.jar --uci
```

The normal launch still opens Swing. UCI mode uses stdin/stdout and supports `uci`, `isready`, `ucinewgame`, `position startpos` or six-field `position fen` with legal coordinate moves, `go`, `stop` and `quit`. Search limits include depth (up to 64), nodes, movetime, wtime/btime, winc/binc, movestogo, mate-depth limits, infinite and searchmoves. Promotions require q/r/b/n suffixes; terminal positions return `bestmove 0000`. Info scores are relative to the side to move. The reader remains responsive during search; stop returns the last completed result or an unscored legal fallback. Infinite search waits for stop before bestmove. Send stop and read bestmove before quit when a final move is needed; EOF/quit cancels pending output.

Position lines are transactional. A replacement position/new game/search revokes old output ownership; search does not automatically commit its result to the protocol position. Clock inputs use `TimeManagement`; explicit movetime takes precedence, while infinite ignores clock expiry. Desktop SearchConfig limits are unchanged. UCI shares the bundled repertoire through OwnBook/BookVariety. UseNullMove and UseLMR expose guarded search experiments; defaults remain disabled pending stronger playing evidence. Pondering, Chess960, MultiPV and configurable hash/thread options are not advertised.

UCI enables external match testing and is supported by the [lichess-bot bridge](https://github.com/lichess-bot-devs/lichess-bot). It neither measures Elo by itself nor deploys a Lichess bot. Match calibration, bot-account credentials and bridge setup remain separate work.
