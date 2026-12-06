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

The example's 50 ms/move is a short operational smoke run, not strength calibration. Use a broader fixed opening suite and longer controls for decisions; remove movetime_seconds to test real clock allocation. No incomplete run establishes a gain. Summary uncertainty resamples whole colour pairs using a fixed bootstrap seed; a tiny or homogeneous sample is not reliable even if its empirical interval collapses. Relative Elo is versus this reference on these conditions, never an absolute human/Lichess rating. No SPRT is claimed. Preserve reports and compare one feature at a time.

## Node cost

`powershell -File tools/ai/profile.ps1 -Label before` compiles the test-only warmed profiler and records `target/search-profile-before.txt`. Use a different label after a change, run on an otherwise idle machine and archive both reports in runs/. The two columns compare tactical-transition reuse within that build; a before/after comparison is between separately labeled builds. Uninstrumented medians alternate seven pairs after warmup; instrumented exclusive subsystem times are separate. Scores/nodes/PVs must agree for behavior-preserving work. Timings are noisy observations, never CI speed assertions or Elo evidence.
