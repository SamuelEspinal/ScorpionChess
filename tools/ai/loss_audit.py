"""Freeze every completed loss and review every bot move with an identified Stockfish 18."""
import argparse
import hashlib
import json
from pathlib import Path
import chess
import chess.engine
from telemetry import read_games


def completed_losses(paths, bot):
    games, seen = [], set()
    files = [file for path in map(Path, paths) for file in (sorted(path.rglob('*.pgn')) if path.is_dir() else [path])]
    for game in read_games(files):
        if game.errors or bot not in (game.headers.get('White'), game.headers.get('Black')):
            continue
        white = game.headers.get('White') == bot
        if game.headers.get('Result') != ('0-1' if white else '1-0'):
            continue
        identity = game.headers.get('GameId') or game.headers.get('Site')
        if not identity or identity == '?':
            identity = hashlib.sha256(str(game).encode()).hexdigest()
        if identity in seen:
            continue
        seen.add(identity)
        games.append((identity, white, game))
    return games


def analyse_move(engine, board, played, nodes):
    scores = []
    for root_moves in (None, [played]):
        engine.configure({'Clear Hash': None})
        info = engine.analyse(board, chess.engine.Limit(nodes=nodes), root_moves=root_moves)
        score = info.get('score')
        point = score.pov(board.turn) if score is not None else None
        scores.append(dict(cp=point.score() if point is not None else None,
                           mate=point.mate() if point is not None else None,
                           depth=info.get('depth'), nodes=info.get('nodes'),
                           pv=[m.uci() for m in info.get('pv', [])]))
    best, actual = scores
    loss = max(0, best['cp'] - actual['cp']) if best['cp'] is not None and actual['cp'] is not None else None
    return dict(best=best, played=actual, cp_loss=loss)


def priority(row):
    result = row['screen']
    best, actual = result['best'], result['played']
    # Mate transitions are a separate category, never numerical centipawn losses.
    if best['cp'] is not None and best['cp'] > -300 and actual['mate'] is not None and actual['mate'] < 0:
        return 3, 0
    if best['mate'] is not None and best['mate'] > 0 and not (actual['mate'] is not None and actual['mate'] > 0):
        return 2, 0
    if best['cp'] is not None and best['cp'] > -500:
        return 1, result['cp_loss'] or 0
    return 0, result['cp_loss'] or 0


def candidates(rows, count):
    selected = sorted(rows, key=priority, reverse=True)[:count]
    # Include the first substantial deterioration, even if a later blunder is larger.
    first = next((row for row in rows if priority(row)[0] > 0 and (row['screen']['cp_loss'] or 0) >= 100), None)
    if first is not None and first not in selected:
        selected[-1:] = [first]
    return selected


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('pgn', nargs='+', type=Path)
    parser.add_argument('--bot', default='ScorpionChessBOT')
    parser.add_argument('--stockfish', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--screen-nodes', type=int, default=20000)
    parser.add_argument('--confirm-nodes', type=int, default=1000000)
    parser.add_argument('--cases-per-game', type=int, default=3)
    args = parser.parse_args()
    if min(args.screen_nodes, args.confirm_nodes, args.cases_per_game) < 1 or args.output.exists():
        parser.error('Positive limits and a new output directory required')
    games = completed_losses(args.pgn, args.bot)
    if not games:
        parser.error('No completed losses found')
    args.output.mkdir(parents=True)
    (args.output / 'pgn').mkdir()
    report = dict(bot=args.bot, reference_sha256=hashlib.sha256(args.stockfish.read_bytes()).hexdigest(),
                  screen_nodes=args.screen_nodes, confirm_nodes=args.confirm_nodes,
                  threads=1, hash_mb=64, games=[], confirmed=[])
    with chess.engine.SimpleEngine.popen_uci(str(args.stockfish.resolve()), timeout=60) as engine:
        if not engine.id.get('name', '').startswith('Stockfish 18'):
            raise ValueError('This audit requires Stockfish 18')
        report['reference'] = engine.id
        engine.configure({'Threads': 1, 'Hash': 64})
        for index, (identity, white, game) in enumerate(games):
            text = str(game)
            filename = f'{index:03d}.pgn'
            (args.output / 'pgn' / filename).write_text(text, encoding='utf-8')
            summary = dict(id=identity, file=filename, white=white, headers=dict(game.headers),
                           sha256=hashlib.sha256(text.encode()).hexdigest(), moves=[])
            board = game.board()
            for node in game.mainline():
                if board.turn == white:
                    row = dict(game=identity, ply=board.ply(), fen=board.fen(), played=node.move.uci(),
                               san=board.san(node.move), clock=node.clock(),
                               screen=analyse_move(engine, board, node.move, args.screen_nodes))
                    summary['moves'].append(row)
                board.push(node.move)
            report['games'].append(summary)
            (args.output / 'audit.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
            print(f'Screened {index + 1}/{len(games)} {identity}: {len(summary["moves"])} bot moves', flush=True)
        for index, game in enumerate(report['games']):
            # Restore the original history, including repetition and custom FEN roots.
            source = games[index][2]
            for row in candidates(game['moves'], args.cases_per_game):
                board = source.board()
                for move in list(source.mainline_moves())[:row['ply'] - board.ply()]:
                    board.push(move)
                if board.fen() != row['fen']:
                    raise ValueError('Confirmation history mismatch')
                row['confirmed'] = analyse_move(engine, board, chess.Move.from_uci(row['played']), args.confirm_nodes)
                report['confirmed'].append(row)
            (args.output / 'audit.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
            print(f'Confirmed {index + 1}/{len(games)} {game["id"]}', flush=True)
    print(f'Finished {len(games)} losses, {sum(len(g["moves"]) for g in report["games"])} bot moves.', flush=True)


if __name__ == '__main__':
    main()
