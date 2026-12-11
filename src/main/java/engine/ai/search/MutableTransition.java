package engine.ai.search;

import engine.ai.search.MutablePosition.Node;
import engine.ai.search.MutablePosition.Step;
import engine.board.Move;

record MutableTransition(Node getFromBoard, Node getToBoard, Step getTransitionMove, Move.MoveStatus getMoveStatus) {}
