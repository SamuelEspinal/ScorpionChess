# Offline evaluation and Lichess operation

Use Python 3.11+ with `pip install -r tools/ai/requirements.txt`, or the existing lichess-bot virtual environment. All commands below run from the ScorpionChess repository. Generated data lives in ignored `runs/`; archive important reports elsewhere before deleting it. No tool here learns or changes evaluation weights automatically.

`python -m unittest discover -s tools/ai -p "test_*.py"` checks the reporting/configuration tools.

`python tools/ai/prepare_bridge.py --bridge "D:/Coding Folder/lichess-bot" --jar "D:/Coding Folder/ScorpionChess/target/ScorpionChess-1.0-SNAPSHOT.jar" --rated` creates a separate `scorpion.yml` and launch manifest in the bridge directory. It does not launch anything. The token remains solely in LICHESS_BOT_TOKEN. Prepared settings enable rated standard 5+3 automatic challenges, one game at a time, no pondering, external engine assistance or automatic chat greetings. The existing config.yml is untouched. Stop the bridge before rebuilding its JAR; regenerate the manifest after every build. Lichess/bridge rate limits still apply; opponent availability is not guaranteed.

`python tools/ai/verify_bridge.py --bridge "D:/Coding Folder/lichess-bot" --output runs/lifecycle/games.pgn` uses a dummy token and the real bridge wrapper offline. It checks clock inputs, replay after engine restart, infinite stop/readiness, both-colour complete mate fixtures and PGN output. This does not simulate HTTP reconnects, prove all complete games correct, or validate the account/token against Lichess.

The bridge saves live PGNs under `lichess-bot/scorpion-data/games`. Summarize them with `python tools/ai/telemetry.py "D:/Coding Folder/lichess-bot/scorpion-data/games" --bot YOUR_BOT_USERNAME --output runs/live-summary.json`. Reports include results, opponents, termination reasons and available evaluation annotations; missing annotations stay missing.

Account conversion and live launch remain separate manual steps. Never use the offline test token for a real launch. No credentials belong in this repository or logs.
