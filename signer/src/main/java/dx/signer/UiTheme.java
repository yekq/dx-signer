package dx.signer;

import com.formdev.flatlaf.FlatLightLaf;
import org.json.JSONObject;

import java.awt.Color;
import java.awt.Font;
import java.awt.Insets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.UIManager;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;

/**
 * create by yekangqi
 * <hr>
 * time: 2026/09/28 18:43
 * description: 从窗口状态配置读取界面颜色，并统一设置 Swing 默认配色。
 */
final class UiTheme {
    private static final String[][] DEFAULT_COLORS = {
            {"background", "#F3F6FA"},
            {"surface", "#FFFFFF"},
            {"foreground", "#18283E"},
            {"muted", "#5C6C84"},
            {"accent", "#5446D9"},
            {"selection", "#EDEBFF"},
            {"success", "#087C61"},
            {"failure", "#C3384D"},
            {"border", "#DCE3EE"}
    };

    enum Preset {
        DEFAULT("默认 / 自定义", false),
        IDEA("IDEA 明亮", false, "F2F3F5 FFFFFF 202124 606875 2859BD DDEBFF 107548 BC3342 D1D6DD"),
        DARCULA("Darcula 暗黑", true, "1E1F22 2B2D30 DFE1E5 A8AFBA 75A7FF 253F63 65CB91 FF8791 45484F"),
        NIGHT("午夜蓝", true, "111827 1B2538 E1E9FA A3B4D2 A99AFF 3B3568 5FD9B0 FF909D 354461"),
        SAGE("青竹护眼", false, "DCE9DF EFF6ED 233C32 496456 20684D C7E3CF 156340 AE4141 B8CDBD"),
        PAPER("暖纸护眼", false, "EDE6D6 FAF4E6 433C30 716149 93531D F2DEB9 396935 B53931 D8CBAF");

        final String title;
        final boolean dark;
        private final String[] colors;

        Preset(String title, boolean dark) {
            this(title, dark, "");
        }

        Preset(String title, boolean dark, String palette) {
            this.title = title;
            this.dark = dark;
            this.colors = palette.split(" ");
        }

        static Preset from(String name) {
            for (Preset preset : values()) {
                if (preset.name().equals(name)) return preset;
            }
            return DEFAULT;
        }
    }

    private UiTheme() {
    }

    static JSONObject defaultSettings() {
        JSONObject colors = new JSONObject();
        for (String[] entry : DEFAULT_COLORS) {
            colors.put(entry[0], entry[1]);
        }
        colors.put("projectColors", new JSONObject());
        return colors;
    }

    static void apply(JSONObject configured) {
        apply(configured, Preset.DEFAULT);
    }

