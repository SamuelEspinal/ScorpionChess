"""Review a frozen online export without using historical performance fixtures."""
import argparse
import hashlib
import io
import json
from pathlib import Path
import chess
import chess.engine
import chess.pgn


def exact(engine, board, nodes, move=None):
    value = None
    with engine.analysis(board, chess.engine.Limit(nodes=nodes), root_moves=[move] if move else None, game=object()) as analysis:
        for update in analysis:
            if 'depth' not in update or 'score' not in update or update.get('lowerbound') or update.get('upperbound'):
                continue
            score = update['score'].pov(board.turn)
            value = dict(depth=update['depth'], cp=score.score(), mate=score.mate(), nodes=update.get('nodes'),
                         pv=[m.uci() for m in update.get('pv', [])])
    return value


def compare(engine, board, move, nodes):
    best, played = exact(engine, board, nodes), exact(engine, board, nodes, move)
    loss = max(0, best['cp'] - played['cp']) if best and played and best['cp'] is not None and played['cp'] is not None else None
    return dict(best=best, played=played, cp_loss=loss)


def positions(games, bot):
    for game in games:
        parsed = chess.pgn.read_game(io.StringIO(game['pgn']))
        if parsed is None or parsed.errors:
            raise ValueError('Invalid source PGN')
        bot_white = game['players']['white'].get('user', {}).get('id', '').lower() == bot.lower()
        board, history = parsed.board(), []
        root = board.fen()
        clocks = game.get('clocks', [])
        for node in parsed.mainline():
            if board.turn == bot_white:
                ply = len(history)
                incoming = clocks[ply - 2] * 10 if ply >= 2 and ply - 2 < len(clocks) else game['clock']['initial'] * 1000
                row = dict(game=game['id'], ply=ply, fen=board.fen(), root_fen=root, history=list(history),
                           played=node.move.uci(), incoming_ms=incoming, first_move=ply < 2,
                           initial_seconds=game['clock']['initial'], increment_ms=game['clock']['increment'] * 1000,
                           legal_choices=board.legal_moves.count(), checked=board.is_check(),
                           split='holdout' if int(hashlib.sha256(game['id'].encode()).hexdigest(), 16) % 3 == 0 else 'development')
                yield row, board.copy(stack=True), node.move
            history.append(node.move.uci())
            board.push(node.move)


def priority(row):
    result = row.get('confirmed', row['screen'])
    best, played = result['best'], result['played']
    if not best or not played:
        return -1, 0
    mate_transition = played['mate'] is not None and played['mate'] < 0 and (best['mate'] is None or best['mate'] > 0)
    return int(mate_transition), result['cp_loss'] or 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--export', required=True, type=Path)
    parser.add_argument('--reference', required=True, type=Path)
    parser.add_argument('--output', required=True, type=Path)
    parser.add_argument('--bot', default='ScorpionChessBOT')
    parser.add_argument('--nodes', type=int, default=20000)
    parser.add_argument('--confirm-nodes', type=int, default=250000)
    args = parser.parse_args()
    if args.nodes < 1 or args.confirm_nodes < args.nodes:
        parser.error('Positive screen work and confirmation work at least as large are required')
    args.output.mkdir(parents=True, exist_ok=True)
    identity = dict(export_sha256=hashlib.sha256(args.export.read_bytes()).hexdigest(),
                    reference_sha256=hashlib.sha256(args.reference.read_bytes()).hexdigest(),
                    screen_nodes=args.nodes, confirm_nodes=args.confirm_nodes, bot=args.bot,
                    options=dict(Threads=1, Hash=32), scoring='Last completed exact root score; equal work best/forced; cp and mate separate.')
    manifest = args.output / 'manifest.json'
    if manifest.exists() and json.loads(manifest.read_text()) != identity:
        raise ValueError('Resume identity mismatch')
    manifest.write_text(json.dumps(identity, indent=2))
    games = [json.loads(s) for s in args.export.read_text().splitlines() if s.strip()]
    path = args.output / 'moves.jsonl'
    saved = [json.loads(s) for s in path.read_text().splitlines()] if path.exists() else []
    completed = {(r['game'], r['ply']): r for r in saved}
    rows = []
    with chess.engine.SimpleEngine.popen_uci(str(args.reference.resolve()), timeout=120) as engine:
        engine.configure(identity['options'])
        with path.open('a', encoding='utf-8') as output:
            for row, board, move in positions(games, args.bot):
                key = row['game'], row['ply']
                if key in completed:
                    row = completed[key]
                else:
                    row['screen'] = compare(engine, board, move, args.nodes)
                    output.write(json.dumps(row) + '\n'); output.flush()
                rows.append(row)
                if len(rows) % 100 == 0:
                    print('Reviewed', len(rows), flush=True)
        confirmations = args.output / 'confirmations.json'
        confirmed = json.loads(confirmations.read_text()) if confirmations.exists() else []
        seen = {(r['game'], r['ply']) for r in confirmed}
        for game in games:
            pool = [r for r in rows if r['game'] == game['id'] and r['legal_choices'] > 1]
            selected = sorted(pool, key=priority, reverse=True)[:2]
            first_errors = [r for r in pool if (r['screen']['cp_loss'] or 0) >= 150 and r['screen']['best']
                            and r['screen']['best']['cp'] is not None and r['screen']['best']['cp'] > -300]
            if first_errors: selected.append(min(first_errors, key=lambda r: r['ply']))
            for source in selected:
                if (source['game'], source['ply']) in seen:
                    continue
                row = dict(source)
                board = chess.Board(row['root_fen'])
                for move in row['history']:
                    board.push_uci(move)
                assert board.fen() == row['fen']
                row['confirmed'] = compare(engine, board, chess.Move.from_uci(row['played']), args.confirm_nodes)
                confirmed.append(row)
                seen.add((row['game'], row['ply']))
                confirmations.write_text(json.dumps(confirmed, indent=2))
            print('Confirmed', game['id'], flush=True)
    print('Finished', len(games), 'games,', len(rows), 'bot moves.', flush=True)


if __name__ == '__main__':
    main()
