"""Paired offline UCI matches with independent rules, PGNs, move telemetry and provenance."""
import argparse
from contextlib import ExitStack
from datetime import datetime, timezone
import hashlib
import json
import math
import os
from pathlib import Path
import random
import time
import chess
import chess.engine
import chess.pgn
from bridge_clock import adjusted_seconds
from telemetry import record_move

REPO = Path(__file__).resolve().parents[2]


class TelemetryProtocol(chess.engine.UciProtocol):
    """Keep every info string; python-chess's merged info retains only the last one."""
    def __init__(self):
        super().__init__()
        self.search_strings = []

    def line_received(self, line):
        if line.startswith('info string '):
            self.search_strings.append(line[len('info string '):])
        elif line.startswith('info depth '):
            self.search_strings.append('root_info ' + line[len('info '):])
        super().line_received(line)


def command(spec):
    return [os.path.expandvars(part.replace('{repo}', str(REPO))) for part in spec['command']]


def fingerprint(spec):
    cmd = command(spec)
    files = {part: hashlib.sha256(Path(part).read_bytes()).hexdigest() for part in cmd if Path(part).is_file()}
    return dict(command=cmd, files=files, options=spec.get('options', {}), clock_reserve=spec.get('clock_reserve', {}))


def score_result(result, candidate_white):
    if result == '*':
        return None
    if result == '1/2-1/2':
        return .5
    return float((result == '1-0') == candidate_white)


def elo(score):
    if score <= 0 or score >= 1:
        return None  # Infinity is not valid JSON and is not a finite rating estimate.
    return 400 * math.log10(score / (1 - score))


def statistics(rows):
    complete = [row for row in rows if row['score'] is not None]
    pairs = {}
    for row in complete:
        pairs.setdefault(row['pair'], []).append(row['score'])
    paired = [sum(values) / 2 for values in pairs.values() if len(values) == 2]
    mean = sum(row['score'] for row in complete) / len(complete) if complete else None
    paired_mean = sum(paired) / len(paired) if paired else None
    interval = None
    if len(paired) >= 2:
        rng = random.Random(20261206)
        samples = sorted(sum(rng.choices(paired, k=len(paired))) / len(paired) for _ in range(4000))
        interval = [samples[100], samples[3899]]
    return dict(completed_games=len(complete), unfinished_games=len(rows) - len(complete), complete_pairs=len(paired),
                wins=sum(row['score'] == 1 for row in complete), draws=sum(row['score'] == .5 for row in complete),
                losses=sum(row['score'] == 0 for row in complete), score_fraction=paired_mean,
                raw_completed_score_fraction=mean, unpaired_completed_games=len(complete) - 2 * len(paired),
                relative_elo=elo(paired_mean) if len(paired) >= 2 else None,
                paired_bootstrap_95_score_interval=interval,
                paired_bootstrap_95_elo_interval=[elo(x) for x in interval] if interval else None,
                warning='Exploratory paired bootstrap; tiny/homogeneous samples understate uncertainty. '
                        'Null Elo at score 0/1 means unbounded. Not absolute Elo, SPRT or proof of improvement.')


def played_outcome(board):
    outcome = board.outcome(claim_draw=False)
    if outcome:
        return outcome
    # Claim completed positions uniformly; never force an optional claim based on an unchosen future move.
    if board.is_fifty_moves():
        return chess.Outcome(chess.Termination.FIFTY_MOVES, None)
    if board.is_repetition(3):
        return chess.Outcome(chess.Termination.THREEFOLD_REPETITION, None)
    return None


def clock_limit(clocks, side, settings, setup_seconds=0):
    reported = list(clocks)
    if 'move_overhead_seconds' in settings:
        overhead = settings['move_overhead_seconds']
        if not math.isfinite(overhead) or overhead < 0 or not math.isfinite(setup_seconds) or setup_seconds < 0:
            raise ValueError('Clock overhead/setup must be finite and nonnegative')
        # Mirror lichess-bot: reduce only the moving side, retaining a 1ms UCI floor.
        reported[side] = adjusted_seconds(reported[side], overhead, setup_seconds, settings.get('overhead_clock_fraction'))
    limit = chess.engine.Limit(white_clock=reported[0], black_clock=reported[1],
                              white_inc=settings['increment_seconds'], black_inc=settings['increment_seconds'])
    if 'movetime_seconds' in settings:
        limit.time = settings['movetime_seconds']
    if 'nodes' in settings:
        limit.nodes = settings['nodes']
    return limit


def reserve_settings(settings, spec):
    override = spec.get('clock_reserve', {})
    if set(override) - {'move_overhead_seconds', 'overhead_clock_fraction'}:
        raise ValueError('Engine clock override may change reserve only, not time control or search limits')
    return dict(settings, **override)


