package dx.signer;

import org.json.JSONObject;

import java.awt.Color;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.swing.UIManager;

/** 验证自定义配色生效，且窗口状态保存时保留用户配置。 */
public final class UiThemeTest {
    private UiThemeTest() {
    }

    public static void main(String[] args) throws Exception {
        JSONObject previous = new JSONObject()
                .put("background", "#EDF2F4").put("surface", "#FFFFFF")
                .put("foreground", "#1D2B33").put("muted", "#5C6A70")
                .put("accent", "#087E8B").put("selection", "#DCEDEF")
                .put("success", "#247A55").put("failure", "#B2463C").put("border", "#C7D3D8");
        UiTheme.apply(previous);
        assertColor("Signer.accent", new Color(0x5446D9));
        previous.put("muted", "#222222");
        UiTheme.apply(previous);
        assertColor("Signer.accent", new Color(0x087E8B));
        assertColor("Signer.muted", new Color(0x222222));

        Path stateFile = Files.createTempFile("dx-signer-theme-", ".json");
        JSONObject settings = new JSONObject()
                .put("theme", new JSONObject()
                        .put("accent", "#123456")
                        .put("background", "invalid")
                        .put("projectColors", new JSONObject().put("测试项目", "#AB5432"))
                        .put("custom", "keep-me"))
                .put("customRoot", "keep-me-too");
        Files.write(stateFile, settings.toString().getBytes(StandardCharsets.UTF_8));

        WindowStateStore state = new WindowStateStore(stateFile);
        UiTheme.apply(state.themeSettings());
        assertColor("Signer.accent", new Color(0x123456));
        assertColor("Signer.background", new Color(0xF3F6FA));
        Object projectColors = UIManager.get("Signer.projectColors");
        if (!(projectColors instanceof java.util.Map)
                || !new Color(0xAB5432).equals(((java.util.Map<?, ?>) projectColors).get("测试项目"))) {
            throw new AssertionError("项目颜色未按配置生效");
        }
        for (UiTheme.Preset preset : UiTheme.Preset.values()) {
            UiTheme.apply(state.themeSettings(), preset);
            if (com.formdev.flatlaf.FlatLaf.isLafDark() != preset.dark) {
                throw new AssertionError("主题明暗错误：" + preset);
            }
        }
        UiTheme.apply(state.themeSettings());
        assertColor("Signer.accent", new Color(0x123456));
        state.setPreset("DARCULA");
        state.setTypesVisible(true);
        state.rememberDirectory(stateFile.getParent().toFile());
        state.rememberDirectory(stateFile.getParent().toFile());
        state.flush();

        boolean saved = false;
        for (int attempt = 0; attempt < 100; attempt++) {
            Thread.sleep(20);
            String savedText = new String(Files.readAllBytes(stateFile), StandardCharsets.UTF_8);
            if (!savedText.contains("\n")) {
                continue;
            }
            JSONObject reloaded = new JSONObject(savedText);
            if (reloaded.has("theme") && "keep-me-too".equals(reloaded.optString("customRoot"))) {
                saved = "keep-me".equals(reloaded.getJSONObject("theme").optString("custom"))
                        && "DARCULA".equals(reloaded.optString("themePreset"))
                        && reloaded.optBoolean("historyTypesVisible")
                        && reloaded.has("apkDirectories") && reloaded.getJSONArray("apkDirectories").length() == 1;
                if (saved) {
                    break;
                }
            }
        }
        if (!saved) {
            throw new AssertionError("保存窗口状态时丢失自定义颜色或扩展字段");
        }
        System.out.println("UiThemeTest passed");
    }

    private static void assertColor(String key, Color expected) {
        if (!expected.equals(UIManager.getColor(key))) {
            throw new AssertionError(key + " 的颜色未按配置生效");
        }
    }
}
