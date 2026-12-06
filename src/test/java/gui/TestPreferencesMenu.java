package gui;

import java.awt.Color;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import javax.swing.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import static org.junit.jupiter.api.Assertions.*;

class TestPreferencesMenu {
    private static JMenuItem item(JMenu menu, String text) {
        for (java.awt.Component component : menu.getMenuComponents()) {
            if (component instanceof JMenuItem candidate) {
                if (text.equals(candidate.getText())) return candidate;
                if (candidate instanceof JMenu nested) {
                    JMenuItem result = item(nested, text);
                    if (result != null) return result;
                }
            }
        }
        return null;
    }

    @TestFactory Stream<DynamicTest> choosingColoursUpdatesPreferencesAndRedraws() {
        return Stream.of("Dark Tile", "Light Tile", "Legal Move Highlight").map(name ->
                DynamicTest.dynamicTest(name, () -> SwingUtilities.invokeAndWait(() -> {
                    BoardPreferences preferences = new BoardPreferences();
                    AtomicInteger redraws = new AtomicInteger();
                    AtomicReference<Color> initial = new AtomicReference<>();
                    PreferencesMenu menu = new PreferencesMenu(preferences, (title, current) -> {
                        initial.set(current);
                        return Color.BLUE;
                    }, redraws::incrementAndGet, () -> {});
                    Color expected = name.startsWith("Dark") ? preferences.dark()
                            : name.startsWith("Light") ? preferences.light() : preferences.highlight();
                    item(menu, "Choose " + name + " Color").doClick(0);
                    assertEquals(expected, initial.get());
                    assertEquals(Color.BLUE, name.startsWith("Dark") ? preferences.dark()
                            : name.startsWith("Light") ? preferences.light() : preferences.highlight());
                    assertEquals(1, redraws.get());
                })));
    }

    @Test void cancellingAColourChoiceDoesNotChangePreferencesOrRedraw() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            BoardPreferences preferences = new BoardPreferences();
            Color dark = preferences.dark(), light = preferences.light(), highlight = preferences.highlight();
            AtomicInteger redraws = new AtomicInteger();
            PreferencesMenu menu = new PreferencesMenu(preferences, (title, current) -> null,
                    redraws::incrementAndGet, () -> {});
            for (String name : new String[]{"Dark Tile", "Light Tile", "Legal Move Highlight"}) {
                item(menu, "Choose " + name + " Color").doClick(0);
            }
            assertEquals(dark, preferences.dark());
            assertEquals(light, preferences.light());
            assertEquals(highlight, preferences.highlight());
            assertEquals(0, redraws.get());
        });
    }

    @Test void togglingHighlightsRedrawsImmediatelyAndFlipForwardsEachClick() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            BoardPreferences preferences = new BoardPreferences();
            AtomicInteger redraws = new AtomicInteger(), flips = new AtomicInteger();
            PreferencesMenu menu = new PreferencesMenu(preferences, (title, current) -> current,
                    redraws::incrementAndGet, flips::incrementAndGet);
            JCheckBoxMenuItem toggle = (JCheckBoxMenuItem) item(menu, "Highlight Legal Moves");
            assertTrue(toggle.isSelected());
            toggle.doClick(0);
            assertFalse(preferences.highlights());
            assertEquals(1, redraws.get());
            toggle.doClick(0);
            assertTrue(preferences.highlights());
            assertEquals(2, redraws.get());
            item(menu, "Flip Board").doClick(0);
            item(menu, "Flip Board").doClick(0);
            assertEquals(2, flips.get());
        });
    }

    @Test void unavailableFeaturesAreDisabledAndExplained() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            PreferencesMenu menu = new PreferencesMenu(new BoardPreferences(), (title, current) -> current,
                    () -> fail("Unexpected redraw"), () -> fail("Unexpected flip"));
            for (String name : new String[]{"Original Pieces", "Standard Pieces (unavailable)"}) {
                JMenuItem disabled = item(menu, name);
                assertFalse(disabled.isEnabled());
                assertNotNull(disabled.getToolTipText());
                disabled.doClick(0);
            }
            assertTrue(item(menu, "Original Pieces").isSelected());
        });
    }

    @Test void bookToggleReflectsCapturedSettingAndForwardsChangesOnTheEdt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            AtomicReference<Boolean> selected = new AtomicReference<>();
            AtomicInteger changes = new AtomicInteger();
            PreferencesMenu menu = new PreferencesMenu(new BoardPreferences(), (title, current) -> current,
                    () -> {}, () -> {}, false, enabled -> {
                        assertTrue(SwingUtilities.isEventDispatchThread());
                        selected.set(enabled);
                        changes.incrementAndGet();
                    });
            JCheckBoxMenuItem book = (JCheckBoxMenuItem) item(menu, "Use Book Moves");
            assertTrue(book.isEnabled());
            assertFalse(book.isSelected());
            assertNotNull(book.getToolTipText());
            assertEquals(0, changes.get());
            book.doClick(0);
            assertTrue(selected.get());
            book.doClick(0);
            assertFalse(selected.get());
            assertEquals(2, changes.get());
        });
    }
}
