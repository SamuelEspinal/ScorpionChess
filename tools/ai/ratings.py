"""Public Lichess rating snapshots tied to engine builds. No API token is read."""
import argparse
import csv
from datetime import datetime, timezone
import json
from pathlib import Path
import re
import subprocess
import threading
import urllib.request

USER_AGENT = 'ScorpionChess rating tracker (https://github.com/SamuelEspinal/ScorpionChess)'
POOLS = ('bullet', 'blitz', 'rapid', 'classical', 'correspondence')


def fetch_user(username):
    if not re.fullmatch(r'[A-Za-z0-9_-]{2,30}', username):
        raise ValueError('Invalid Lichess username')
    request = urllib.request.Request(f'https://lichess.org/api/user/{username}', headers={'User-Agent': USER_AGENT})
    with urllib.request.urlopen(request, timeout=20) as response:
        return json.load(response)


def snapshot(user, manifest):
    return dict(timestamp=datetime.now(timezone.utc).isoformat(), username=user['username'], title=user.get('title'),
                counts={key: user.get('count', {}).get(key, 0) for key in ('all', 'rated', 'win', 'draw', 'loss', 'playing')},
                perfs={pool: {key: perf.get(key) for key in ('rating', 'games', 'rd', 'prov', 'prog')}
                       for pool, perf in user.get('perfs', {}).items() if pool in POOLS},
                build={key: manifest.get(key) for key in ('sha256', 'config_sha256', 'source_commit', 'source_dirty_paths',
                                                         'bridge_revision', 'uci_options')})


def save_snapshot(row, output):
    output.mkdir(parents=True, exist_ok=True)
    journal = output / 'ratings.jsonl'
    with journal.open('a', encoding='utf-8') as stream:
        stream.write(json.dumps(row) + '\n')
    rows = [json.loads(line) for line in journal.read_text(encoding='utf-8').splitlines() if line.strip()]
    with (output / 'ratings.csv').open('w', newline='', encoding='utf-8') as stream:
        writer = csv.writer(stream)
        writer.writerow(['timestamp_utc', 'username', 'engine_sha256', 'config_sha256', 'source_commit', 'pool', 'rating', 'provisional',
                         'rating_deviation', 'pool_games', 'account_rated_games'])
        for item in rows:
            for pool, perf in item['perfs'].items():
                writer.writerow([item['timestamp'], item['username'], item['build']['sha256'], item['build'].get('config_sha256'), item['build'].get('source_commit'),
                                 pool, perf['rating'], perf['prov'], perf['rd'], perf['games'], item['counts']['rated']])
    text = ['# ScorpionChessBOT rating history', '',
            'Public Lichess observations, grouped by pool. Provisional starting values are not measured strength.',
            'Rating movements also reflect opponents, time controls and uncertainty; use controlled matches to attribute improvements.', '',
            '| UTC | Engine SHA | Config SHA | Rated account games | Blitz | Rapid | Classical |', '| --- | --- | --- | --- | --- | --- | --- |']
    for item in rows:
        values = []
        for pool in ('blitz', 'rapid', 'classical'):
            perf = item['perfs'].get(pool, {})
            values.append(str(perf.get('rating', '—')) + ('?' if perf.get('prov') else '') + f" ({perf.get('games', 0)} games)")
        text.append(f"| {item['timestamp']} | {(item['build']['sha256'] or 'unknown')[:12]} | "
                    f"{(item['build'].get('config_sha256') or 'unknown')[:12]} | {item['counts']['rated']} | " + ' | '.join(values) + ' |')
    (output / 'ratings.md').write_text('\n'.join(text) + '\n', encoding='utf-8')


def collect(username, manifest_path, output, expected_hash=None, expected_config=None):
    manifest = json.loads(manifest_path.read_text(encoding='utf-8'))
    if expected_hash is not None and manifest.get('sha256') != expected_hash:
        raise ValueError('Manifest changed during this session; refusing to relabel the running engine')
    if expected_config is not None and manifest.get('config_sha256') != expected_config:
        raise ValueError('Configuration manifest changed during this session')
    row = snapshot(fetch_user(username), manifest)
    save_snapshot(row, output)
    blitz = row['perfs'].get('blitz', {})
    print(f"Rating snapshot: {username}, blitz {blitz.get('rating', '?')}, {row['counts']['rated']} rated games", flush=True)
    return row


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--username', required=True)
    parser.add_argument('--manifest', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--interval', type=int, default=900, help='Seconds between snapshots while running bridge')
    parser.add_argument('--run', nargs=argparse.REMAINDER, help='Launch bridge and collect until it exits')
    args = parser.parse_args()
    if args.interval < 60:
        parser.error('Minimum interval is 60 seconds; default is 15 minutes')
    manifest = json.loads(args.manifest.read_text(encoding='utf-8'))
    def poll():
        try:
            collect(args.username, args.manifest, args.output, manifest['sha256'], manifest.get('config_sha256'))
        except Exception as error:
            if not args.run:
                raise
            print(f'Rating snapshot unavailable: {type(error).__name__}; bridge operation continues.', flush=True)
    poll()
    if args.run:
        done = threading.Event()
        def monitor():
            while not done.wait(args.interval):
                poll()
        worker = threading.Thread(target=monitor, daemon=True)
        child = subprocess.Popen(args.run)
        worker.start()
        try:
            while True:
                try:
                    code = child.wait()
                    break
                except KeyboardInterrupt:
                    print('Waiting for bridge shutdown; current games may still be finishing.', flush=True)
        finally:
            done.set()
            worker.join(timeout=25)
            poll()
        raise SystemExit(code)


if __name__ == '__main__':
    main()