    static void apply(JSONObject configured, Preset preset) {
        if (preset.dark) {
            com.formdev.flatlaf.FlatDarculaLaf.setup();
        } else if (preset == Preset.IDEA) {
            com.formdev.flatlaf.FlatIntelliJLaf.setup();
        } else {
            FlatLightLaf.setup();
        }
        JSONObject defaults = defaultSettings();
        // 旧版首次关闭窗口会自动写入全套默认色。只替换整套未改动的旧默认色，保留项目色和用户自定义配色。
        JSONObject projectSettings = configured == null ? null : configured.optJSONObject("projectColors");
        if (preset != Preset.DEFAULT) {
            configured = new JSONObject();
            for (int i = 0; i < DEFAULT_COLORS.length; i++) {
                configured.put(DEFAULT_COLORS[i][0], "#" + preset.colors[i]);
            }
        } else if (isPreviousPalette(configured)) {
            configured = null;
        }
        Color background = readColor(configured, defaults, "background");
        Color surface = readColor(configured, defaults, "surface");
        Color foreground = readColor(configured, defaults, "foreground");
        Color muted = readColor(configured, defaults, "muted");
        Color accent = readColor(configured, defaults, "accent");
        Color selection = readColor(configured, defaults, "selection");
        Color success = readColor(configured, defaults, "success");
        Color failure = readColor(configured, defaults, "failure");
        Color border = readColor(configured, defaults, "border");

        put("Signer.background", background);
        put("Signer.surface", surface);
        put("Signer.foreground", foreground);
        put("Signer.muted", muted);
        put("Signer.accent", accent);
        put("Signer.selection", selection);
        put("Signer.success", success);
        put("Signer.failure", failure);
        put("Signer.border", border);
        Map<String, Color> projectColors = new LinkedHashMap<>();
        if (projectSettings != null) {
            for (String projectName : projectSettings.keySet()) {
                String value = projectSettings.optString(projectName, "");
                if (isHexColor(value)) {
                    projectColors.put(projectName, Color.decode(value));
                }
            }
        }
        UIManager.put("Signer.projectColors", Collections.unmodifiableMap(projectColors));

        Font font = new Font("Microsoft YaHei UI", Font.PLAIN, 14);
        UIManager.put("defaultFont", new FontUIResource(font));
        UIManager.put("Button.arc", 12);
        UIManager.put("Button.margin", new Insets(6, 14, 6, 14));
        UIManager.put("Component.arc", 12);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.innerFocusWidth", 0);
        UIManager.put("TextComponent.arc", 12);
        UIManager.put("TextField.margin", new Insets(6, 10, 6, 10));
        UIManager.put("PasswordField.margin", new Insets(6, 10, 6, 10));
        UIManager.put("ComboBox.padding", new Insets(6, 10, 6, 10));
        UIManager.put("Table.rowHeight", 40);
        UIManager.put("TableHeader.height", 38);
        UIManager.put("Table.showHorizontalLines", true);
        UIManager.put("Table.cellMargins", new Insets(0, 12, 0, 12));
        UIManager.put("TableHeader.cellMargins", new Insets(0, 12, 0, 12));
        UIManager.put("ScrollBar.width", 12);
        UIManager.put("ScrollBar.thumbArc", 12);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
        put("Component.borderColor", border);
        put("Component.focusColor", accent);
        put("Component.focusedBorderColor", accent);
        put("Button.borderColor", border);
        put("Button.focusedBorderColor", accent);
        put("Button.hoverBorderColor", accent);
        put("CheckBox.icon.selectedBackground", accent);
        put("CheckBox.icon.selectedBorderColor", accent);
        put("CheckBox.icon.checkmarkColor", preset.dark ? background : Color.WHITE);
        put("List.background", surface);
        put("List.foreground", foreground);
        put("TextField.disabledBackground", background);
        put("PasswordField.disabledBackground", background);
        put("ComboBox.buttonBackground", surface);
        put("ComboBox.buttonEditableBackground", surface);
        put("ComboBox.buttonArrowColor", muted);
        put("ComboBox.disabledBackground", background);
        put("ComboBox.disabledForeground", muted);
        put("TextField.selectionBackground", selection);
        put("TextField.selectionForeground", foreground);
        put("TextArea.selectionBackground", selection);
        put("TextArea.selectionForeground", foreground);
        put("ComboBox.selectionBackground", selection);
        put("ComboBox.selectionForeground", foreground);
        put("List.selectionBackground", selection);
        put("List.selectionForeground", foreground);
        put("TextField.inactiveForeground", foreground);
        put("TextField.placeholderForeground", muted);
        put("PasswordField.placeholderForeground", muted);
        put("Table.gridColor", background);
        put("Table.selectionInactiveBackground", selection);
        put("Table.selectionInactiveForeground", foreground);
        put("ProgressBar.foreground", accent);
        put("ProgressBar.background", background);
        put("control", background);
        put("Panel.background", background);
        put("SplitPane.background", background);
        put("SplitPaneDivider.background", background);
        put("ScrollBar.background", background);
        put("ScrollBar.thumb", border);
        put("Viewport.background", surface);
        put("ScrollPane.background", surface);
        put("Label.foreground", foreground);
        put("Label.disabledForeground", muted);
        put("CheckBox.background", background);
        put("CheckBox.foreground", foreground);
        put("Button.background", surface);
        put("Button.foreground", foreground);
        put("ComboBox.background", surface);
        put("ComboBox.foreground", foreground);
        put("TextField.background", surface);
        put("TextField.foreground", foreground);
        put("PasswordField.background", surface);
        put("PasswordField.foreground", foreground);
        put("TextArea.background", surface);
        put("TextArea.foreground", foreground);
        put("Table.background", surface);
        put("Table.foreground", foreground);
        put("Table.selectionBackground", selection);
        put("Table.selectionForeground", foreground);
        put("TableHeader.background", background);
        put("TableHeader.foreground", muted);
        put("TabbedPane.background", background);
        put("TabbedPane.foreground", foreground);
        put("OptionPane.background", background);
    }

    private static boolean isPreviousPalette(JSONObject configured) {
        if (configured == null) {
            return false;
        }
        String[] legacy = {"#EDF2F4", "#FFFFFF", "#1D2B33", "#5C6A70", "#087E8B",
                "#DCEDEF", "#247A55", "#B2463C", "#C7D3D8"};
        for (int i = 0; i < legacy.length; i++) {
            if (!legacy[i].equalsIgnoreCase(configured.optString(DEFAULT_COLORS[i][0]))) {
                return false;
            }
        }
        return true;
    }

    private static Color readColor(JSONObject configured, JSONObject defaults, String key) {
        String fallback = defaults.getString(key);
        String value = configured == null ? fallback : configured.optString(key, fallback);
        if (!isHexColor(value)) {
            value = fallback;
        }
        return Color.decode(value);
    }

    private static boolean isHexColor(String value) {
        return value != null && value.matches("#[0-9a-fA-F]{6}");
    }

    private static void put(String key, Color color) {
        UIManager.put(key, new ColorUIResource(color));
    }
}
