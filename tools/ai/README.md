# Offline evaluation and Lichess operation

Use Python 3.11+ with `pip install -r tools/ai/requirements.txt`, or the existing lichess-bot virtual environment. All commands below run from the ScorpionChess repository. Generated data lives in ignored `runs/`; archive important reports elsewhere before deleting it. No tool here learns or changes evaluation weights automatically.

`python -m unittest discover -s tools/ai -p "test_*.py"` checks the reporting/configuration tools.

`python tools/ai/prepare_bridge.py --bridge "D:/Coding Folder/lichess-bot" --jar "D:/Coding Folder/ScorpionChess/target/ScorpionChess-1.0-SNAPSHOT.jar" --rated` creates a separate `scorpion.yml` and launch manifest in the bridge directory. It does not launch anything. The token remains solely in LICHESS_BOT_TOKEN. Prepared settings enable rated standard 5+3 automatic challenges, one game at a time, no pondering, external engine assistance or automatic chat greetings. The existing config.yml is untouched. Stop the bridge before rebuilding its JAR; regenerate the manifest after every build. Lichess/bridge rate limits still apply; opponent availability is not guaranteed.

`python tools/ai/verify_bridge.py --bridge "D:/Coding Folder/lichess-bot" --output runs/lifecycle/games.pgn` uses a dummy token and the real bridge wrapper offline. It checks clock inputs, replay after engine restart, infinite stop/readiness, both-colour complete mate fixtures and PGN output. This does not simulate HTTP reconnects, prove all complete games correct, or validate the account/token against Lichess.

The bridge saves live PGNs under `lichess-bot/scorpion-data/games`. Summarize them with `python tools/ai/telemetry.py "D:/Coding Folder/lichess-bot/scorpion-data/games" --bot YOUR_BOT_USERNAME --output runs/live-summary.json`. Reports include results, opponents, termination reasons and available evaluation annotations; missing annotations stay missing.

Account conversion and live launch remain separate manual steps. Never use the offline test token for a real launch. No credentials belong in this repository or logs.

## Controlled matches

`python tools/ai/match.py --config tools/ai/match.example.json --output runs/match-NAME` runs each opening twice with colours reversed, fresh engines each game and identical clocks/move caps. Copy a baseline JAR before rebuilding and edit the reference command. Commands are argument arrays (never shell strings); `${JAVA_HOME}` and `{repo}` expand locally. Configure matching memory/time budgets. Disable OwnBook on engines that support it to isolate search changes; the original pre-live baseline has no book option and already bypasses book. On Linux replace java.exe with java.

Each output directory is new and contains exact commands/options/JAR and executable SHA256 hashes, original configuration, PGNs with available evaluations/clocks, per-move JSONL with FEN/PV/nodes/depth/time, and a running W/D/L summary. Independent python-chess rules adjudicate games with automatic claimable draws. Time overruns/engine failures forfeit; maximum plies stays unfinished and is excluded from scoring. A process startup/configuration failure aborts the run rather than silently counting a game. No score-based win adjudication is used.

W/D/L counts all completed games, but performance/uncertainty estimates use complete colour pairs only. Unmatched completed games are reported separately to avoid colour bias after a capped/unfinished game; fewer than two complete pairs yields no relative Elo estimate.

The example's 50 ms/move is a short operational smoke run, not strength calibration. Use a broader fixed opening suite and longer controls for decisions; remove movetime_seconds to test real clock allocation. No incomplete run establishes a gain. Summary uncertainty resamples whole colour pairs using a fixed bootstrap seed; a tiny or homogeneous sample is not reliable even if its empirical interval collapses. Relative Elo is versus this reference on these conditions, never an absolute human/Lichess rating. No SPRT is claimed. Preserve reports and compare one feature at a time.

## Node cost

`powershell -File tools/ai/profile.ps1 -Label before` compiles the test-only warmed profiler and records `target/search-profile-before.txt`. Use a different label after a change, run on an otherwise idle machine and archive both reports in runs/. The two columns compare tactical-transition reuse within that build; a before/after comparison is between separately labeled builds. Uninstrumented medians alternate seven pairs after warmup; instrumented exclusive subsystem times are separate. Scores/nodes/PVs must agree for behavior-preserving work. Timings are noisy observations, never CI speed assertions or Elo evidence.

## Search experiments and game review

UCI exposes `UseNullMove` and `UseLMR` independently. SearchPolicyConfig owns defaults and guard/reduction constants; positional weights stay in EvaluationConfig and opening policy in OpeningBookConfig. Defaults remain off until broader held-out matches justify promotion. A smaller tree or a handful of wins cannot establish that a selective search is stronger. Configure one option at a time in the candidate's match JSON; retain identical reference/openings/resources. Diagnostics appear as `info string search stop=... pvs=probes/researches null=probes/cutoffs lmr=probes/researches` and are retained in move telemetry.

prepare_bridge.py accepts explicit --null-move and --lmr experimental overrides when deliberately preparing future trials; neither is enabled by the normal --rated command. BookVariety inherits OpeningBookConfig rather than being forced by the bridge.

Null-move requires a non-root zero window, depth >=4, no check/EP/repetition, substantial non-pawn material on both sides and distance from clock/mate boundaries. The hypothetical board reuses immutable pieces/rights, flips the mover and detaches EP/history/clocks. Synthetic/verification subtrees disable position-table access, further selectivity and quiet-cutoff training. A reduced null fail-high/low is verified on the original position at depth-1; only a bound returns, never a synthetic PV. These guards reduce zugzwang risks but do not prove the heuristic universally safe.

LMR reduces one ply from the fifth legal move at eligible depth >=3 non-root zero-window nodes. Captures/promotions, pawns/kings, castling, checks/evasions and preferred/killer/counter/history-positive moves are protected. An improving reduced result gets a full-depth re-search. Selective search can change fixed-depth scores; it needs playing-strength evidence separately from rules correctness.

`python tools/ai/review.py path/to/games.pgn --bot YOUR_BOT_USERNAME --config tools/ai/match.example.json --seconds 0.5 --max-positions 100 --output runs/review-NAME.json` compares each sampled bot move with the fixed reference specified in the JSON. Book is disabled for reference analysis. It exports FEN, played/suggested moves, completed depths, before/after scores from the bot's perspective, and estimated CP regret; mate scores remain separate. Reference strength/search horizon limits the conclusions. The first N positions are a prefix sample, not a training dataset. Use a stronger independently configured local UCI reference if available. No weights change automatically.

## Live launch (only after offline work)

Regenerate the rated-ready bridge configuration against the final built JAR. `powershell -File tools/ai/start_lichess.ps1` starts it using the user environment token, validates the saved JAR/config hashes and records a timestamped session log. **This command connects to Lichess and can play rated games.** Add `-Upgrade` only once when intentionally converting the dedicated account permanently to BOT. The scripts never call this launcher themselves. Ctrl+C requests shutdown after current games finish; keep the PC awake and online. Lichess availability/account eligibility and live reconnect behavior remain external checks. Games are not training and do not alter the engine.

After an engine/weight change: stop after games finish, rebuild/verify, preserve the previous JAR, run paired comparisons and review reports, then prepare the new bridge manifest before restarting. Keep time controls/hardware fixed when comparing ratings. Live Lichess ratings and offline relative engine estimates are distinct measurements.
