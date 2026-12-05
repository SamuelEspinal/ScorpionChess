package gui;

import javax.imageio.ImageIO;
import javax.swing.plaf.DimensionUIResource;

import org.checkerframework.checker.units.qual.t;

import static javax.swing.JFrame.setDefaultLookAndFeelDecorated;
//import static pgn.PGNUtilities.persistPGNFile;
//import static pgn.PGNUtilities.writeGameToPGNFile;
//import static pgn.FenUtilities.writeGameToFENFile;
import java.awt.Toolkit;
import java.awt.Dimension;

import application.GameSession;
import application.GameController;
import java.util.function.Consumer;
import engine.Player.MoveTransition;
import engine.Player.Player;
import engine.Player.ai.AlphaBetaWithMoveOrdering;
import engine.Player.ai.MiniMax;
import engine.Player.ai.MoveStrategy;
import engine.Player.ai.StandardBoardEvaluator;
import engine.Player.ai.StockAlphaBeta;
import engine.board.*;
import engine.board.Move.MoveFactory;
import engine.pieces.Piece;
import gui.Table.PlayerType;
//import pgn.FenUtilities;

import com.google.common.collect.Lists;

import javax.swing.*;
import javax.swing.filechooser.FileFilter;

import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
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
    private String pieceIconPath;
    private boolean highlightLegalMoves;
    private boolean useBook;
    private final GameController controller;

    private Color lightTileColor = Color.decode("#FFFACD");
    private Color darkTileColor = Color.decode("#593E1A");
    private static String defaultPieceImagesPath = "src/main/resources/art/pieces/simple/";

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
        this.highlightLegalMoves = true;
        this.useBook = false;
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

    private GameSetup getGameSetup() {
        return this.gameSetup;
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

    private boolean getUseBook() {
        return this.useBook;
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

    //TODO implement files menu
    private JMenu createFileMenu() {
        final JMenu filesMenu = new JMenu("File");
        filesMenu.setMnemonic(KeyEvent.VK_F);

        final JMenuItem openPGN = new JMenuItem("Load PGN File", KeyEvent.VK_O);
        openPGN.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            int option = chooser.showOpenDialog(Table.get().getGameFrame());
            if (option == JFileChooser.APPROVE_OPTION) {
                //loadPGNFile(chooser.getSelectedFile());
            }
        });
        //filesMenu.add(openPGN);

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

        final JMenuItem saveToPGN = new JMenuItem("Save Game", KeyEvent.VK_S);
        saveToPGN.addActionListener(e -> {
            final JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileFilter() {
                @Override
                public String getDescription() {
                    return ".pgn";
                }
                @Override
                public boolean accept(final File file) {
                    return file.isDirectory() || file.getName().toLowerCase().endsWith("pgn");
                }
            });
            final int option = chooser.showSaveDialog(Table.get().getGameFrame());
            if (option == JFileChooser.APPROVE_OPTION) {
                //savePGNFile(chooser.getSelectedFile());
            }
        });
        //filesMenu.add(saveToPGN);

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
        evaluateBoardMenuItem.addActionListener(e -> System.out.println(StandardBoardEvaluator.get().evaluationDetails(getGameBoard(), gameSetup.getSearchDepth())));
        optionsMenu.add(evaluateBoardMenuItem);

        final JMenuItem escapeAnalysis = new JMenuItem("Escape Analysis Score", KeyEvent.VK_S);
        escapeAnalysis.addActionListener(e -> {
            if (getMoves().size() == 0) {
                return;
            }
            final Move lastMove = getMoves().get(getMoves().size() - 1);
            System.out.println(MoveUtils.exchangeScore(lastMove));
        });
        optionsMenu.add(escapeAnalysis);

        final JMenuItem legalMovesMenuItem = new JMenuItem("Current State", KeyEvent.VK_L);
        legalMovesMenuItem.addActionListener(e -> {
            System.out.println(getGameBoard().getWhitePieces());
            System.out.println(getGameBoard().getBlackPieces());
            System.out.println(playerInfo(getGameBoard().currentPlayer()));
            System.out.println(playerInfo(getGameBoard().currentPlayer().getOpponent()));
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
            gameSetup.promptUser();
            controller.configure(new GameController.Settings(
                    gameSetup.isAIPlayer(getGameBoard().whitePlayer()),
                    gameSetup.isAIPlayer(getGameBoard().blackPlayer()),
                    gameSetup.getSearchDepth()));
        });
        optionsMenu.add(setupGameMenuItem);

        return optionsMenu;
    }

    private JMenu createPreferencesMenu() {

        //Main menu for preferences
        final JMenu preferencesMenu = new JMenu("Preferences");

        //Submenu for choosing colors
        final JMenu colorChooserSubMenu = new JMenu("Choose Colors");
        colorChooserSubMenu.setMnemonic(KeyEvent.VK_S);

        final JMenuItem chooseDarkMenuItem = new JMenuItem("Choose Dark Tile Color");
        colorChooserSubMenu.add(chooseDarkMenuItem);

        final JMenuItem chooseLightMenuItem = new JMenuItem("Choose Light Tile Color");
        colorChooserSubMenu.add(chooseLightMenuItem);

        final JMenuItem chooseLegalHighlightMenuItem = new JMenuItem(
            "Choose Legal Move Highlight Color");
        colorChooserSubMenu.add(chooseLegalHighlightMenuItem);

        preferencesMenu.add(colorChooserSubMenu);

        chooseDarkMenuItem.addActionListener(e -> {
            final Color colorChoice = JColorChooser.showDialog(Table.get().getGameFrame(), "Choose Dark Tile Color",
                    Table.get().getGameFrame().getBackground());
            if (colorChoice != null) {
                Table.get().getBoardPanel().setTileDarkColor(getGameBoard(), colorChoice);
            }
        });

        chooseLightMenuItem.addActionListener(e -> {
            final Color colorChoice = JColorChooser.showDialog(Table.get().getGameFrame(), "Choose Light Tile Color",
                    Table.get().getGameFrame().getBackground());
            if (colorChoice != null) {
                Table.get().getBoardPanel().setTileLightColor(getGameBoard(), colorChoice);
            }
        });

        //Submenu for choosing chess piece images
        final JMenu chessMenChoiceSubMenu = new JMenu("Choose Chess Piece Image Set");

        final JMenuItem classicPieceMenuItem = new JMenuItem("Original Pieces");
        chessMenChoiceSubMenu.add(classicPieceMenuItem);

        final JMenuItem standardPieceMenuItem = new JMenuItem("Standard Pieces");
        chessMenChoiceSubMenu.add(standardPieceMenuItem);

        classicPieceMenuItem.addActionListener(e -> {
            pieceIconPath = "src/main/resources/art/pieces/simple/";
            Table.get().getBoardPanel().drawBoard(getGameBoard());
        });

        //TODO: add standard pieces art from noelle
//        classicPieceMenuItem.addActionListener(e -> {
//            System.out.println("Standard Piece Selected");
//            pieceIconPath = "src/main/resources/art/pieces/standard/";
//            Table.get().getBoardPanel().drawBoard(getGameBoard());
//        });

        preferencesMenu.add(chessMenChoiceSubMenu);

        //Submenu for choosing board orientation
        final JMenuItem flipBoardMenu = new JMenuItem("Flip Board");
        flipBoardMenu.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                boardDirection = boardDirection.opposite();
                boardPanel.drawBoard(getGameBoard());
            }
        });
        preferencesMenu.add(flipBoardMenu);

        //Submenu for choosing legal move highlight
        final JCheckBoxMenuItem legalMoveHighlighterCheckbox = new JCheckBoxMenuItem("Highlight Legal Moves", true);

        legalMoveHighlighterCheckbox.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                highlightLegalMoves = legalMoveHighlighterCheckbox.isSelected();
            }
        });
        preferencesMenu.add(legalMoveHighlighterCheckbox);

        //Submenu for choosing use book moves vs AI
        final JCheckBoxMenuItem cbUseBookMoves = new JCheckBoxMenuItem(
            "Use Book Moves", false);

        cbUseBookMoves.addActionListener(e -> useBook = cbUseBookMoves.isSelected());

        preferencesMenu.add(cbUseBookMoves);
        
        return preferencesMenu;
    }
    
    private static String playerInfo(final Player player) {
        return ("Player is: " +player.getAlliance() + "\nlegal moves (" +player.getLegalMoves().size()+ ") = " +player.getLegalMoves() + "\ninCheck = " +
                player.isInCheck() + "\nisInCheckMate = " +player.isInCheckMate() +
                "\nisCastled = " +player.isCastled())+ "\n";
    }

    private void resetGame() {
        controller.reset(Board.createStandardBoard());
    }

   /*  private static void loadPGNFile(final File pgnFile) {
        try {
            persistPGNFile(pgnFile);
        }
        catch (final IOException e) {
            e.printStackTrace();
        }
    } */

    /* private static void savePGNFile(final File pgnFile) {
        try {
            writeGameToPGNFile(pgnFile, Table.get().getMoves());
        }
        catch (final IOException e) {
            e.printStackTrace();
        }
    } */
    
    private void undoLastMove() {
        controller.undo();
    }

    enum PlayerType {
        HUMAN,
        COMPUTER
    }

    private GameController.SearchJob startSearch(Board board, int depth,
                                                  Consumer<Move> success, Consumer<Throwable> failure) {
        SwingWorker<Move, Void> worker = new SwingWorker<>() {
            @Override
            protected Move doInBackground() {
                return new AlphaBetaWithMoveOrdering(depth, 4).execute(board);
            }

            @Override
            protected void done() {
                if (isCancelled()) return;
                try {
                    success.accept(get());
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
            removeAll();
            for (final TilePanel boardTile : boardDirection.traverse(boardTiles)) {
                boardTile.drawTile(board);
                add(boardTile);
            }
            validate();
            repaint();
        }

        void setTileDarkColor(final Board board,
                              final Color darkColor) {
            for (final TilePanel boardTile : boardTiles) {
                boardTile.setDarkTileColor(darkColor);
            }
            drawBoard(board);
        }

        void setTileLightColor(final Board board,
                                      final Color lightColor) {
            for (final TilePanel boardTile : boardTiles) {
                boardTile.setLightTileColor(lightColor);
            }
            drawBoard(board);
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

                    if(Table.get().getGameSetup().isAIPlayer(Table.get().getGameBoard().currentPlayer()) ||
                       session.getResult().isTerminal()) {
                        return;
                    }

                    if (isRightMouseButton(event)) {
                        sourceTile = null;
                        humanMovedPiece = null;
                    } else if (isleftMouseButton(event)) {
                        if (sourceTile == null) {
                            sourceTile = getGameBoard().getPiece(tileId);
                            humanMovedPiece = sourceTile;
                            if (humanMovedPiece == null) {
                                sourceTile = null;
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
            highlightLegals(board);
            highlightAIMove();
            validate();
            repaint();
        }

        private void assignTilePieceIcon(final Board board) {
            this.removeAll();
            if (board.getPiece(this.tileId) != null) {
                try {
                    String imagePath = "art/pieces/simple/" + 
                        board.getPiece(this.tileId).getPieceAlliance().toString().substring(0, 1) +
                        board.getPiece(this.tileId).toString() + ".gif";
        
                    InputStream imageStream = getClass().getClassLoader().getResourceAsStream(imagePath);
                    if (imageStream == null) {
                        throw new IOException("Image not found: " + imagePath);
                    }
        
                    final BufferedImage image = ImageIO.read(imageStream);
                    add(new JLabel(new ImageIcon(image)));
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        }

        void setLightTileColor(final Color color) {
            lightTileColor = color;
        }

        void setDarkTileColor(final Color color) {
            darkTileColor = color;
        }

        private void highlightLegals(final Board board) {
            if (highlightLegalMoves) {
                for (final Move move : pieceLegalMoves(board)) {
                    if (move.getDestinationCoordinate() == this.tileId) {
                        try {
                            InputStream imageStream = getClass().getClassLoader().getResourceAsStream("art/misc/green_dot.png");
                            if (imageStream == null) {
                                throw new IOException("Image not found: art/misc/green_dot.png");
                            }
        
                            add(new JLabel(new ImageIcon(ImageIO.read(imageStream))));
                        } catch (Exception error) {
                            error.printStackTrace();
                        }
                    }
                }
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

        private Collection<Move> pieceLegalMoves(final Board board) {
            if(humanMovedPiece != null && humanMovedPiece.getPieceAlliance() == board.currentPlayer().getAlliance()) {
                return humanMovedPiece.calculateLegalMoves(board);
            }
            return Collections.emptyList();
        }

        private void assignTileColor() {
            if (BoardUtils.INSTANCE.FIRST_ROW.get(this.tileId) ||
                BoardUtils.INSTANCE.THIRD_ROW.get(this.tileId) ||
                BoardUtils.INSTANCE.FIFTH_ROW.get(this.tileId) ||
                BoardUtils.INSTANCE.SEVENTH_ROW.get(this.tileId)) {
                setBackground(this.tileId % 2 == 0 ? lightTileColor : darkTileColor);
            } else if(BoardUtils.INSTANCE.SECOND_ROW.get(this.tileId) ||
                      BoardUtils.INSTANCE.FOURTH_ROW.get(this.tileId) ||
                      BoardUtils.INSTANCE.SIXTH_ROW.get(this.tileId)  ||
                      BoardUtils.INSTANCE.EIGHTH_ROW.get(this.tileId)) {
                setBackground(this.tileId % 2 != 0 ? lightTileColor : darkTileColor);
            }
        }       
    }

}


