package gui;

import application.GameController;
import java.awt.Component;
import java.awt.Container;
import java.text.ParseException;
import javax.swing.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestGameSetupForm {
    private static Component named(Container parent, String name) {
        for (Component component : parent.getComponents()) {
            if (name.equals(component.getName())) return component;
            if (component instanceof Container child) {
                Component result = named(child, name);
                if (result != null) return result;
            }
        }
        return null;
    }

    @Test void formLoadsCommittedSettingsAndCommitsTypedDepthOnRead() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            GameSetup.SettingsForm form = new GameSetup.SettingsForm();
            form.load(new GameController.Settings(false, true, 4));
            ((JRadioButton) named(form, "white-computer")).doClick(0);
            JSpinner depth = (JSpinner) named(form, "search-depth");
            ((JSpinner.DefaultEditor) depth.getEditor()).getTextField().setText("7");
            assertEquals(new GameController.Settings(true, true, 7), assertDoesNotThrow(form::read));
        });
    }

    @Test void reopeningFormRestoresCommittedSettingsAndDiscardsUnacceptedEdits() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            GameSetup.SettingsForm form = new GameSetup.SettingsForm();
            GameController.Settings current = new GameController.Settings(false, false, 4);
            form.load(current);
            ((JRadioButton) named(form, "black-computer")).doClick(0);
            ((JSpinner) named(form, "search-depth")).setValue(9);
            form.load(current);
            assertEquals(current, assertDoesNotThrow(form::read));
            JSpinner depth = (JSpinner) named(form, "search-depth");
            ((JSpinner.DefaultEditor) depth.getEditor()).getTextField().setText("nonsense");
            form.load(current);
            assertEquals(current, assertDoesNotThrow(form::read));
        });
    }

    @Test void invalidTypedDepthCannotBeAccepted() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            GameSetup.SettingsForm form = new GameSetup.SettingsForm();
            JSpinner depth = (JSpinner) named(form, "search-depth");
            for (String invalid : new String[]{"0", "-1", "65", "nonsense", "2147483648", "1.5", "2oops"}) {
                ((JSpinner.DefaultEditor) depth.getEditor()).getTextField().setText(invalid);
                assertThrows(ParseException.class, form::read, invalid);
            }
        });
    }
}
