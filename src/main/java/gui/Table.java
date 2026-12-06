package gui;

import javax.swing.plaf.DimensionUIResource;

import static javax.swing.JFrame.setDefaultLookAndFeelDecorated;
import java.awt.Toolkit;
import java.awt.Dimension;

import application.GameSession;
import application.GameController;
import java.util.function.Consumer;
import engine.player.MoveTransition;
import engine.player.Player;
import engine.ai.book.ComputerPlayer;
import engine.ai.book.OpeningBook;
import engine.config.OpeningBookConfig;
import engine.ai.search.SearchLimits;
import engine.ai.search.SearchResult;
import engine.ai.evaluation.StandardBoardEvaluator;
import engine.board.*;
import engine.pieces.Piece;

import com.google.common.collect.Lists;

import javax.swing.*;

import java.awt.event.*;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.GridBagLayout;
import java.awt.GridLayout;

@SuppressWarnings("unused")
public class Table {
    //Settings
    private final JFrame gameFrame;
    private final GameHistoryPanel gameHistoryPanel;
    private final TakenPiecesPanel takenPiecesPanel;
    private final DebugPanel debugPanel;
    private final BoardPanel boardPanel;
    private final GameSetup gameSetup;
    private final GameSession session = new GameSession(Board.createStandardBoard());
    private Move computerMove;
    private Piece sourceTile;
    private Piece humanMovedPiece;
    private BoardDirection boardDirection;
    private final BoardPreferences preferences = new BoardPreferences();
    private final GameController controller;
    private final ComputerPlayer computer = new ComputerPlayer();
    private boolean useBookMoves = OpeningBookConfig.ENABLED;


    private static final Dimension OUTER_FRAME_DIMENSION = new DimensionUIResource(800, 800);
    private static final Dimension BOARD_PANEL_DIMENSION = new DimensionUIResource(800, 700);
    private static final Dimension TILE_PANEL_DIMENSION = new DimensionUIResource(20, 20);

    private static final Table INSTANCE = new Table();

    public Table() {
        //Create and set up the window
        this.gameFrame = new JFrame("Scorpion Chess");
        //Add menu bar
        final JMenuBar tableMenuBar = new JMenuBar();
        populateMenuBar(tableMenuBar);
        this.gameFrame.setJMenuBar(tableMenuBar);
        this.gameFrame.setLayout(new BorderLayout());

        //Create the chess board
        this.boardDirection = BoardDirection.NORMAL;
        this.gameHistoryPanel = new GameHistoryPanel();
        this.takenPiecesPanel = new TakenPiecesPanel();
        this.debugPanel = new DebugPanel();
        this.boardPanel = new BoardPanel();
        this.gameSetup = new GameSetup(this.gameFrame, true);
        this.controller = new GameController(session, this::startSearch, this::choosePromotion,
                new GameController.Listener() {
                    @Override
                    public void onStateChanged(Move move) {
                        clearSelection();
                        computerMove = move;
                        refreshPanels();
                    }

                    @Override
                    public void onGameOver(GameController.Outcome outcome, engine.Alliance side) {
                        JOptionPane.showMessageDialog(gameFrame,
                                outcome == GameController.Outcome.DRAW
                                        ? "Draw: " + session.getResult().reason().toString().replace('_', ' ')
                                        : outcome == GameController.Outcome.RECORDED_WIN
                                        ? "Game Over: " + session.getResult().winner() + " wins (recorded PGN result)."
                                        : "Game Over: " + side + " is in "
                                        + (outcome == GameController.Outcome.CHECKMATE ? "checkmate!" : "stalemate!"),
                                "Game Over", JOptionPane.INFORMATION_MESSAGE);
                    }

                    @Override
                    public void onSearchFailed(Throwable error) {
                        error.printStackTrace();
                        JOptionPane.showMessageDialog(gameFrame, "The computer could not complete its search.",
                                "Search Error", JOptionPane.ERROR_MESSAGE);
                    }
                });
        this.gameFrame.add(this.takenPiecesPanel, BorderLayout.WEST);
        this.gameFrame.add(this.boardPanel, BorderLayout.CENTER);
        this.gameFrame.add(this.gameHistoryPanel, BorderLayout.EAST);
        this.gameFrame.add(this.debugPanel, BorderLayout.SOUTH);
        setDefaultLookAndFeelDecorated(true);
        this.gameFrame.setSize(OUTER_FRAME_DIMENSION);
        this.gameFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        this.gameFrame.setResizable(false);
        this.gameFrame.setVisible(true);
    }

