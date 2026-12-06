"""Rank played moves using a fixed UCI reference. Estimates, not objective blunder labels."""
import argparse
from contextlib import ExitStack
import json
from pathlib import Path
import chess
import chess.engine
from match import command, fingerprint
from telemetry import read_games


def review_move(engine, board, played, limit):
    side = board.turn
    before = engine.analyse(board, limit)
    child = board.copy(stack=True)
    child.push(played)
    after = engine.analyse(child, limit)
    first = before['score'].pov(side) if 'score' in before else None
    second = after['score'].pov(side) if 'score' in after else None
    # Preserve mate distances separately; never rank a mate sentinel as centipawn loss.
    cp_before, cp_after = first.score() if first is not None else None, second.score() if second is not None else None
    return dict(fen=board.fen(), ply=board.ply(), played=played.uci(),
                suggested=[move.uci() for move in before.get('pv', [])],
                before_cp=cp_before, after_cp=cp_after,
                before_mate=first.mate() if first is not None else None, after_mate=second.mate() if second is not None else None,
                unscored=first is None or second is None,
                estimated_cp_loss=max(0, cp_before - cp_after) if cp_before is not None and cp_after is not None else None,
                depth_before=before.get('depth'), depth_after=after.get('depth'))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('pgn', nargs='+', type=Path)
    parser.add_argument('--bot', required=True)
    parser.add_argument('--config', required=True, type=Path, help='Match JSON; uses its reference engine')
    parser.add_argument('--seconds', type=float, default=.5)
    parser.add_argument('--max-positions', type=int, default=100)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    if args.seconds <= 0 or args.max_positions < 1:
        parser.error('Positive analysis time and position count required')
    if args.output.exists():
        parser.error('Choose a new output file to preserve earlier evidence')
    spec = json.loads(args.config.read_text(encoding='utf-8'))['reference']
    rows = []
    with ExitStack() as stack:
        engine = stack.enter_context(chess.engine.SimpleEngine.popen_uci(command(spec), timeout=15))
        options = dict(spec.get('options', {}))
        if 'OwnBook' in engine.options:
            options['OwnBook'] = False
        engine.configure(options)
        for index, game in enumerate(read_games(args.pgn)):
            white, black = game.headers.get('White'), game.headers.get('Black')
            if args.bot not in (white, black):
                continue
            board = game.board()
            for played in game.mainline_moves():
                if (board.turn and white == args.bot) or (not board.turn and black == args.bot):
                    row = review_move(engine, board, played, chess.engine.Limit(time=args.seconds))
                    row.update(game=index + 1, result=game.headers.get('Result'), site=game.headers.get('Site'))
                    rows.append(row)
                board.push(played)
                if len(rows) >= args.max_positions:
                    break
            if len(rows) >= args.max_positions:
                break
    report = dict(reference=fingerprint(spec), seconds_per_position=args.seconds,
                  options_used=options, bot=args.bot, positions=len(rows),
                  note='Prefix sample, not an unbiased corpus. Finite-reference regret estimates; '
                       'mate rows remain separate and no weight changes are automatic.',
                  moves=sorted(rows, key=lambda row: row['estimated_cp_loss'] or 0, reverse=True))
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, indent=2), encoding='utf-8')
    print(f'Reviewed {len(rows)} positions; report: {args.output}')


if __name__ == '__main__':
    main()
