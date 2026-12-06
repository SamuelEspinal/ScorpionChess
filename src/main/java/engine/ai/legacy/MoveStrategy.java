package engine.ai.legacy;

import engine.board.Board;
import engine.board.Move;

public interface MoveStrategy {

    long getNumBoardsEvaluated();
    
    Move execute(Board board);
}