def play_game(engines, specs, opening, candidate_white, settings, pair, number):
    board = chess.Board(opening.get('fen', chess.STARTING_FEN))
    for move in opening.get('moves', []):
        board.push_uci(move)
    game = chess.pgn.Game.from_board(board)
    game.headers.update(Event='ScorpionChess controlled match', Site='offline',
        Date=datetime.now(timezone.utc).strftime('%Y.%m.%d'), Round=str(number),
        White=specs[0 if candidate_white else 1]['name'], Black=specs[1 if candidate_white else 0]['name'],
        Opening=opening['name'], Pair=str(pair), TimeControl=f"{settings['initial_seconds']}+{settings['increment_seconds']}")
    node, moves = game.end(), []
    clocks = [float(settings['initial_seconds'])] * 2
    reason, result = 'maximum plies (unfinished)', '*'
    game_id = object()  # python-chess sends ucinewgame when this identity changes.
    for ply in range(settings.get('max_plies', 240)):
        started = time.monotonic()
        outcome = played_outcome(board)
        if outcome:
            reason, result = outcome.termination.name.lower(), outcome.result()
            break
        engine_index = 0 if board.turn == candidate_white else 1
        side = 0 if board.turn else 1
        clock_before = clocks[side]
        error = None
        protocol = getattr(engines[engine_index], 'protocol', None)
        if isinstance(protocol, TelemetryProtocol):
            protocol.search_strings.clear()
        clock_settings = reserve_settings(settings, specs[engine_index])
        setup = time.monotonic() - started if 'move_overhead_seconds' in clock_settings else 0
        limit = clock_limit(clocks, side, clock_settings, setup)
        reported_clocks = [limit.white_clock, limit.black_clock]
        answer = None
        try:
            answer = engines[engine_index].play(board, limit, game=game_id, info=chess.engine.INFO_ALL)
            if answer.move not in board.legal_moves:
                error = 'illegal or missing move'
        except (chess.engine.EngineError, TimeoutError, OSError) as failure:
            error = f'engine failure: {type(failure).__name__}'
        elapsed = time.monotonic() - started
        clocks[side] -= elapsed
        if clocks[side] < 0 or error:
            reason = 'time forfeit' if clocks[side] < 0 else error
            # FIDE timeout cannot win if the opponent has insufficient mating material.
            result = '1/2-1/2' if board.has_insufficient_material(not board.turn) else ('0-1' if board.turn else '1-0')
            failure = dict(ply=board.ply(), engine=specs[engine_index]['name'], fen=board.fen(),
                           elapsed_seconds=elapsed, clock_seconds=clocks[side], error=error,
                           clock_seconds_before=clock_before, uci_clock_seconds=reported_clocks, setup_seconds=setup,
                           depth=answer.info.get('depth') if answer else None, nodes=answer.info.get('nodes') if answer else None,
                           strings=list(protocol.search_strings) if isinstance(protocol, TelemetryProtocol) else [])
            break
        clocks[side] += settings['increment_seconds']
        info = answer.info
        score = info.get('score')
        moves.append(dict(ply=board.ply(), engine=specs[engine_index]['name'], fen=board.fen(), move=answer.move.uci(),
                          elapsed_seconds=elapsed, clock_seconds=clocks[side], depth=info.get('depth'),
                          clock_seconds_before=clock_before, uci_clock_seconds=reported_clocks, setup_seconds=setup,
                          nodes=info.get('nodes'), white_cp=score.white().score() if score else None,
                          white_mate=score.white().mate() if score else None,
                          pv=[move.uci() for move in info.get('pv', [])], string=info.get('string'),
                          strings=list(protocol.search_strings) if isinstance(protocol, TelemetryProtocol) else []))
        node = record_move(node, answer.move, info, elapsed, clocks[side])
        board.push(answer.move)
    else:
        if (outcome := played_outcome(board)):
            reason, result = outcome.termination.name.lower(), outcome.result()
    game.headers.update(Result=result, Termination=reason)
    row = dict(game=number, pair=pair, opening=opening['name'], candidate_white=candidate_white,
               result=result, termination=reason, score=score_result(result, candidate_white), plies=len(moves), moves=moves)
    if reason == 'time forfeit' or reason.startswith('engine failure:') or reason == 'illegal or missing move':
        row['failed_attempt'] = failure
    return game, row


def run(config, output):
    if output.exists():
        raise ValueError('Output directory already exists; choose a new name to preserve evidence')
    output.mkdir(parents=True)
    specs = [config['candidate'], config['reference']]
    settings = config['settings']
    if settings['initial_seconds'] <= 0 or settings['increment_seconds'] < 0 or settings.get('max_plies', 240) < 1:
        raise ValueError('Invalid clocks/ply cap')
    clock_limit([settings['initial_seconds']] * 2, 0, settings)
    manifest = dict(config=config, engines=[fingerprint(spec) for spec in specs],
                    timestamp=datetime.now(timezone.utc).isoformat(), python_chess=chess.__version__,
                    policy='Paired colours; independent rules; configured active-side overhead plus measured setup '
                           'subtracted from UCI clock only; full wall time debited from real clock; '
                           'completed threefold/50-move positions claimed uniformly; '
                           'optional intended-move claims never forced; maximum plies unfinished.')
    (output / 'manifest.json').write_text(json.dumps(manifest, indent=2), encoding='utf-8')
    rows = []
    with (output / 'games.pgn').open('w', encoding='utf-8') as pgn, (output / 'games.jsonl').open('w', encoding='utf-8') as data:
        for pair, opening in enumerate(config['openings']):
            for candidate_white in (True, False):
                # Fresh engines each game avoid retained state and recover after a crash.
                with ExitStack() as stack:
                    engines = []
                    for spec in specs:
                        engine = stack.enter_context(chess.engine.SimpleEngine.popen(TelemetryProtocol, command(spec), timeout=settings.get('engine_timeout_seconds', 15)))
                        engine.configure(spec.get('options', {}))
                        engines.append(engine)
                    game, row = play_game(engines, specs, opening, candidate_white, settings, pair, len(rows) + 1)
                pgn.write(str(game) + '\n\n'); pgn.flush()
                data.write(json.dumps(row) + '\n'); data.flush()
                rows.append(row)
                report = statistics(rows)
                (output / 'summary.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
                print(f"Game {row['game']}: {row['result']} {row['termination']}; W/D/L={report['wins']}/{report['draws']}/{report['losses']}", flush=True)
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--config', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    print(json.dumps(run(json.loads(args.config.read_text(encoding='utf-8')), args.output), indent=2))


if __name__ == '__main__':
    main()
