package engine.ai.evaluation;

import engine.board.Board;

public interface BoardEvaluator {
    
    int evaluate(Board board, int depth);

    
}