    public static Table get() {
        return INSTANCE;
    }

    private JFrame getGameFrame() {
        return this.gameFrame;
    }

    private DebugPanel getDebugPanel() {
        return this.debugPanel;
    }

    private Board getGameBoard() {
        return session.getBoard();
    }

    private List<Move> getMoves() {
        return session.getMoves();
    }

    private BoardPanel getBoardPanel() {
        return this.boardPanel;
    }

    private GameHistoryPanel getGameHistoryPanel() {
        return this.gameHistoryPanel;
    }

    private TakenPiecesPanel getTakenPiecesPanel() {
        return this.takenPiecesPanel;
    }

    public void show() {
        refreshPanels();
        controller.start();
    }

    private void refreshPanels() {
        final Board board = session.getBoard();
        final List<Move> moves = session.getMoves();
        gameHistoryPanel.redo(board, moves);
        takenPiecesPanel.redo(moves);
        boardPanel.drawBoard(board);
        debugPanel.redo();
    }

    private void populateMenuBar(final JMenuBar tableMenuBar) {
        tableMenuBar.add(createFileMenu());
        tableMenuBar.add(createPreferencesMenu());
        tableMenuBar.add(createOptionsMenu());
    }

    private static void center(final JFrame frame) {
        final Dimension dim = Toolkit.getDefaultToolkit().getScreenSize();
        final int w = frame.getSize().width;
        final int h = frame.getSize().height;
        final int x = (dim.width - w) / 2;
        final int y = (dim.height - h) / 2;
        frame.setLocation(x, y);
    }

