package engine;

import engine.Player.BlackPlayer;
import engine.Player.Player;
import engine.Player.WhitePlayer;
import engine.board.BoardUtils;
import engine.config.EvaluationConfig;

public enum Alliance {

    WHITE() {

        @Override
        public boolean isWhite() {
            return true;
        }

        @Override
        public boolean isBlack() {
            return false;
        }

        @Override
        public int getDirection() {
            return UP_DIRECTION;
        }

        @Override
        public int getOppositeDirection() {
            return DOWN_DIRECTION;
        }

        @Override
        public boolean isPawnPromotionSquare(final int position) {
            return BoardUtils.INSTANCE.FIRST_ROW.get(position);
        }

        @Override
        public Player choosePlayerByAlliance(final WhitePlayer whitePlayer,
                                             final BlackPlayer blackPlayer) {
            return whitePlayer;
        }

        @Override
        public String toString() {
            return "White";
        }

        @Override
        public int pawnBonus(final int position) {
            return EvaluationConfig.pawnSquare(true, position);
        }

        @Override
        public int knightBonus(final int position) {
            return EvaluationConfig.knightSquare(true, position);
        }

        @Override
        public int bishopBonus(final int position) {
            return EvaluationConfig.bishopSquare(true, position);
        }

        @Override
        public int rookBonus(final int position) {
            return EvaluationConfig.rookSquare(true, position);
        }

        @Override
        public int queenBonus(final int position) {
            return EvaluationConfig.queenSquare(true, position);
        }

        @Override
        public int kingBonus(final int position) {
            return EvaluationConfig.kingEndgameSquare(true, position);
        }

    },
    BLACK() {

        @Override
        public boolean isWhite() {
            return false;
        }

        @Override
        public boolean isBlack() {
            return true;
        }

        @Override
        public int getDirection() {
            return DOWN_DIRECTION;
        }

        @Override
        public int getOppositeDirection() {
            return UP_DIRECTION;
        }

        @Override
        public boolean isPawnPromotionSquare(final int position) {
            return BoardUtils.INSTANCE.EIGHTH_ROW.get(position);
        }

        @Override
        public Player choosePlayerByAlliance(final WhitePlayer whitePlayer,
                                             final BlackPlayer blackPlayer) {
            return blackPlayer;
        }

        @Override
        public String toString() {
            return "Black";
        }

        @Override
        public int pawnBonus(final int position) {
            return EvaluationConfig.pawnSquare(false, position);
        }

        @Override
        public int knightBonus(final int position) {
            return EvaluationConfig.knightSquare(false, position);
        }

        @Override
        public int bishopBonus(final int position) {
            return EvaluationConfig.bishopSquare(false, position);
        }

        @Override
        public int rookBonus(final int position) {
            return EvaluationConfig.rookSquare(false, position);
        }

        @Override
        public int queenBonus(final int position) {
            return EvaluationConfig.queenSquare(false, position);
        }

        @Override
        public int kingBonus(final int position) {
            return EvaluationConfig.kingEndgameSquare(false, position);
        }
    };

    public abstract int getDirection();

    public abstract int getOppositeDirection();

    public abstract int pawnBonus(int position);

    public abstract int knightBonus(int position);

    public abstract int bishopBonus(int position);

    public abstract int rookBonus(int position);

    public abstract int queenBonus(int position);

    public abstract int kingBonus(int position);

    public abstract boolean isWhite();

    public abstract boolean isBlack();

    public abstract boolean isPawnPromotionSquare(int position);

    public abstract Player choosePlayerByAlliance(final WhitePlayer whitePlayer, final BlackPlayer blackPlayer);

    private static final int UP_DIRECTION = -1;

    private static final int DOWN_DIRECTION = 1;

}