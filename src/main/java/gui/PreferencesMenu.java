package gui;

import java.awt.Color;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.*;

/** Builds real Swing menu controls without constructing the application window. */
final class PreferencesMenu extends JMenu {
    @FunctionalInterface
    interface ColorChooser { Color choose(String title, Color current); }

    PreferencesMenu(BoardPreferences preferences, ColorChooser chooser, Runnable redraw, Runnable flip) {
        this(preferences, chooser, redraw, flip, engine.config.OpeningBookConfig.ENABLED, enabled -> {});
    }

    PreferencesMenu(BoardPreferences preferences, ColorChooser chooser, Runnable redraw, Runnable flip,
                    boolean bookEnabled, Consumer<Boolean> bookChanged) {
        super("Preferences");
        JMenu colours = new JMenu("Choose Colors");
        addColour(colours, "Choose Dark Tile Color", preferences::dark, preferences::setDark, chooser, redraw);
        addColour(colours, "Choose Light Tile Color", preferences::light, preferences::setLight, chooser, redraw);
        addColour(colours, "Choose Legal Move Highlight Color", preferences::highlight, preferences::setHighlight, chooser, redraw);
        add(colours);

        JMenu pieces = new JMenu("Choose Chess Piece Image Set");
        JRadioButtonMenuItem original = new JRadioButtonMenuItem("Original Pieces", true);
        original.setEnabled(false);
        original.setToolTipText("The currently bundled piece set.");
        pieces.add(original);
        JMenuItem standard = new JMenuItem("Standard Pieces (unavailable)");
        standard.setEnabled(false);
        standard.setToolTipText("Additional piece artwork is not installed.");
        pieces.add(standard);
        add(pieces);

        JMenuItem flipBoard = new JMenuItem("Flip Board");
        flipBoard.addActionListener(event -> flip.run());
        add(flipBoard);
        JCheckBoxMenuItem highlights = new JCheckBoxMenuItem("Highlight Legal Moves", preferences.highlights());
        highlights.addActionListener(event -> {
            preferences.setHighlights(highlights.isSelected());
            redraw.run();
        });
        add(highlights);

        JCheckBoxMenuItem book = new JCheckBoxMenuItem("Use Book Moves", bookEnabled);
        book.setToolTipText("Use prepared opening replies; search normally when out of book.");
        book.addActionListener(event -> bookChanged.accept(book.isSelected()));
        add(book);
    }

    private static void addColour(JMenu menu, String title, Supplier<Color> current,
                                  Consumer<Color> apply, ColorChooser chooser, Runnable redraw) {
        JMenuItem item = new JMenuItem(title);
        item.addActionListener(event -> {
            Color choice = chooser.choose(title, current.get());
            if (choice != null) {
                apply.accept(choice);
                redraw.run();
            }
        });
        menu.add(item);
    }
}
