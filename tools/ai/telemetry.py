"""PGN recording and summaries. No network access or credentials required."""
import argparse
from collections import Counter
import json
from pathlib import Path
import chess
import chess.pgn


def record_move(node, move, info, elapsed, clock=None):
    child = node.add_variation(move)
    if info.get('score') is not None:
        child.set_eval(info['score'], info.get('depth'))
    if clock is not None:
        child.set_clock(max(0, clock))
    child.comment += f" elapsed={elapsed:.6f}s nodes={info.get('nodes', 0)}"
    return child


def read_games(paths):
    for path in paths:
        with Path(path).open(encoding='utf-8-sig') as stream:
            while (game := chess.pgn.read_game(stream)) is not None:
                if game.errors:
                    raise ValueError(f'Invalid PGN: {path}: {game.errors}')
                yield game


def summarize(paths, bot):
    results, terminations, opponents = Counter(), Counter(), Counter()
    games = plies = annotations = 0
    for game in read_games(paths):
        if bot not in (game.headers.get('White'), game.headers.get('Black')):
            continue
        games += 1
        white = game.headers.get('White') == bot
        opponents[game.headers.get('Black' if white else 'White', '?')] += 1
        result = game.headers.get('Result', '*')
        outcome = 'unfinished' if result == '*' else 'draw' if result == '1/2-1/2' else (
            'win' if (result == '1-0') == white else 'loss')
        results[outcome] += 1
        terminations[game.headers.get('Termination', 'unspecified')] += 1
        for node in game.mainline():
            plies += 1
            annotations += node.eval() is not None
    completed = results['win'] + results['draw'] + results['loss']
    return dict(bot=bot, games=games, results=dict(results), terminations=dict(terminations),
                opponents=dict(opponents), plies=plies, evaluated_plies=annotations,
                score_fraction=(results['win'] + results['draw'] / 2) / completed if completed else None,
                note='Results describe this opponent pool/time control; no absolute Elo or learning claim.')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('pgn', nargs='+', help='PGN files or directories (searched recursively)')
    parser.add_argument('--bot', required=True, help='Exact bot username or local engine label')
    parser.add_argument('--output', required=True)
    args = parser.parse_args()
    paths = sorted({p for source in args.pgn for p in (
        Path(source).rglob('*.pgn') if Path(source).is_dir() else [Path(source)])})
    report = summarize(paths, args.bot)
    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, indent=2), encoding='utf-8')
    print(json.dumps(report, indent=2))


if __name__ == '__main__':
    main()
