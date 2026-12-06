"""Prepare a separate live configuration; never authenticate, convert an account or start games."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import yaml

BOT_GREETING = "Hi! I'm ScorpionChess, a custom Java chess engine in active development. Thanks for helping test my play!"


def configure(config, jar, java, records, rated=False, null_move=False, lmr=False):
    config['token'] = ''  # Bridge reads LICHESS_BOT_TOKEN; never copy a real token into this file.
    engine = config['engine']
    engine.update(dir=str(jar.parent), name=jar.name, interpreter=str(java),
                  interpreter_options=['-Djava.awt.headless=true', '-jar'], engine_options={'uci': None},
                  protocol='uci', ponder=False,
                  uci_options={'OwnBook': True, 'UseNullMove': null_move, 'UseLMR': lmr},
                  working_dir=str(jar.parent))
    engine.setdefault('draw_or_resign', {}).update(resign_enabled=False, offer_draw_enabled=False)
    for group in ('online_moves', 'lichess_bot_tbs'):
        for item in engine.get(group, {}).values():
            if isinstance(item, dict):
                item['enabled'] = False
    engine.setdefault('polyglot', {})['enabled'] = False
    config['pgn_directory'] = str(records / 'games')
    config['pgn_file_grouping'] = 'game'
    config['quit_after_all_games_finish'] = True
    config['move_overhead'] = 2000
    config['challenge'].update(concurrency=1, variants=['standard'], modes=['casual', 'rated'] if rated else ['casual'],
                               only_bot=False, accept_bot=True, preference='human',
                               min_base=300, min_increment=3, time_controls=['blitz', 'rapid', 'classical'])
    config.setdefault('matchmaking', {}).update(allow_matchmaking=rated, allow_during_games=False,
        challenge_variant='standard', challenge_mode='rated' if rated else 'casual',
        challenge_timeout=1, challenge_initial_time=[300], challenge_increment=[3])
    config['greeting'] = dict(hello=BOT_GREETING, goodbye='', hello_spectators='', goodbye_spectators='')
    return config


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--bridge', type=Path, required=True)
    parser.add_argument('--jar', type=Path, required=True)
    parser.add_argument('--rated', action='store_true', help='Prepare rated automatic matchmaking (does not launch it)')
    parser.add_argument('--null-move', action='store_true', help='Opt into experimental null-move pruning')
    parser.add_argument('--lmr', action='store_true', help='Opt into experimental late-move reductions')
    args = parser.parse_args()
    bridge, jar = args.bridge.resolve(), args.jar.resolve()
    java = Path(os.environ['JAVA_HOME']) / 'bin' / ('java.exe' if os.name == 'nt' else 'java')
    if not jar.is_file() or not java.is_file():
        parser.error('Build the JAR and set JAVA_HOME first')
    records = bridge / 'scorpion-data'
    records.mkdir(exist_ok=True)
    source = bridge / 'config.yml.default'
    config = configure(yaml.safe_load(source.read_text(encoding='utf-8')), jar, java, records, args.rated, args.null_move, args.lmr)
    destination = bridge / 'scorpion.yml'
    destination.write_text(yaml.safe_dump(config, sort_keys=False), encoding='utf-8')
    bridge_revision = subprocess.check_output(['git', '-C', str(bridge), 'rev-parse', 'HEAD'], text=True).strip()
    repo = Path(__file__).resolve().parents[2]
    source_commit = subprocess.check_output(['git', '-C', str(repo), 'rev-parse', 'HEAD'], text=True).strip()
    dirty = subprocess.check_output(['git', '-C', str(repo), 'diff', '--name-only'], text=True).splitlines()
    manifest = dict(jar=str(jar), sha256=hashlib.sha256(jar.read_bytes()).hexdigest(), bridge_revision=bridge_revision,
                    config=str(destination), config_sha256=hashlib.sha256(destination.read_bytes()).hexdigest(),
                    rated=args.rated, external_engine_assistance=False, uci_options=config['engine']['uci_options'],
                    source_commit=source_commit, source_dirty_paths=dirty)
    (records / 'launch-manifest.json').write_text(json.dumps(manifest, indent=2), encoding='utf-8')
    print(f'Prepared {destination}; no connection made. Game data: {records}')


if __name__ == '__main__':
    main()
