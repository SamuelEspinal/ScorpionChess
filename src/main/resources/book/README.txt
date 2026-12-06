ScorpionChess classical repertoire: research and data preparation
==============================================================

Status
------
104 selected source paths across 36 families. Every complete source PGN is
validated by TestOpeningRepertoireData. The resource and OpeningBookConfig
are ready for a future book consumer. Gameplay still uses IterativeSearch;
the book lookup service, move preferences and menu integration are pending.
Legality/identity tests do not establish move quality or playing strength.

Sources and selection
---------------------
Move/name source: https://github.com/lichess-org/chess-openings
Pinned revision: 48a8c0e733facfdc9a3723fe882e51ec28014074
Data dedication: CC0-1.0; see the upstream COPYING.txt and README.md.
The source is an opening-name classifier, not a recommended-move database.
This file is a selected, editable seed repertoire, not a complete opening tree.
Full source PGN is retained, including any tail beyond the configured cap.
These source names and moves are factual data; no guide prose is copied.

Selection background/readings (reviewed December 6, 2026):
https://chessprogramming.org/Opening_Book
https://www.chess.com/openings
https://www.chess.com/openings/Ruy-Lopez-Opening
https://www.chess.com/openings/Italian-Game
https://www.chess.com/openings/Sicilian-Defense
https://www.chess.com/openings/Queens-Gambit
https://www.chess.com/openings/French-Defense
https://www.chess.com/openings/Caro-Kann-Defense
https://www.chess.com/openings/London-System
https://www.chess.com/openings/Nimzo-Indian-Defense

Depth policy
------------
One ply is one player's move; two plies are one full move.
The following are initial ScorpionChess design choices, not source-prescribed
optimal depths or proof that the engine can handle every resulting middlegame:
  quiet:     ceiling 16 plies / 8 full moves
  mainline:  ceiling 24 plies / 12 full moves
  forcing:   ceiling 32 plies / 16 full moves
  sideline:  ceiling 12 plies / 6 full moves
A line uses its explicit max_plies, bounded by that profile and available PGN.
Long common lines can go deeper; short named source paths stop earlier.
Current eligible paths range from 5 to 28 plies. Never pad a line with guessed
moves just to reach a ceiling. An absent continuation must hand over to search.
Book length is unrelated to the search maximum depth chosen in Setup Game.

Editable data contract
----------------------
classical-repertoire.tsv is UTF-8, with comments beginning # and this schema:
  id, family, eco, name, profile, max_plies, pgn, source_file (TAB-separated)
Identifiers are unique. ECO references the source a.tsv..e.tsv file at the
pinned revision. Names are preserved from the upstream data, including its
spelling. max_plies must be positive, no larger than the complete PGN's move
count, and no larger than OpeningBookConfig.maxPlies(profile).
Change the data/caps, run verification, rebuild and restart to update the JAR.

How the future book should respond
---------------------------------
Follow the exact position, not a script selected by the first move alone.
Examples of branch points covered by the selected sequences:
  1.e4 e5 2.Nf3 Nc6: 3.Bb5 -> Ruy Lopez; 3.Bc4 -> Italian; 3.d4 -> Scotch.
  1.e4 c5: Open Sicilian versus Alapin/Closed/Rossolimo/Moscow branches.
  1.e4 e6 2.d4 d5: Advance, Winawer, Tarrasch, Classical, Exchange/Rubinstein.
  1.e4 c6 2.d4 d5: Classical, Advance, Exchange/Panov and Two Knights routes.
  1.d4 d5 2.c4: Queen's Gambit Declined/Accepted, Slav and Semi-Slav.
  1.d4 Nf6 2.c4 e6: 3.Nc3 Bb4 -> Nimzo-Indian; 3.Nf3 b6 -> Queen's Indian.
  1.c4 / 1.Nf3: English/Reti structures and transpositions.
The data includes moves for both colours; it does not choose an active White
or Black repertoire by itself. A conservative launch profile should prefer
classical e4/d4 development and mainstream replies, with sharp gambits optional.

Before enabling gameplay
------------------------
Compile legal coordinate/promotion edges keyed by position, including turn,
castling rights and effective en passant; exclude halfmove/fullmove counters.
Deduplicate identical edges. Do not turn the number of named source lines into
move-quality weights: one family has more names than another. Define explicit
position-level move preferences and optional seeded variety separately.
Rebind/validate every selected move against the live snapshot and preserve the
controller's stale-result protection. On deviation, absent/invalid entries or
cap exhaustion, use normal search; do not force a planned move sequence.
Review active lines/preferences for suitability before claiming an improved
playing repertoire. Add position-key, transposition, book on/off, fallback,
controller lifecycle, UI and packaged-resource integration checks. Enable the
existing Use Book Moves menu only after those pieces work.

Family inventory
----------------
Ruy Lopez                    8 paths   12..28 eligible plies
Italian                      7 paths   10..18 eligible plies
Scotch                       3 paths    8..13 eligible plies
Four Knights                 2 paths    9..12 eligible plies
Petroff                      2 paths    9..16 eligible plies
Vienna                       2 paths    9..10 eligible plies
King's Gambit                2 paths    6..16 eligible plies
Philidor                     2 paths    8..16 eligible plies
Bishop's Opening             1 paths    7..7  eligible plies
Sicilian Open                9 paths   13..20 eligible plies
Anti-Sicilian                5 paths    5..18 eligible plies
French                       7 paths   10..18 eligible plies
Caro-Kann                    5 paths    6..19 eligible plies
Scandinavian                 2 paths    6..10 eligible plies
Pirc                         2 paths   10..12 eligible plies
Modern                       1 paths    6..6  eligible plies
Alekhine                     2 paths   17..20 eligible plies
Queen's Gambit Declined      4 paths   12..22 eligible plies
Queen's Gambit Accepted      2 paths    6..16 eligible plies
Slav                         2 paths   15..16 eligible plies
Semi-Slav                    3 paths   12..20 eligible plies
Nimzo-Indian                 4 paths   10..16 eligible plies
Queen's Indian               2 paths   13..16 eligible plies
King's Indian                3 paths   16..20 eligible plies
Grunfeld                     2 paths   13..16 eligible plies
Catalan                      2 paths   12..16 eligible plies
Bogo-Indian                  1 paths   16..16 eligible plies
Benoni                       1 paths   16..16 eligible plies
Benko                        1 paths   17..17 eligible plies
Dutch                        3 paths   12..15 eligible plies
London                       2 paths    8..11 eligible plies
Colle                        1 paths   16..16 eligible plies
Trompowsky                   1 paths    5..5  eligible plies
English                      4 paths   12..16 eligible plies
Reti                         2 paths   11..12 eligible plies
King's Indian Attack         2 paths   15..16 eligible plies
