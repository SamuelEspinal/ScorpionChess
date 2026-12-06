"""Offline integration against the installed bridge; dummy token, no Lichess calls."""
import argparse
import os
from pathlib import Path
import sys
import chess
import chess.engine
import chess.pgn
from telemetry import record_move


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--bridge', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    bridge = args.bridge.resolve()
    sys.path.insert(0, str(bridge))
    os.environ['LICHESS_BOT_TOKEN'] = 'offline-validation-placeholder'
    from lib.config import load_config
    from lib.engine_wrapper import create_engine
    config = load_config(str(bridge / 'scorpion.yml'))
    games = []
    replay = chess.Board()
    for move in ['e2e4', 'e7e5', 'g1f3', 'b8c6']:
        replay.push_uci(move)
    for restart in range(2):
        with create_engine(config) as wrapper:
            engine = wrapper.engine
            if 'OwnBook' in engine.options:
                engine.configure({'OwnBook': True, 'BookVariety': False})
                book = engine.play(chess.Board(), chess.engine.Limit(depth=1), info=chess.engine.INFO_ALL, game=object())
                assert book.move.uci() == 'e2e4'
                assert 'score' not in book.info, 'Book moves must not invent CP scores'
                engine.configure({'OwnBook': False})
            engine.ping()
            result = engine.play(replay, chess.engine.Limit(white_clock=30, black_clock=30, white_inc=.1, black_inc=.1),
                                 info=chess.engine.INFO_ALL, game=object())
            assert result.move in replay.legal_moves
            with engine.analysis(replay, chess.engine.Limit()) as analysis:
                next(analysis)
                analysis.stop()
                assert analysis.wait().move in replay.legal_moves
            engine.ping()
            for fen in ['k7/8/1QK5/8/8/8/8/8 w - - 0 1', '8/8/8/8/8/1qk5/8/K7 b - - 0 1']:
                board = chess.Board(fen)
                game = chess.pgn.Game.from_board(board)
                game.headers.update(Event='Offline bridge lifecycle', White='ScorpionChess', Black='ScorpionChess')
                result = engine.play(board, chess.engine.Limit(depth=2), info=chess.engine.INFO_ALL, game=object())
                assert result.move in board.legal_moves
                record_move(game, result.move, result.info, 0)
                board.push(result.move)
                assert board.is_checkmate(), 'Mate-in-one fixture must finish the game'
                game.headers.update(Result=board.result(), Termination='checkmate')
                games.append(game)
            print(f'Restart {restart + 1}: replay, clocks, readiness/stop and complete games PASS', flush=True)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text('\n\n'.join(map(str, games)) + '\n', encoding='utf-8')
    print(f'Offline lifecycle PASS; recorded {len(games)} completed fixture games. No rating claim.')


if __name__ == '__main__':
    main()
