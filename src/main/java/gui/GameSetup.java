package gui;

import application.GameController;
import java.awt.GridLayout;
import java.text.ParseException;
import javax.swing.*;

class GameSetup extends JDialog {
    private final SettingsForm form = new SettingsForm();
    private GameController.Settings choice;

    GameSetup(JFrame frame, boolean modal) {
        super(frame, "Setup Game", modal);
        setDefaultCloseOperation(HIDE_ON_CLOSE);
        JPanel panel = new JPanel(new java.awt.BorderLayout());
        panel.add(form, java.awt.BorderLayout.CENTER);
        JPanel buttons = new JPanel();
        JButton cancel = new JButton("Cancel");
        cancel.addActionListener(event -> setVisible(false));
        JButton ok = new JButton("OK");
        ok.addActionListener(event -> {
            try {
                choice = form.read();
                setVisible(false);
            } catch (ParseException | IllegalArgumentException error) {
                JOptionPane.showMessageDialog(this, "Enter a whole maximum search depth from 1 to 64.",
                        "Invalid Search Depth", JOptionPane.ERROR_MESSAGE);
            }
        });
        buttons.add(cancel);
        buttons.add(ok);
        panel.add(buttons, java.awt.BorderLayout.SOUTH);
        setContentPane(panel);
        getRootPane().setDefaultButton(ok);
        pack();
        setLocationRelativeTo(frame);
    }

    /** Cancel/close returns null; edits only reach the controller after OK. */
    GameController.Settings promptUser(GameController.Settings current) {
        choice = null;
        form.load(current);
        setVisible(true);
        return choice;
    }

    static final class SettingsForm extends JPanel {
        private final JRadioButton whiteHuman = new JRadioButton("Human");
        private final JRadioButton whiteComputer = new JRadioButton("Computer");
        private final JRadioButton blackHuman = new JRadioButton("Human");
        private final JRadioButton blackComputer = new JRadioButton("Computer");
        private final JSpinner depth = new JSpinner(new SpinnerNumberModel(4, 1, 64, 1));

        SettingsForm() {
            super(new GridLayout(0, 1));
            addSide("White", whiteHuman, whiteComputer, "white");
            addSide("Black", blackHuman, blackComputer, "black");
            add(new JLabel("Maximum Search Depth (up to 3 seconds per move)"));
            depth.setName("search-depth");
            depth.setEditor(new JSpinner.NumberEditor(depth, "0"));
            ((JSpinner.DefaultEditor) depth.getEditor()).getTextField()
                    .setFocusLostBehavior(JFormattedTextField.PERSIST);
            add(depth);
            load(new GameController.Settings(false, false, 4));
        }

        private void addSide(String label, JRadioButton human, JRadioButton computer, String name) {
            ButtonGroup group = new ButtonGroup();
            group.add(human);
            group.add(computer);
            human.setName(name + "-human");
            computer.setName(name + "-computer");
            add(new JLabel(label));
            add(human);
            add(computer);
        }

        void load(GameController.Settings settings) {
            whiteComputer.setSelected(settings.whiteComputer());
            whiteHuman.setSelected(!settings.whiteComputer());
            blackComputer.setSelected(settings.blackComputer());
            blackHuman.setSelected(!settings.blackComputer());
            depth.setValue(settings.searchDepth());
            ((JSpinner.DefaultEditor) depth.getEditor()).getTextField().setValue(settings.searchDepth());
        }

        GameController.Settings read() throws ParseException {
            String text = ((JSpinner.DefaultEditor) depth.getEditor()).getTextField().getText().strip();
            try {
                int value = Integer.parseInt(text);
                if (!text.matches("[0-9]+") || value < 1 || value > 64) throw new NumberFormatException();
                depth.setValue(value);
                return new GameController.Settings(whiteComputer.isSelected(), blackComputer.isSelected(), value);
            } catch (NumberFormatException error) {
                throw new ParseException("Search depth must be a whole number from 1 to 64", 0);
            }
        }
    }
}
