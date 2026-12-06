ScorpionChess position benchmark v1
==================================

Provenance
----------
positions.tsv contains 12 locally constructed synthetic positions and their
colour/rank reflections (24 rows). They are not imported master games, published
studies, tablebase results or engine-generated best moves. IDs are stable; keep
expectations/limits versioned and document intentional changes. Poisoned-pawn,
mate and pawn-race shapes also occur in our pre-existing search tests/profile.
The other shapes expand the shared pack. Reflected rows apply the same objective
with colours/ranks swapped; explanatory square names refer to the original row.

Methodology reading (reviewed December 6, 2026):
https://arasanchess.org/testsuite.shtml
Arasan illustrates best-move and avoid-move test categories. No Arasan positions
or prose are copied. Our much smaller/easier pack does not reproduce that suite
or its difficulty. Position tests complement, and do not replace, match testing.

Objectives and limits
---------------------
All rows use 200000 nodes, depths 1..4, and a frozen search deadline clock. Only
depth/node limits can stop these runs; elapsed wall time is measured outside the
search for diagnosis. This avoids a slower machine changing a CI expectation.
An incomplete requested depth fails even if a fallback happens to match a move.
The finite node cap bounds search work without asserting a machine-speed threshold.

MATE: selected move must immediately checkmate (not just have a large score).
BEST: match an explicitly accepted coordinate move for the stated shallow task.
      These are not claims that every alternative loses or is theoretically bad.
AVOID: do not select the specified losing capture; any legal alternative qualifies.
TERMINAL: match exact root result, no move, and the correct terminal score.
OBSERVE: complete search and replay a legal PV, recording choices/scores without
         asserting a strategically best move or a tablebase win/draw classification.

Task pairs:
  mate-one           Immediate mate for each colour.
  hanging-queen      Rook captures an undefended queen.
  poisoned-pawn      Queen capture loses to a rook recapture at a tactical leaf.
  knight-fork        Checking knight fork wins the queen within three plies.
  queen-promotion    Immediate queen promotion at depth one.
  rook-underpromotion Rook promotion avoids queen-promotion stalemate at depth one.
  en-passant         Capture removes the enemy pawn and creates a passer.
  stalemate          Root draw, no move, zero score.
  checkmate          Root mate, no move, correct score perspective.
  seventy-five       Root automatic draw from the halfmove counter.
  pawn-race          Quiet paired-pawn ending, observation only.
  opposition         King/pawn activity, observation only.

Promotion expectations deliberately use depth one: at depth two a king-first
continuation can preserve a win and score higher. Tests separately verify that
queen promotion stalemates in the rook-underpromotion pair, and that deeper search
avoids it; valid king-first moves are accepted there. No engine bug is inferred
from taking a different winning route. New distinct objectives should get new IDs.

TSV schema
----------
id, category, six-field fen, depth, nodes, expectation, moves, detail, source.
Use UTF-8 and TAB separators. Comments start #. Moves are comma-separated UCI
coordinates, including q/r/b/n promotion suffixes; use - when no list applies.
BEST/AVOID require move lists; other modes require -. TERMINAL detail is an exact
GameResult.Reason name. Other detail/source fields explain the assertion/provenance.

Running and comparing
---------------------
JUnit TestPositionBenchmark runs every row twice and checks repeated move, score,
nodes, cache hits, stop reason and replayable PV. It also checks corpus coverage,
listed-move legality, promotion rationale, failed-horizon handling and report output.
It writes target/position-benchmark-regression.txt during normal Maven tests.

After Maven test/package, Windows PowerShell:
  & (Join-Path $env:JAVA_HOME 'bin/java.exe') "-Djava.awt.headless=true" -cp "target/test-classes;target/ScorpionChess-1.0-SNAPSHOT.jar" engine.Player.ai.PositionBenchmark current
Linux/macOS: use java and a colon instead of the classpath semicolon.
The helper/resources live under src/test and are not shipped with the application.

Reports include environment, FEN, target depth/node budget, expectation/list,
completion status, selected move, White-positive score, visited nodes, cache
hits/cutoffs, elapsed milliseconds and full legal PV. A failed objective exits
nonzero after preserving the report. OBSERVE passes mean legal completed search,
not solved strategic tasks. The runner bypasses the book and desktop SearchConfig.
Compare identical corpus/limits with separate labels before/after an engine change.
Do not demand identical nodes or moves between versions: valid ordering/evaluation
improvements can change them. Compare repeated results within one version for
determinism; review changed choices against each task's stated objective.
Cold elapsed times include JVM/GC/OS variation; use the separate warmed
SearchBenchmark for profiling. Neither report establishes Elo or general strength.
