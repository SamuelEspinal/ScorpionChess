package engine.ai.evaluation;

import engine.position.PositionView.Side;
import engine.position.PositionView;
import engine.board.Board;
import engine.board.GameResult;
import engine.pieces.Piece;
import engine.position.PositionView.Unit;
import static engine.pieces.Piece.PieceType.BISHOP;

import static engine.config.EvaluationConfig.General.*;
import static engine.config.EvaluationConfig.MATE_SCORE;

import com.google.common.annotations.VisibleForTesting;

public final class StandardBoardEvaluator
        implements BoardEvaluator {

    private static final StandardBoardEvaluator INSTANCE = new StandardBoardEvaluator();

    StandardBoardEvaluator() {
    }

    public static StandardBoardEvaluator get() {
        return INSTANCE;
    }

    @Override
    public int evaluate(final Board board, final int depth) {
        return evaluate(board, depth, GameResult.forBoard(board));
    }

    /** Search-only path: result must have just been computed for this active position. */
    public int evaluate(final PositionView board, final int depth, final GameResult result) {
        return evaluate(board, depth, result, null);
    }

    /** Supplied facts must match both pawn placements; phase, pieces, kings and terminal policy remain live. */
    public int evaluate(PositionView board, int depth, GameResult result, PawnStructureCache.Facts facts) {
        if (result.reason() == GameResult.Reason.CHECKMATE) {
            final int remainingDepth = Math.min(Math.max(depth, 0), 1_000);
            final int mateScore = MATE_SCORE + remainingDepth;

            return result.winner().isWhite() ? mateScore : -mateScore;
        }

        if (result.isDraw()) {
            return 0;
        }

        if (MatingConversionAnalyzer.applies(board.whitePlayer())) return MatingConversionAnalyzer.materialAndGuidance(board.whitePlayer());
        if (MatingConversionAnalyzer.applies(board.blackPlayer())) return -MatingConversionAnalyzer.materialAndGuidance(board.blackPlayer());
        int phase = KingPositionEvaluator.phase(board);
        return score(board.whitePlayer(), facts, phase) - score(board.blackPlayer(), facts, phase);
    }

    /** Engine units, from White's perspective. Raw terms remain visible even for terminal boards. */
    public record SideScore(int material, int positioning, int bishopPair, int mobility, int check,
                            int attacks, int pawns, int kingSafety, int pawnShield, int rookActivity, int passedPawns, int pawnKingDistance, int pawnPath, int pawnRace, int matingConversion) {
        public int total() {
            return material + positioning + bishopPair + mobility + check + attacks + pawns + kingSafety + pawnShield + rookActivity + passedPawns + pawnKingDistance + pawnPath + pawnRace + matingConversion;
        }

        SideScore withMatingConversion(int adjustment) {
            return new SideScore(material, positioning, bishopPair, mobility, check, attacks, pawns, kingSafety,
                    pawnShield, rookActivity, passedPawns, pawnKingDistance, pawnPath, pawnRace, adjustment);
        }
    }

    public record Breakdown(SideScore white, SideScore black, GameResult result, int score) {
        public int heuristicScore() { return white.total() - black.total(); }
    }

    public Breakdown breakdown(Board board, int depth) {
        return breakdown(board, depth, null);
    }

    Breakdown breakdown(Board board, int depth, PawnStructureCache.Facts facts) {
        return breakdown(board, depth, GameResult.forBoard(board), facts);
    }

    public Breakdown breakdown(PositionView board, int depth, GameResult result, PawnStructureCache.Facts facts) {
        int phase = KingPositionEvaluator.phase(board);
        SideScore white = sideScore(board.whitePlayer(), facts, phase), black = sideScore(board.blackPlayer(), facts, phase);
        int ordinary = white.total() - black.total();
        // Diagnostics retain ordinary components; one explicit correction shows how mate mode replaces their total.
        if (MatingConversionAnalyzer.applies(board.whitePlayer())) {
            white = white.withMatingConversion(MatingConversionAnalyzer.materialAndGuidance(board.whitePlayer()) - ordinary);
        } else if (MatingConversionAnalyzer.applies(board.blackPlayer())) {
            black = black.withMatingConversion(ordinary + MatingConversionAnalyzer.materialAndGuidance(board.blackPlayer()));
        }
        return new Breakdown(white, black, result, evaluate(board, depth, result, facts));
    }

    private static SideScore sideScore(Side player, PawnStructureCache.Facts facts, int phase) {
        int material = 0, positioning = 0, bishopColors = 0;
        for (Unit piece : player.getActivePieces()) {
            material += piece.getPieceValue();
            positioning += positioning(piece, phase);
            bishopColors |= bishopColor(piece);
        }
        return new SideScore(material, positioning, bishopColors == 3 ? BISHOP_PAIR_BONUS : 0,
                mobility(player, phase), kingThreats(player), attacks(player),
                PawnStructureAnalyzer.get().pawnStructureScore(player, facts), kingSafety(player), PawnShieldAnalyzer.score(player), RookStructureAnalyzer.score(player),
                PassedPawnAnalyzer.score(player, facts, phase), KingPawnDistanceAnalyzer.score(player, facts, phase), PassedPawnPathAnalyzer.score(player, facts, phase), PawnRaceAnalyzer.score(player, phase), 0);
    }

    public String evaluationDetails(final Board board, final int depth) {
        Breakdown details = breakdown(board, depth);
        return "Scores use engine units; positive favors White.\n"
                + "Evaluation mode: " + (MatingConversionAnalyzer.applies(board.whitePlayer()) || MatingConversionAnalyzer.applies(board.blackPlayer())
                ? "bare-king mating conversion" : "general") + "\n"
                + "Material phase: " + KingPositionEvaluator.phase(board) + "/" + engine.config.EvaluationConfig.Phase.FULL + " (0 = endgame)\n"
                + formatSide("White", details.white()) + "\n" + formatSide("Black", details.black())
                + "\nRaw White - Black = " + details.heuristicScore()
                + "\nResult = " + details.result().reason()
                + "\nFinal Score = " + details.score();
    }

    private static String formatSide(String name, SideScore side) {
        return name + "\nMaterial: " + side.material() + "\nPositioning: " + side.positioning()
                + "\nBishop pair: " + side.bishopPair() + "\nMobility (king-safe N/B/R/Q; pawn filter "
                + (engine.config.EvaluationConfig.Mobility.EXCLUDE_ENEMY_PAWN_ATTACKS ? "on" : "off") + "): " + side.mobility()
                + "\nCheck: " + side.check() + "\nCapture threats (legal positive SEE, per victim): " + side.attacks()
                + "\nPawn structure: " + side.pawns()
                + "\nKing safety (material-scaled king-zone pressure): " + side.kingSafety()
                + "\nPawn shield (opponent-phase scaled): " + side.pawnShield()
                + "\nRook activity (files/seventh rank/connections): " + side.rookActivity()
                + "\nPassed pawns (support/phase/blockade adjusted): " + side.passedPawns()
                + "\nPasser king distance (endgame): " + side.pawnKingDistance()
                + "\nPasser path control (endgame): " + side.pawnPath() + "\nPawn-only promotion race: " + side.pawnRace()
                + "\nMating conversion (bare-king correction): " + side.matingConversion() + "\nTotal: " + side.total() + "\n";
    }
    @VisibleForTesting
    private static int score(final Side player,
                             PawnStructureCache.Facts facts, int phase) {

        //GamePhase gamePhase = determineGamePhase(player);

        return  mobility(player, phase) +
                kingThreats(player) +
                attacks(player) +
                pieceEvaluations(player, phase) +
                PawnStructureAnalyzer.get().pawnStructureScore(player, facts) +
                kingSafety(player) +
                PawnShieldAnalyzer.score(player) +
                RookStructureAnalyzer.score(player) +
                PassedPawnAnalyzer.score(player, facts, phase) +
                KingPawnDistanceAnalyzer.score(player, facts, phase) +
                PassedPawnPathAnalyzer.score(player, facts, phase) +
                PawnRaceAnalyzer.score(player, phase);

        /* switch (gamePhase) {
            case OPENING:
                score += pieceActivity(player);
                break;

            case MIDDLEGAME:
                //MID GAME NO BONUSES
                break;

            case ENDGAME:
                score += kingSafety(player);
                score += pawnStructure(player);
                score += pieceActivity(player) / 2;
                break;
            default:
                throw new IllegalStateException("Unknown game phase: " + gamePhase); 
        return score;*/
    }

    private static int attacks(final Side player) {
        return CaptureThreatAnalyzer.score(player);
    }

    private static int pieceEvaluations(final Side player, int phase) {
        int pieceValuationScore = 0;
        int bishopColors = 0;
        for (final Unit piece : player.getActivePieces()) {
            pieceValuationScore += piece.getPieceValue() + positioning(piece, phase);
            bishopColors |= bishopColor(piece);
        }
        return pieceValuationScore + (bishopColors == 3 ? BISHOP_PAIR_BONUS : 0);
    }

    private static int bishopColor(Unit piece) {
        if (piece.getPieceType() != BISHOP) return 0;
        int square = piece.getPiecePosition();
        return 1 << ((square / 8 + square % 8) & 1);
    }

    private static int positioning(Unit piece, int phase) {
        return piece.getPieceType() == Piece.PieceType.KING ? KingPositionEvaluator.bonus(piece, phase) : piece.locationBonus();
    }

    private static int mobility(final Side player, int phase) {
        return MobilityAnalyzer.score(player, phase);
    }

    private static int kingThreats(final Side player) {
        return check(player);
    }

    private static int check(final Side player) {
        return player.getOpponent().isInCheck() ? CHECK_BONUS : 0;
    }

    private static int kingSafety(final Side player) {
        return KingSafetyAnalyzer.get().kingSafetyScore(player);
    }

    /* private static int pieceActivity(final Player player) {
        int activityScore = 0;
        for (final Piece piece : player.getActivePieces()) {
            activityScore += evaluatePieceCentralizationBonus(piece.getPiecePosition());
        }
        return activityScore;
    }

    private static int evaluatePieceCentralizationBonus(final int position) {
        int bonus = 0;
    
        int[][] centerProximityBonus = {
            {1, 2, 3, 4, 4, 3, 2, 1}, // Row 1 (a1-h1)
            {2, 3, 4, 6, 6, 4, 3, 2}, // Row 2 (a2-h2)
            {3, 4, 6, 8, 8, 6, 4, 3}, // Row 3 (a3-h3)
            {4, 6, 8,10,10, 8, 6, 4}, // Row 4 (a4-h4)
            {4, 6, 8,10,10, 8, 6, 4}, // Row 5 (a5-h5)
            {3, 4, 6, 8, 8, 6, 4, 3}, // Row 6 (a6-h6)
            {2, 3, 4, 6, 6, 4, 3, 2}, // Row 7 (a7-h7)
            {1, 2, 3, 4, 4, 3, 2, 1}  // Row 8 (a8-h8)
        };
    
        int row = position / 8;
        int col = position % 8;
    
        bonus += centerProximityBonus[row][col];
    
        return bonus;
    }

    private static int pieceCoordination(final Player player, final Board board) {
        int coordinationScore = 0;
        
        //MOVED TO ROOK STRUCTURE ANALYZER
        //coordinationScore += connectedRooksBonus(player);
        
        coordinationScore += attackCoordinationBonus(player, board);
        
        return coordinationScore;
    }

    private static int attackCoordinationBonus(final Player player, final Board board) {
        int attackCoordination = 0;
        Map<Integer, Integer> squareAttackCount = new HashMap<>();
        
        for (final Piece piece : player.getActivePieces()) {
            for (final Move move : piece.calculateLegalMoves(board)) {
                if (move.isAttack()) { 
                    int destination = move.getDestinationCoordinate();
                    squareAttackCount.put(destination, squareAttackCount.getOrDefault(destination, 0) + 1);
                }
            }
        }
        for (int attacksOnSquare : squareAttackCount.values()) {
            if (attacksOnSquare > 1) {
                attackCoordination += (attacksOnSquare - 1) * COORDINATED_ATTACK_MULTIPLIER;
            }
        }
        
        return attackCoordination;
    }

    private static int calculateMaterialBalance(final Player player) {
        int playerMaterial = getTotalMaterialValue(player);
        int opponentMaterial = getTotalMaterialValue(player.getOpponent());
        
        return playerMaterial - opponentMaterial;
    }

    private static int getTotalMaterialValue(final Player player) {
        int materialValue = 0;
        for (Piece piece : player.getActivePieces()) {
            materialValue += piece.getPieceType().getPieceValue();
        }
        return materialValue;
    }


    //KEEP THIS AS LAST METHOD
    private static GamePhase determineGamePhase(final Player player) {
        int totalPieces = player.getActivePieces().size() + player.getOpponent().getActivePieces().size();
    
        if (totalPieces > 24) {
            return GamePhase.OPENING;
        } else if (totalPieces > 16) {
            return GamePhase.MIDDLEGAME;
        } else {
            return GamePhase.ENDGAME;
        }
    }
    
    private enum GamePhase {
        OPENING,
        MIDDLEGAME,
        ENDGAME
    } */
}
    