    private JMenu createFileMenu() {
        final JMenu filesMenu = new JMenu("File");
        filesMenu.setMnemonic(KeyEvent.VK_F);

        final JMenuItem openPGN = new JMenuItem("Load PGN File", KeyEvent.VK_O);
        openPGN.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("PGN files", "pgn"));
            if (chooser.showOpenDialog(gameFrame) == JFileChooser.APPROVE_OPTION) {
                try {
                    controller.loadPgn(java.nio.file.Files.readString(chooser.getSelectedFile().toPath()));
                } catch (IOException | IllegalArgumentException error) {
                    showFileError("load PGN", error);
                }
            }
        });
        filesMenu.add(openPGN);

        final JMenuItem openFEN = new JMenuItem("Load FEN File", KeyEvent.VK_F);
        openFEN.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("FEN files", "fen"));
            if (chooser.showOpenDialog(gameFrame) == JFileChooser.APPROVE_OPTION) {
                try {
                    controller.loadFen(java.nio.file.Files.readString(chooser.getSelectedFile().toPath()));
                } catch (IOException | IllegalArgumentException error) {
                    showFileError("load FEN", error);
                }
            }
        });
        filesMenu.add(openFEN);

        final JMenuItem pasteFEN = new JMenuItem("Paste FEN");
        pasteFEN.addActionListener(e -> {
            String text = JOptionPane.showInputDialog(gameFrame, "Input FEN");
            if (text != null) {
                try { controller.loadFen(text); }
                catch (IllegalArgumentException error) { showFileError("load FEN", error); }
            }
        });
        filesMenu.add(pasteFEN);

        final JMenuItem saveToFEN = new JMenuItem("Export FEN", KeyEvent.VK_S);
        saveToFEN.addActionListener(e -> {
            File file = chooseSaveFile("fen");
            if (file != null) {
                try { pgn.FenUtilities.saveFENToFile(file, getGameBoard()); }
                catch (IOException error) { showFileError("save FEN", error); }
            }
        });
        filesMenu.add(saveToFEN);

        final JMenuItem saveToPGN = new JMenuItem("Save Game as PGN", KeyEvent.VK_S);
        saveToPGN.addActionListener(e -> {
            File file = chooseSaveFile("pgn");
            if (file != null) {
                try { pgn.PgnCodec.save(file, session.exportGame()); }
                catch (IOException | IllegalArgumentException error) { showFileError("save PGN", error); }
            }
        });
        filesMenu.add(saveToPGN);

        final JMenuItem exitMenuItem = new JMenuItem("Exit", KeyEvent.VK_X);
        exitMenuItem.addActionListener(e -> {
            Table.get().getGameFrame().dispose();
            System.exit(0);
        });
        filesMenu.add(exitMenuItem);

        return filesMenu;
    }

    private File chooseSaveFile(String extension) {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                extension.toUpperCase(Locale.ROOT) + " files", extension));
        if (chooser.showSaveDialog(gameFrame) != JFileChooser.APPROVE_OPTION) return null;
        File file = chooser.getSelectedFile();
        if (!file.getName().toLowerCase(Locale.ROOT).endsWith("." + extension)) {
            file = new File(file.getPath() + "." + extension);
        }
        if (file.exists() && JOptionPane.showConfirmDialog(gameFrame, "Replace " + file.getName() + "?",
                "Overwrite file", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return null;
        return file;
    }

    private void showFileError(String operation, Exception error) {
        JOptionPane.showMessageDialog(gameFrame, "Unable to " + operation + ": " + error.getMessage(),
                "File Error", JOptionPane.ERROR_MESSAGE);
    }

    private JMenu createOptionsMenu() {

        final JMenu optionsMenu = new JMenu("Options");
        optionsMenu.setMnemonic(KeyEvent.VK_O);

        final JMenuItem resetMenuItem = new JMenuItem("New Game", KeyEvent.VK_P);
        resetMenuItem.addActionListener(e -> resetGame());
        optionsMenu.add(resetMenuItem);

        JMenuItem claimDraw = new JMenuItem("Claim Draw");
        claimDraw.addActionListener(e -> {
            if (!controller.claimDraw()) {
                JOptionPane.showMessageDialog(gameFrame, "No draw can be claimed in the current position.");
            }
        });
        optionsMenu.add(claimDraw);

        final JMenuItem evaluateBoardMenuItem = new JMenuItem("Evaluate Board", KeyEvent.VK_E);
        evaluateBoardMenuItem.addActionListener(e -> showDetails("Board Evaluation",
                StandardBoardEvaluator.get().evaluationDetails(getGameBoard(), controller.getSettings().searchDepth())));
        optionsMenu.add(evaluateBoardMenuItem);

        final JMenuItem escapeAnalysis = new JMenuItem("Exchange Analysis (unavailable)");
        escapeAnalysis.setEnabled(false);
        escapeAnalysis.setToolTipText("Exchange analysis is not available yet.");
        optionsMenu.add(escapeAnalysis);

        final JMenuItem legalMovesMenuItem = new JMenuItem("Current State", KeyEvent.VK_L);
        legalMovesMenuItem.addActionListener(e -> {
            showDetails("Current State", "White pieces: " + getGameBoard().getWhitePieces()
                    + "\nBlack pieces: " + getGameBoard().getBlackPieces() + "\n"
                    + playerInfo(getGameBoard().currentPlayer()));
        });
        optionsMenu.add(legalMovesMenuItem);

        final JMenuItem undoMoveMenuItem = new JMenuItem("Undo last move", KeyEvent.VK_M);
        undoMoveMenuItem.addActionListener(e -> {
            if(Table.get().getMoves().size() > 0) {
                undoLastMove();
            }
        });
        optionsMenu.add(undoMoveMenuItem);

        final JMenuItem setupGameMenuItem = new JMenuItem("Setup Game", KeyEvent.VK_S);
        setupGameMenuItem.addActionListener(e -> {
            controller.suspend();
            clearSelection();
            boardPanel.drawBoard(getGameBoard());
            GameController.Settings choice = gameSetup.promptUser(controller.getSettings());
            if (choice == null) controller.start();
            else controller.configure(choice);
        });
        optionsMenu.add(setupGameMenuItem);
        optionsMenu.addMenuListener(new javax.swing.event.MenuListener() {
            @Override public void menuSelected(javax.swing.event.MenuEvent event) {
                undoMoveMenuItem.setEnabled(!getMoves().isEmpty());
                claimDraw.setEnabled(controller.canClaimDraw());
            }
            @Override public void menuDeselected(javax.swing.event.MenuEvent event) {}
            @Override public void menuCanceled(javax.swing.event.MenuEvent event) {}
        });

        return optionsMenu;
    }

    private JMenu createPreferencesMenu() {
        return new PreferencesMenu(preferences,
                (title, current) -> JColorChooser.showDialog(gameFrame, title, current),
                () -> boardPanel.drawBoard(getGameBoard()),
                () -> {
                    boardDirection = boardDirection.opposite();
                    boardPanel.drawBoard(getGameBoard());
                }, useBookMoves, this::setBookMoves);
    }

    private void setBookMoves(boolean enabled) {
        controller.suspend();
        useBookMoves = enabled;
        controller.start();
    }

    private void showDetails(String title, String text) {
        JTextArea details = new JTextArea(text, 24, 65);
        details.setEditable(false);
        details.setCaretPosition(0);
        JOptionPane.showMessageDialog(gameFrame, new JScrollPane(details), title, JOptionPane.INFORMATION_MESSAGE);
    }

    private static String playerInfo(final Player player) {
        List<Move> legal = player.getLegalMoves().stream()
                .filter(move -> player.makeMove(move).getMoveStatus().isDone()).toList();
        return "Player: " + player.getAlliance() + "\nLegal moves (" + legal.size() + "): " + legal
                + "\nIn check: " + player.isInCheck() + "\nCheckmate: " + player.isInCheckMate()
                + "\nCastled: " + player.isCastled() + "\n";
    }

    private void resetGame() {
        controller.reset(Board.createStandardBoard());
    }

    
    private void undoLastMove() {
        controller.undo();
    }

    private GameController.SearchJob startSearch(Board board, int depth, Consumer<Move> success, Consumer<Throwable> failure) {
        GameSession.Snapshot origin = session.snapshot();
        OpeningBook.Options options = OpeningBook.Options.configured(useBookMoves);
        SwingWorker<ComputerPlayer.Decision, Void> worker = new SwingWorker<>() {
            @Override
            protected ComputerPlayer.Decision doInBackground() {
                return computer.play(board, new SearchLimits(depth,
                        engine.config.SearchConfig.MAX_NODES_PER_MOVE, engine.config.SearchConfig.MAX_MILLIS_PER_MOVE), options);
            }

            @Override
            protected void done() {
                if (isCancelled() || !session.isCurrent(origin)) return;
                try {
                    ComputerPlayer.Decision decision = get();
                    success.accept(decision.move());
                    if (decision.fromBook()) {
                        debugPanel.update("AI opening book: " + decision.opening() + " | move: " + decision.move());
                        return;
                    }
                    SearchResult result = decision.search();
                    debugPanel.update("AI completed depth: " + result.completedDepth()
                            + " | nodes: " + result.nodes() + " | time: " + result.elapsedMillis() + " ms"
                            + " | stop: " + result.stopReason()
                            + " | cache hits/cutoffs: " + result.cacheHits() + "/" + result.cacheCutoffs()
                            + (result.score() == null ? " | legal fallback" : " | White score: " + result.score())
                            + (decision.bookUnavailable() ? " | opening book unavailable" : ""));
                } catch (java.util.concurrent.CancellationException ignored) {
                    // A cancelled job has no result to deliver.
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    failure.accept(error);
                } catch (java.util.concurrent.ExecutionException error) {
                    failure.accept(error.getCause());
                }
            }
        };
        worker.execute();
        return () -> worker.cancel(true);
    }

    private void clearSelection() {
        sourceTile = null;
        humanMovedPiece = null;
    }

    private Piece.PieceType choosePromotion(engine.Alliance side) {
        String[] options = {"Queen", "Rook", "Bishop", "Knight"};
        int selection = JOptionPane.showOptionDialog(gameFrame, "Promote pawn to:", "Pawn Promotion",
                JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
        return switch (selection) {
            case 0 -> Piece.PieceType.QUEEN;
            case 1 -> Piece.PieceType.ROOK;
            case 2 -> Piece.PieceType.BISHOP;
            case 3 -> Piece.PieceType.KNIGHT;
            default -> null;
        };
    }

    private class BoardPanel extends JPanel {

        final List<TilePanel> boardTiles;
        private Set<Integer> highlightedSquares = Set.of();

        BoardPanel() {
            super(new GridLayout(8,8));
            this.boardTiles = new ArrayList<>();
            for (int i = 0; i < BoardUtils.NUM_TILES; i++) {
                final TilePanel tilePanel = new TilePanel(this, i);
                this.boardTiles.add(tilePanel);
                add(tilePanel);
            }
            setPreferredSize(BOARD_PANEL_DIMENSION);
            setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
            setBackground(Color.decode("#8B4726"));
            validate();
        }

        void drawBoard(final Board board) {
            highlightedSquares = preferences.highlights() && humanMovedPiece != null
                    ? controller.legalDestinations(humanMovedPiece.getPiecePosition()) : Set.of();
            removeAll();
            for (final TilePanel boardTile : boardDirection.traverse(boardTiles)) {
                boardTile.drawTile(board);
                add(boardTile);
            }
            validate();
            repaint();
        }

    }

    public enum BoardDirection {
        NORMAL {
            @Override
            List<TilePanel> traverse(final List<TilePanel> boardTiles) {
                return boardTiles;
            }

            @Override
            BoardDirection opposite() {
                return FLIPPED;
            }
        },
        FLIPPED {
            @Override
            List<TilePanel> traverse(final List<TilePanel> boardTiles) {
                return Lists.reverse(boardTiles);
            }
            @Override
            BoardDirection opposite() {
                return NORMAL;
            }
        };

        abstract List<TilePanel> traverse(final List<TilePanel> boardTiles);
        abstract BoardDirection opposite();
    }

      private class TilePanel extends JPanel {

        private final int tileId;
        private boolean legalDestination;
        private boolean occupied;

        TilePanel(final BoardPanel boardPanel,
                  final int tileId) {
            super(new GridBagLayout());
            this.tileId = tileId;
            setPreferredSize(TILE_PANEL_DIMENSION);
            assignTileColor();
            assignTilePieceIcon(getGameBoard());
            highlightTileBorder(getGameBoard());
            addMouseListener(new MouseListener() {
                @Override
                public void mouseClicked(final MouseEvent event) {

                    if (!controller.isHumanTurn()) {
                        return;
                    }

                    if (isRightMouseButton(event)) {
                        sourceTile = null;
                        humanMovedPiece = null;
                    } else if (isleftMouseButton(event)) {
                        if (sourceTile == null) {
                            sourceTile = getGameBoard().getPiece(tileId);
                            humanMovedPiece = sourceTile;
                            if (humanMovedPiece == null || humanMovedPiece.getPieceAlliance()
                                    != getGameBoard().currentPlayer().getAlliance()) {
                                clearSelection();
                            }
                        } else {
                            final MoveTransition transition = controller.playHumanMove(
                                    sourceTile.getPiecePosition(), tileId);
                            if (transition.getMoveStatus().isDone()) return;
                            sourceTile = null;
                            humanMovedPiece = null;
                        }
                    }
                    refreshPanels();

                }

                @Override
                public void mouseExited(final MouseEvent e) {
                }

                @Override
                public void mouseEntered(final MouseEvent e) {
                }

                @Override
                public void mouseReleased(final MouseEvent e) {
                }

                @Override
                public void mousePressed(final MouseEvent e) {
                }

                private boolean isRightMouseButton(MouseEvent e) {
                    return SwingUtilities.isRightMouseButton(e);

                }

                private boolean isleftMouseButton(MouseEvent e) {
                    return SwingUtilities.isLeftMouseButton(e);
                }
            });
            validate();
        }

        public void drawTile(final Board board) {
            assignTileColor();
            assignTilePieceIcon(board);
            highlightTileBorder(board);
            legalDestination = boardPanel.highlightedSquares.contains(tileId);
            highlightAIMove();
            validate();
            repaint();
        }

        private void assignTilePieceIcon(final Board board) {
            removeAll();
            Piece piece = board.getPiece(tileId);
            occupied = piece != null;
            if (occupied) add(new JLabel(PieceImages.shared().piece(piece)));
        }

        @Override
        protected void paintChildren(java.awt.Graphics graphics) {
            super.paintChildren(graphics);
            if (!legalDestination) return;
            java.awt.Graphics2D marker = (java.awt.Graphics2D) graphics.create();
            try {
                marker.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                        java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                marker.setColor(preferences.highlight());
                if (occupied) {
                    marker.setStroke(new java.awt.BasicStroke(3));
                    int diameter = Math.max(2, Math.min(getWidth(), getHeight()) - 10);
                    marker.drawOval((getWidth() - diameter) / 2, (getHeight() - diameter) / 2, diameter, diameter);
                } else {
                    int diameter = Math.max(6, Math.min(getWidth(), getHeight()) / 4);
                    marker.fillOval((getWidth() - diameter) / 2, (getHeight() - diameter) / 2, diameter, diameter);
                }
            } finally {
                marker.dispose();
            }
        }

        private void highlightAIMove() {
            if(computerMove != null) {
                if(this.tileId == computerMove.getCurrentCoordinate()) {
                    setBackground(Color.pink);
                } else if(this.tileId == computerMove.getDestinationCoordinate()) {
                    setBackground(Color.red);
                }
            }
        }

        private void highlightTileBorder(final Board board) {
            if(humanMovedPiece != null &&
               humanMovedPiece.getPieceAlliance() == board.currentPlayer().getAlliance() &&
               humanMovedPiece.getPiecePosition() == this.tileId) {
                setBorder(BorderFactory.createLineBorder(Color.cyan));
            } else {
                setBorder(BorderFactory.createLineBorder(Color.GRAY));
            }
        }

        private void assignTileColor() {
            if (BoardUtils.INSTANCE.FIRST_ROW.get(this.tileId) ||
                BoardUtils.INSTANCE.THIRD_ROW.get(this.tileId) ||
                BoardUtils.INSTANCE.FIFTH_ROW.get(this.tileId) ||
                BoardUtils.INSTANCE.SEVENTH_ROW.get(this.tileId)) {
                setBackground(this.tileId % 2 == 0 ? preferences.light() : preferences.dark());
            } else if(BoardUtils.INSTANCE.SECOND_ROW.get(this.tileId) ||
                      BoardUtils.INSTANCE.FOURTH_ROW.get(this.tileId) ||
                      BoardUtils.INSTANCE.SIXTH_ROW.get(this.tileId)  ||
                      BoardUtils.INSTANCE.EIGHTH_ROW.get(this.tileId)) {
                setBackground(this.tileId % 2 != 0 ? preferences.light() : preferences.dark());
            }
        }       
    }

}


