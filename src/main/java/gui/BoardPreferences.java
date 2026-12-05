package gui;

import java.awt.Color;
import java.util.Objects;

/** Appearance settings owned by the UI thread. */
final class BoardPreferences {
    private Color light = Color.decode("#FFFACD");
    private Color dark = Color.decode("#593E1A");
    private Color highlight = new Color(0, 160, 0);
    private boolean highlights = true;

    Color light() { return light; }
    Color dark() { return dark; }
    Color highlight() { return highlight; }
    boolean highlights() { return highlights; }
    void setLight(Color colour) { light = Objects.requireNonNull(colour); }
    void setDark(Color colour) { dark = Objects.requireNonNull(colour); }
    void setHighlight(Color colour) { highlight = Objects.requireNonNull(colour); }
    void setHighlights(boolean enabled) { highlights = enabled; }
}
