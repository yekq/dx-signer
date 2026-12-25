/**
 * dx-signer
 *
 * Copyright 2022 北京顶象技术有限公司
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package dx.signer;

import com.intellij.uiDesigner.core.GridConstraints;
import com.intellij.uiDesigner.core.GridLayoutManager;

import org.slf4j.impl.SimpleLogger;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.WindowEvent;
import java.awt.event.WindowFocusListener;
import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.DefaultListCellRenderer;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.text.DefaultCaret;

import static dx.signer.SignerStyle.*;

import dx.channel.ApkSigns;
import dx.channel.SigningOptions;

public final class UX {
    private static final String AUTO_KEY_ALIAS = "{{auto}}";
    private static final String CONFIG_DIRECTORY = "etc";
    private static final String CONFIG_FILE_NAME = "cfg.properties";
    private static final String AUTO_PROJECT = "自动（按 APK 包名匹配）";
    private static final String HISTORY_FILE_NAME = "signing-history.json";
    private static String applicationRoot = "";
    private final ExecutorService signingExecutor = Executors.newSingleThreadExecutor();
    // 表单字段必须与 UX.form 中的绑定名称保持一致。
    private JButton inBtn;
    private JTextField inPathTF;
    private JTabbedPane tabbedPane1;
    private JTextField ksPathTF;
    private JButton ksBtn;
    private JTextField outPathTF;
    private JButton signBtn;
    private JTextArea loggingTA;
    private JCheckBox savePwCheckBox;
    private JComboBox<String> keyAliasCB;
    private JPasswordField keyPassPF;
    private JPasswordField ksPassPF;
    public JPanel topPanel;
    private JProgressBar progressBar1;
    private JTextField channelPathTF;
    private JButton channelBtn;
    private JCheckBox v1SigningEnabledCheckBox;
    private JCheckBox v2SigningEnabledCheckBox;
    private JCheckBox v3SigningEnabledCheckBox;
    private JCheckBox v4SigningEnabledCheckBox;

    private boolean readOnly = false;
    private String inputFileName = "";
    private SigningHistoryStore signingHistoryStore;
    private ProjectConfigStore projectConfigStore;
    private SignerConfigBean activeProject;
    private final JComboBox<String> projectSelector = new JComboBox<>();
    private final JLabel projectStatus = new JLabel("请选择 APK 或指定项目");
    private WindowStateStore states;
    private UiTheme.Preset preset = UiTheme.Preset.DEFAULT;
    private SigningHistoryWindow historyWindow;
    private boolean signingBusy;

    private static int mainWindowWidth;
    private static int mainWindowHeight;
    private static boolean initialChooserShown;

    public static void main(String[] args) throws IOException {
        configureLoggingProperties();
        if (args.length > 0 && "sign".equals(args[0])) {
            CommandLine.main(args);
            return;
        }

        applicationRoot = parseApplicationRoot(args);
        SwingUtilities.invokeLater(UX::showMainWindow);
    }

    private static void configureLoggingProperties() {
        System.setProperty(SimpleLogger.SHOW_LOG_NAME_KEY, "false");
        System.setProperty(SimpleLogger.SHOW_THREAD_NAME_KEY, "false");
    }

    private static String parseApplicationRoot(String[] args) {
        if (args.length == 0) {
            return "";
        }
        if (args.length == 2 && "-path".equals(args[0])) {
            return args[1];
        }
        throw new IllegalArgumentException("Usage: UX [-path <application-root>]");
    }

    private static void showMainWindow() {
        java.awt.Rectangle screen = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getMaximumWindowBounds();
        mainWindowWidth = Math.max(520, (screen.width - 8) / 2);
        mainWindowHeight = screen.height * 9 / 10;
        initialChooserShown = false;

        WindowStateStore states = null;
        try {
            states = new WindowStateStore(getHistoryPath().resolveSibling("window-state.json"));
            UiTheme.apply(states.themeSettings(), UiTheme.Preset.from(states.preset()));
        } catch (IOException exception) {
            System.err.println("读取窗口布局失败: " + exception.getMessage());
            UiTheme.apply(null);
        }
        UX ux = new UX();
        ux.states = states;
        if (states != null) ux.preset = UiTheme.Preset.from(states.preset());
        JFrame frame = new JFrame("应用签名" + (applicationRoot.isEmpty() ? "" : " · " + applicationRoot));
        frame.setIconImages(Arrays.asList(iconImage(16), iconImage(32), iconImage(48), iconImage(128)));
        frame.setMinimumSize(new Dimension(500, 420));
        frame.setContentPane(ux.createMainContent());
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(mainWindowWidth, mainWindowHeight);
        frame.setLocation(screen.x, screen.y + (screen.height - mainWindowHeight) / 2);
        if (states != null) {
            states.track(frame, "main", frame.getBounds());
            ux.historyWindow = new SigningHistoryWindow(frame, states);
        } else {
            ux.historyWindow = new SigningHistoryWindow(frame, null);
        }
        ux.refreshHistoryWindow();
        frame.addWindowFocusListener(new WindowFocusListener() {
            @Override
            public void windowGainedFocus(WindowEvent event) {
                if (!initialChooserShown) {
                    initialChooserShown = true;
                    ux.showChooseAppFileDialog();
                }
            }

            @Override
            public void windowLostFocus(WindowEvent event) {
                // The initial chooser is the only focus-driven action.
            }
        });
        frame.setVisible(true);
        if (ux.historyWindow != null) {
            ux.historyWindow.showHistory();
        }
    }

    public UX() {
        loggingTA.setText("选择安装包后将自动开始签名。更改配置后，可点击「开始签名」重新执行。");
        configureKeyAliasSelector();
        initializeSigningHistory();
        configureProjectSelector();
        loadLocalConfig();
        configureActions();
        configureLogging();
        refreshHistoryWindow();
        applyReadOnlyState();
    }

    /** 复用设计器绑定的表单控件，固定主操作，窗口较矮时只滚动表单区。 */
    private JPanel createMainContent() {
        JButton history = new JButton("签名历史", icon(Symbol.HISTORY));
        history.setIconTextGap(7);
        history.addActionListener(event -> {
            if (historyWindow != null) {
                historyWindow.showHistory();
            }
        });
        topPanel.removeAll();
        topPanel.setLayout(new BorderLayout());
        topPanel.setBorder(null);
        JPanel tools = panel(new BorderLayout(8, 0));
        JButton themes = menuButton("主题");
        themes.setToolTipText(preset.title);
        themes.addActionListener(event -> showThemes(themes));
        tools.add(themes, BorderLayout.WEST);
        tools.add(history, BorderLayout.EAST);
        topPanel.add(header("应用签名", Symbol.PEN, tools), BorderLayout.NORTH);

        JPanel forms = panel(null);
        forms.setLayout(new BoxLayout(forms, BoxLayout.Y_AXIS));
        forms.add(packageCard());
        forms.add(Box.createVerticalStrut(14));
        forms.add(certificateCard());
        JPanel body = new JPanel(new BorderLayout(0, 14)) {
            @Override
            public Dimension getPreferredSize() {
                // 文件路径和项目名再长也不应将右侧按钮挤出视口。
                return new Dimension(0, super.getPreferredSize().height);
            }
        };
        body.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        body.add(forms, BorderLayout.NORTH);
        body.add(logCard(), BorderLayout.CENTER);
        JScrollPane scroll = new JScrollPane(body, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        themed(scroll.getViewport(), () -> scroll.getViewport().setBackground(color("background")));
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(28);
        topPanel.add(scroll, BorderLayout.CENTER);
        topPanel.add(actions(), BorderLayout.SOUTH);
        return topPanel;
    }

    private void showThemes(JButton button) {
        javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
        for (UiTheme.Preset option : UiTheme.Preset.values()) {
            javax.swing.JRadioButtonMenuItem item = new javax.swing.JRadioButtonMenuItem(option.title, option == preset);
            item.addActionListener(event -> {
                if (option == preset) return;
                preset = option;
                UiTheme.apply(states == null ? null : states.themeSettings(), option);
                if (states != null) states.setPreset(option.name());
                button.setToolTipText(option.title);
                JFrame frame = (JFrame) SwingUtilities.getWindowAncestor(topPanel);
                SwingUtilities.updateComponentTreeUI(frame);
                ((DefaultCaret) loggingTA.getCaret()).setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);
                frame.setIconImages(Arrays.asList(iconImage(16), iconImage(32), iconImage(48), iconImage(128)));
                if (historyWindow != null) historyWindow.refreshTheme();
            });
            menu.add(item);
        }
        menu.show(button, button.getWidth() - menu.getPreferredSize().width, button.getHeight());
    }

    private JPanel packageCard() {
        JPanel box = card(new BorderLayout(0, 12));
        box.add(section("安装包", Symbol.BOX), BorderLayout.NORTH);
        JPanel fields = panel(new GridLayout(0, 1, 0, 10));
        themed(projectStatus, () -> projectStatus.setForeground(color("muted")));
        projectStatus.setFont(projectStatus.getFont().deriveFont(13f));
        projectStatus.setToolTipText(projectStatus.getText());
        projectStatus.addPropertyChangeListener("text", event -> projectStatus.setToolTipText(projectStatus.getText()));
        projectSelector.setPreferredSize(new Dimension(188, 36));
        projectSelector.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(javax.swing.JList<?> list, Object value,
                                                            int index, boolean selected, boolean focus) {
                return super.getListCellRendererComponent(list, AUTO_PROJECT.equals(value)
                        ? "自动匹配" : value, index, selected, focus);
            }
        });
        JPanel project = panel(new BorderLayout(12, 0));
        project.add(projectSelector, BorderLayout.WEST);
        project.add(projectStatus, BorderLayout.CENTER);
        fields.add(field("签名项目", project, null));
        inPathTF.putClientProperty("JTextField.placeholderText", "选择 APK 或 AAB 文件");
        outPathTF.putClientProperty("JTextField.placeholderText", "选择安装包后自动填入输出路径");
        channelPathTF.putClientProperty("JTextField.placeholderText", "可选，选择 TXT 文件生成多渠道包");
        inBtn.setText("选择安装包");
        channelBtn.setText("选择清单");
        fields.add(field("输入文件", inPathTF, inBtn));
        fields.add(field("输出路径", outPathTF, null));
        fields.add(field("渠道清单", channelPathTF, channelBtn));
        box.add(fields, BorderLayout.CENTER);
        return box;
    }

    private JPanel certificateCard() {
        JPanel box = card(new BorderLayout(0, 12));
        JPanel heading = panel(new BorderLayout());
        heading.add(section("签名配置", Symbol.KEY), BorderLayout.WEST);
        savePwCheckBox.setOpaque(false);
        heading.add(savePwCheckBox, BorderLayout.EAST);
        box.add(heading, BorderLayout.NORTH);

        JPanel fields = panel(new BorderLayout(0, 10));
        ksPathTF.putClientProperty("JTextField.placeholderText", "选择 KeyStore 文件");
        ksBtn.setText("选择密钥库");
        fields.add(field("密钥库", ksPathTF, ksBtn), BorderLayout.NORTH);
        JPanel keys = panel(new GridLayout(1, 3, 12, 0));
        ksPassPF.putClientProperty("JTextField.placeholderText", "输入密钥库密码");
        keyPassPF.putClientProperty("JTextField.placeholderText", "默认同密钥库密码");
        keyAliasCB.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(javax.swing.JList<?> list, Object value,
                                                            int index, boolean selected, boolean focus) {
                return super.getListCellRendererComponent(list, AUTO_KEY_ALIAS.equals(value)
                        ? "自动选择" : value, index, selected, focus);
            }
        });
        keys.add(credential("密钥库密码", ksPassPF));
        keys.add(credential("证书别名", keyAliasCB));
        keys.add(credential("证书密码", keyPassPF));
        fields.add(keys, BorderLayout.CENTER);

        JPanel schemes = panel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        JCheckBox[] options = {v1SigningEnabledCheckBox, v2SigningEnabledCheckBox,
                v3SigningEnabledCheckBox, v4SigningEnabledCheckBox};
        for (int i = 0; i < options.length; i++) {
            JCheckBox option = options[i];
            option.setText("V" + (i + 1));
            option.setOpaque(false);
            schemes.add(option);
            schemes.add(Box.createHorizontalStrut(16));
        }
        v1SigningEnabledCheckBox.setToolTipText("AAB 需保留 V1，并关闭 V3 和 V4");
        v2SigningEnabledCheckBox.setToolTipText("多渠道打包需要启用 V2");
        JPanel row = field("签名方案", schemes, null);
        themed(row, () -> row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, color("border")),
                BorderFactory.createEmptyBorder(9, 0, 0, 0))));
        fields.add(row, BorderLayout.SOUTH);
        box.add(fields, BorderLayout.CENTER);
        return box;
    }

    private static JLabel section(String text, Symbol symbol) {
        JLabel title = label(text, 16, true, "foreground");
        title.setIcon(icon(symbol));
        title.setIconTextGap(9);
        return title;
    }

    private static JPanel field(String title, JComponent editor, JButton browse) {
        JPanel row = panel(new BorderLayout(12, 0));
        JLabel name = label(title, 14, false, "foreground");
        name.setLabelFor(editor);
        name.setPreferredSize(new Dimension(68, name.getPreferredSize().height));
        row.add(name, BorderLayout.WEST);
        row.add(editor, BorderLayout.CENTER);
        if (browse != null) {
            browse.setIcon(icon(Symbol.FOLDER));
            browse.setIconTextGap(6);
            browse.setMargin(new Insets(5, 9, 5, 9));
            Dimension size = browse.getPreferredSize();
            int width = Math.max(size.width, browse.getFontMetrics(browse.getFont()).stringWidth("选择安装包")
                    + browse.getIcon().getIconWidth() + browse.getIconTextGap() + 42);
            browse.setPreferredSize(new Dimension(width, Math.max(38, size.height)));
            row.add(browse, BorderLayout.EAST);
        }
        return row;
    }

    private static JPanel credential(String title, JComponent editor) {
        JPanel field = panel(new BorderLayout(0, 6));
        JLabel name = label(title, 13, false, "muted");
        name.setLabelFor(editor);
        field.add(name, BorderLayout.NORTH);
        field.add(editor, BorderLayout.CENTER);
        return field;
    }

    private JPanel logCard() {
        JPanel box = card(new BorderLayout(0, 10));
        box.add(section("运行日志", Symbol.LOG), BorderLayout.NORTH);
        themed(loggingTA, () -> loggingTA.setForeground(color("muted")));
        loggingTA.setFont(loggingTA.getFont().deriveFont(13f));
        JScrollPane log = new JScrollPane(loggingTA);
        log.setBorder(BorderFactory.createEmptyBorder());
        log.setPreferredSize(new Dimension(0, 76));
        box.add(log, BorderLayout.CENTER);
        return box;
    }

    private JPanel actions() {
        JPanel bar = panel(new BorderLayout(12, 0));
        bar.setOpaque(true);
        themed(bar, () -> {
            bar.setBackground(color("surface"));
            bar.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(1, 0, 0, 0, color("border")),
                    BorderFactory.createEmptyBorder(12, 22, 12, 22)));
        });
        JLabel status = label("就绪", 14, false, "muted");
        themed(status, () -> status.setIcon(icon(Symbol.DOT, color(signingBusy ? "accent" : "success"))));
        progressBar1.setString("就绪");
        progressBar1.setStringPainted(false);
        progressBar1.setPreferredSize(new Dimension(0, 4));
        progressBar1.addPropertyChangeListener("string", event -> {
            status.setText(progressBar1.getString());
            status.setIcon(icon(Symbol.DOT, color(signingBusy ? "accent" : "success")));
        });
        JPanel progress = panel(new BorderLayout(0, 3));
        progress.add(status, BorderLayout.CENTER);
        progress.add(progressBar1, BorderLayout.SOUTH);
        bar.add(progress, BorderLayout.CENTER);
        signBtn.setText("开始签名");
        themed(signBtn, () -> {
            primary(signBtn);
            signBtn.setIcon(icon(Symbol.PEN, signBtn.getForeground()));
        });
        signBtn.setPreferredSize(new Dimension(150, 42));
        bar.add(signBtn, BorderLayout.EAST);
        return bar;
    }

    private void configureProjectSelector() {
        projectSelector.addItem(AUTO_PROJECT);
        projectSelector.addActionListener(event -> {
            if (projectConfigStore == null || signingBusy) {
                return;
            }
            if (projectSelector.getSelectedIndex() == 0) {
                clearProjectSelection();
                projectStatus.setText("自动模式：签名前根据 APK 包名匹配配置");
            } else {
                SignerConfigBean project = projectConfigStore.findByProjectName(
                        (String) projectSelector.getSelectedItem());
                if (project != null) {
                    applyProject(project);
                }
            }
        });
    }

    private void configureActions() {
        inBtn.addActionListener(event -> showChooseAppFileDialog());
        ksBtn.addActionListener(event -> showKeystoreFileDialog());
        channelBtn.addActionListener(event -> showChannelFileDialog());
        signBtn.addActionListener(event -> onSubmitClick());
    }

    private void configureKeyAliasSelector() {
        resetKeyAliasOptions();
        keyAliasCB.addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent event) {
                loadKeyAliases();
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent event) {
                // No action is required when the list closes.
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent event) {
                // No action is required when selection is canceled.
            }
        });
    }

    private void loadKeyAliases() {
        char[] password = ksPassPF.getPassword();
        try {
            byte[] keyStoreBytes = Files.readAllBytes(Paths.get(ksPathTF.getText()));
            Set<String> passwords = Collections.singleton(new String(password));
            KeyStore keyStore = ApkSigns.loadKeyStore(keyStoreBytes, passwords);
            if (keyStore == null) {
                return;
            }

            resetKeyAliasOptions();
            Enumeration<String> aliases = keyStore.aliases();
            while (aliases.hasMoreElements()) {
                keyAliasCB.addItem(aliases.nextElement());
            }
            keyAliasCB.setSelectedItem(AUTO_KEY_ALIAS);
        } catch (Exception exception) {
            log("无法读取 KeyStore 别名: " + exception.getMessage());
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private void resetKeyAliasOptions() {
        keyAliasCB.removeAllItems();
        keyAliasCB.addItem(AUTO_KEY_ALIAS);
        keyAliasCB.setSelectedItem(AUTO_KEY_ALIAS);
    }

    private void configureLogging() {
        DefaultCaret caret = (DefaultCaret) loggingTA.getCaret();
        caret.setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);
        JTextAreaOutputStream.hijack(loggingTA);
    }

    private void applyReadOnlyState() {
        boolean editable = !readOnly && !signingBusy;
        savePwCheckBox.setEnabled(editable);
        channelBtn.setEnabled(editable);
        channelPathTF.setEnabled(editable);
        inBtn.setEnabled(!signingBusy);
        inPathTF.setEnabled(false);
        outPathTF.setEnabled(editable);
        ksBtn.setEnabled(editable);
        ksPathTF.setEnabled(editable);
        keyAliasCB.setEnabled(editable);
        ksPassPF.setEnabled(editable);
        keyPassPF.setEnabled(editable);
        v1SigningEnabledCheckBox.setEnabled(editable);
        v2SigningEnabledCheckBox.setEnabled(editable);
        v3SigningEnabledCheckBox.setEnabled(editable);
        v4SigningEnabledCheckBox.setEnabled(editable);
        projectSelector.setEnabled(!signingBusy);
    }

    private File chooseFile(Component parent, JTextField pathField, String description,
            String... extensions) {
        String path = pathField.getText().trim();
        File initialPath = path.isEmpty() ? null : new File(path);
        Set<String> historyApkPaths = signingHistoryStore == null
                ? Collections.emptySet()
                : signingHistoryStore.historyApkPathKeys();
        List<File> previousInputs = new ArrayList<>();
        if (pathField == inPathTF && signingHistoryStore != null) {
            for (SigningHistoryStore.Record record : signingHistoryStore.records()) {
                previousInputs.add(new File(record.path()));
            }
        }
        return FileChooserDialog.chooseFile(
                parent, initialPath, description, historyApkPaths, states, previousInputs, extensions);
    }

    private void showChooseAppFileDialog() {
        File selected = chooseFile(inBtn, inPathTF, "*.apk, *.aab", ".apk", ".aab");
        if (selected != null) {
            setInput(selected);
            onSubmitClick();
        }
    }

    private void showKeystoreFileDialog() {
        File selected = chooseFile(ksBtn, ksPathTF,
                "*.ks, *.keystore, *.p12, *.pfx, *.jks",
                ".ks", ".keystore", ".p12", ".pfx", ".jks");
        if (selected != null) {
            ksPathTF.setText(selected.getAbsolutePath());
        }
    }

    private void showChannelFileDialog() {
        File selected = chooseFile(channelBtn, channelPathTF, "*.txt", ".txt");
        if (selected != null) {
            channelPathTF.setText(selected.getAbsolutePath());
        }
    }

    private void onSubmitClick() {
        if (signingBusy) {
            return;
        }
        if (inPathTF.getText().trim().isEmpty()
                || !Files.isRegularFile(new File(inPathTF.getText()).toPath())) {
            JOptionPane.showMessageDialog(topPanel, "请先选择有效的 APK 或 AAB 文件");
            return;
        }
        if (projectSelector.getSelectedIndex() == 0) {
            matchProjectAndSign();
        } else if (activeProject != null) {
            submitSigningRequest();
        } else {
            JOptionPane.showMessageDialog(topPanel, "请先配置并选择签名项目");
        }
    }

    /** 包名读取在后台执行；无匹配或存在歧义时禁止沿用上一次的证书。 */
    private void matchProjectAndSign() {
        if (projectConfigStore == null || projectConfigStore.projects().isEmpty()) {
            JOptionPane.showMessageDialog(topPanel, "未加载项目配置，请检查 cfg.properties");
            return;
        }
        final Path input = Paths.get(inPathTF.getText());
        final String idleText = progressBar1.getString();
        clearProjectSelection();
        setSigningInProgress(true, idleText);
        progressBar1.setString("识别 APK 包名...");
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return ApkPackageReader.readPackageName(input);
            }

            @Override
            protected void done() {
                setSigningInProgress(false, idleText);
                try {
                    String packageName = get();
                    List<SignerConfigBean> matches = projectConfigStore.matchPackageName(packageName);
                    if (matches.size() != 1) {
                        projectStatus.setText("包名：" + packageName + "，匹配项目数：" + matches.size());
                        JOptionPane.showMessageDialog(topPanel, matches.isEmpty()
                                ? "包名 " + packageName + " 没有对应配置，请手动选择签名项目"
                                : "包名 " + packageName + " 对应多个项目，请手动指定签名项目");
                        return;
                    }
                    applyProject(matches.get(0));
                    submitSigningRequest();
                } catch (Exception exception) {
                    projectStatus.setText("包名识别失败，请手动选择签名项目");
                    JOptionPane.showMessageDialog(topPanel,
                            "无法识别包名，请确认 APK 有效；AAB 请手动选择签名项目",
                            "项目识别失败", JOptionPane.WARNING_MESSAGE);
                }
            }
        }.execute();
    }

    private void submitSigningRequest() {
        SigningRequest request;
        try {
            request = createSigningRequest();
        } catch (RuntimeException exception) {
            JOptionPane.showMessageDialog(topPanel, "签名参数无效: " + exception.getMessage(),
                    "参数错误", JOptionPane.ERROR_MESSAGE);
            return;
        }

        if (!confirmOverwrite(request)) {
            return;
        }

        saveLocalConfig(request);
        loggingTA.setText("");
        setSigningInProgress(true, request.originalProgressText);
        signingExecutor.submit(() -> executeSigning(request));
    }

    private SigningRequest createSigningRequest() {
        if (activeProject == null || ksPathTF.getText().trim().isEmpty()) {
            throw new IllegalArgumentException("当前项目未配置 KeyStore");
        }
        if (!Files.isRegularFile(Paths.get(ksPathTF.getText().trim()))) {
            throw new IllegalArgumentException("KeyStore 文件不存在，请检查项目配置");
        }
        if (outPathTF.getText().trim().isEmpty()) {
            throw new IllegalArgumentException("请选择输出路径");
        }
        Path inputPath = Paths.get(inPathTF.getText().trim());
        Path outputPath = Paths.get(outPathTF.getText().trim());
        Path keyStorePath = Paths.get(ksPathTF.getText().trim());
        String channelListValue = channelPathTF.getText().trim();
        Path channelListPath = channelListValue.isEmpty() ? null : Paths.get(channelListValue);
        String keyStorePassword = new String(ksPassPF.getPassword());
        String keyPassword = new String(keyPassPF.getPassword());
        String selectedAlias = (String) keyAliasCB.getSelectedItem();
        String keyAlias = selectedAlias == null ? AUTO_KEY_ALIAS : selectedAlias;
        SigningOptions signingOptions = new SigningOptions(v1SigningEnabledCheckBox.isSelected(),
                v2SigningEnabledCheckBox.isSelected(), v3SigningEnabledCheckBox.isSelected(),
                v4SigningEnabledCheckBox.isSelected());
        signingOptions.validate(SignWorker.isAab(inputPath), channelListPath != null);

        return new SigningRequest(inputPath, outputPath, keyStorePath, channelListPath,
                inputFileName, keyStorePassword, keyPassword, keyAlias, progressBar1.getString(),
                activeProject.getApplicationPackageName(), activeProject.getProjectName(), signingOptions);
    }

    private boolean confirmOverwrite(SigningRequest request) {
        if (request.hasChannelList()) {
            Path outputDirectory = CommandLine.detectOutDir(request.outputPath.toString());
            return !Files.exists(outputDirectory) || JOptionPane.YES_OPTION == JOptionPane.showConfirmDialog(
                    topPanel,
                    "多渠道输出APK目录已经存在，是否覆盖:\n" + outputDirectory,
                    "输出APK已经存在，是否覆盖",
                    JOptionPane.YES_NO_OPTION);
        }

        return !(Files.exists(request.outputPath) || Files.exists(ApkSigns.v4SignaturePath(request.outputPath)))
                || JOptionPane.YES_OPTION == JOptionPane.showConfirmDialog(
                topPanel,
                "输出文件或其 V4 签名已存在，是否覆盖:\n" + request.outputPath,
                "输出APK已经存在，是否覆盖",
                JOptionPane.YES_NO_OPTION);
    }

    /** 仅更新当前项目，保留数组中其他项目及当前项目的扩展字段。 */
    private void saveLocalConfig(SigningRequest request) {
        if (readOnly || projectConfigStore == null || activeProject == null) {
            return;
        }
        SignerConfigBean updated = new SignerConfigBean(activeProject.toProperties());
        updated.setKs(request.keyStorePath.toString());
        updated.setIn(parentPath(request.inputPath));
        updated.setKsKeyAlias(request.keyAlias);
        updated.setInFilename("");
        updated.setOut(parentPath(request.outputPath));
        updated.setChannelList(request.channelListPath == null ? "" : request.channelListPath.toString());
        updated.setSigningOptions(request.signingOptions);
        updated.setKsPass(savePwCheckBox.isSelected() ? request.keyStorePassword : "");
        updated.setKeyPass(savePwCheckBox.isSelected() ? request.keyPassword : "");
        try {
            projectConfigStore.update(updated);
            activeProject = updated;
        } catch (IOException | RuntimeException exception) {
            log("保存配置失败: " + exception.getMessage());
        }
    }

    private static String parentPath(Path path) {
        Path parent = path.toAbsolutePath().getParent();
        return parent == null ? path.toString() : parent.toString();
    }

    private void executeSigning(SigningRequest request) {
        List<Path> generatedOutputs = new ArrayList<>();
        try {
            int result;
            Path actualOutputPath;
            if (request.hasChannelList()) {
                actualOutputPath = CommandLine.detectOutDir(request.outputPath.toString());
                result = SignWorker.signChannelApk(
                        request.inputPath,
                        request.inputFileName,
                        actualOutputPath,
                        request.channelListPath,
                        request.keyStorePath,
                        request.keyStorePassword,
                        request.keyAlias,
                        request.keyPassword, request.applicationPackageName, request.signingOptions,
                        generatedOutputs::add);
            } else {
                actualOutputPath = request.outputPath;
                result = SignWorker.signApk(
                        request.inputPath,
                        actualOutputPath,
                        request.keyStorePath,
                        request.keyStorePassword,
                        request.keyAlias,
                        request.keyPassword, request.applicationPackageName, request.signingOptions);
                if (result == 0) {
                    generatedOutputs.add(actualOutputPath);
                    if (request.signingOptions.isV4Enabled()) {
                        generatedOutputs.add(ApkSigns.v4SignaturePath(actualOutputPath));
                    }
                }
            }

            recordSigningResult(request.inputPath, result == 0, request.projectName,
                    generatedOutputs);
            Path completedOutputPath = actualOutputPath;
            SwingUtilities.invokeLater(() -> showSigningResult(request, completedOutputPath, result));
        } catch (Exception exception) {
            recordSigningResult(request.inputPath, false, request.projectName, generatedOutputs);
            log("签名失败: " + exception.getMessage());
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(
                    topPanel, "签名失败: " + exception.getMessage(), "签名结果", JOptionPane.ERROR_MESSAGE));
        } finally {
            SwingUtilities.invokeLater(() -> setSigningInProgress(false, request.originalProgressText));
        }
    }

    private void showSigningResult(SigningRequest request, Path outputPath, int result) {
        if (result != 0) {
            JOptionPane.showMessageDialog(topPanel,
                    request.hasChannelList() ? "多渠道失败" : "签名失败",
                    "签名结果",
                    JOptionPane.ERROR_MESSAGE);
            return;
        }

        if (request.hasChannelList()) {
            JOptionPane.showMessageDialog(topPanel, "多渠道成功, 输出APK文件夹\n" + outputPath);
            return;
        }

        int choice = JOptionPane.showConfirmDialog(topPanel,
                "签名成功, 输出APK\n" + outputPath + (request.signingOptions.isV4Enabled()
                        ? "\nV4 签名：" + ApkSigns.v4SignaturePath(outputPath) : ""),
                "签名结果",
                JOptionPane.YES_NO_OPTION);
        if (choice == JOptionPane.YES_OPTION && outputPath.toFile().getParent() != null) {
            Tools.openDir(topPanel, outputPath.toFile().getParent());
        }
    }

    private void setSigningInProgress(boolean signing, String idleText) {
        signingBusy = signing;
        signBtn.setEnabled(!signing);
        applyReadOnlyState();
        progressBar1.setIndeterminate(signing);
        progressBar1.setString(signing ? "正在签名…" : idleText);
    }

    private void initializeSigningHistory() {
        try {
            signingHistoryStore = new SigningHistoryStore(
                    getHistoryPath());
        } catch (IOException | RuntimeException exception) {
            log("读取签名历史失败: " + exception.getMessage());
        }
    }

    private void recordSigningResult(Path inputPath, boolean successful, String projectName,
            List<Path> outputFiles) {
        if (signingHistoryStore == null) {
            return;
        }
        try {
            signingHistoryStore.add(inputPath, successful, projectName, outputFiles);
            SwingUtilities.invokeLater(this::refreshHistoryWindow);
        } catch (IOException | RuntimeException exception) {
            log("保存签名历史失败: " + exception.getMessage());
        }
    }

    private void refreshHistoryWindow() {
        if (historyWindow == null || signingHistoryStore == null) {
            return;
        }
        historyWindow.setRecords(signingHistoryStore.records());
    }

    private void log(String message) {
        if (loggingTA == null) {
            System.out.println(message);
            return;
        }

        Runnable appendMessage = () -> {
            if (loggingTA.getDocument().getLength() > 0) {
                loggingTA.append(System.lineSeparator());
            }
            loggingTA.append(message);
        };
        if (SwingUtilities.isEventDispatchThread()) {
            appendMessage.run();
        } else {
            SwingUtilities.invokeLater(appendMessage);
        }
    }

    private void loadLocalConfig() {
        try {
            Path configFile = getConfigPath();
            projectConfigStore = new ProjectConfigStore(configFile);
            for (SignerConfigBean project : projectConfigStore.projects()) {
                projectSelector.addItem(project.getProjectName());
            }
            if (!projectConfigStore.projects().isEmpty()) {
                inPathTF.setText(projectConfigStore.projects().get(0).getIn());
            }
            projectStatus.setText("已加载 " + projectConfigStore.projects().size() + " 个项目，自动按 APK 包名匹配");
        } catch (IOException | RuntimeException exception) {
            log("读取配置失败: " + exception.getMessage());
            projectStatus.setText("项目配置加载失败，请检查 cfg.properties");
        }
    }

    private void clearProjectSelection() {
        activeProject = null;
        readOnly = false;
        ksPathTF.setText("");
        ksPassPF.setText("");
        keyPassPF.setText("");
        channelPathTF.setText("");
        applySigningOptions(SigningOptions.DEFAULT);
        resetKeyAliasOptions();
        applyReadOnlyState();
    }

    private void applyProject(SignerConfigBean project) {
        activeProject = project;
        readOnly = project.isReadOnly();
        ksPathTF.setText(project.getKs());
        ksPassPF.setText(project.getKsPass());
        keyPassPF.setText(project.getKeyPass());
        channelPathTF.setText(project.getChannelList());
        applySigningOptions(project.getSigningOptions());
        resetKeyAliasOptions();
        if (!project.getKsKeyAlias().isEmpty() && !AUTO_KEY_ALIAS.equals(project.getKsKeyAlias())) {
            keyAliasCB.addItem(project.getKsKeyAlias());
            keyAliasCB.setSelectedItem(project.getKsKeyAlias());
        }
        savePwCheckBox.setSelected(!project.getKsPass().isEmpty() || !project.getKeyPass().isEmpty());
        File input = new File(inPathTF.getText());
        if (input.isFile()) {
            configureOutputPath(input);
        } else {
            inPathTF.setText(project.getIn());
            outPathTF.setText(project.getOut());
        }
        projectStatus.setText((readOnly ? "只读项目  ·  " : "") + project.getProjectName()
                + "  ·  " + project.getApplicationPackageName());
        applyReadOnlyState();
    }

    private void setInput(File file) {
        setInput(file, null);
    }

    private void applySigningOptions(SigningOptions options) {
        v1SigningEnabledCheckBox.setSelected(options.isV1Enabled());
        v2SigningEnabledCheckBox.setSelected(options.isV2Enabled());
        v3SigningEnabledCheckBox.setSelected(options.isV3Enabled());
        v4SigningEnabledCheckBox.setSelected(options.isV4Enabled());
    }

    private void setInput(File file, String configuredFileName) {
        inputFileName = configuredFileName == null || configuredFileName.isEmpty()
                ? file.getName()
                : configuredFileName;
        inPathTF.setText(file.getAbsolutePath());
        configureOutputPath(file);
    }

    private void configureOutputPath(File input) {
        String outputName = deriveOutputFileName(input.getName());
        if (activeProject == null || activeProject.getOut().isEmpty()) {
            outPathTF.setText(new File(input.getParent(), outputName).toString());
            return;
        }
        Path configured = Paths.get(activeProject.getOut());
        String lowerName = configured.toString().toLowerCase(java.util.Locale.ROOT);
        boolean outputFile = lowerName.endsWith(".apk") || lowerName.endsWith(".aab");
        outPathTF.setText((outputFile && !Files.isDirectory(configured)
                ? configured : configured.resolve(outputName)).toString());
    }

    /** 根据加固产物的命名规则生成签名后的文件名。 */
    static String deriveOutputFileName(String inputName) {
        int extensionIndex = inputName.lastIndexOf('.');
        if (extensionIndex < 0) {
            return inputName;
        }

        String extension = inputName.substring(extensionIndex);
        String outputName = inputName;
        outputName = outputName.replaceFirst("未加固_", "");
        if (outputName.startsWith("dx_unsigned")) {
            outputName = "正式" + outputName.substring("dx_unsigned".length());
        }

        int jiaguMarker = outputName.indexOf("_jiagu");
        if (jiaguMarker >= 0) {
            outputName = outputName.substring(0, Math.max(0, jiaguMarker - 4)) + extension;
        }

        int unsignedMarker = outputName.indexOf("_unsign");
        if (unsignedMarker >= 0) {
            outputName = outputName.substring(0, unsignedMarker) + extension;
        }

        int stemEnd = outputName.length() - extension.length();
        String stem = outputName.substring(0, stemEnd);
        outputName = stem.replaceFirst("_protected(?:\\.\\d+)?(?=_|$)", "") + extension;

        return outputName;
    }

    private Path getConfigPath() throws IOException {
        Path directory = applicationRoot.isEmpty() ? getHistoryPath().getParent()
                : Paths.get(applicationRoot).toAbsolutePath().normalize();
        Path config = directory.resolve(CONFIG_FILE_NAME);
        Path legacyConfig = directory.resolve(CONFIG_DIRECTORY).resolve(CONFIG_FILE_NAME);
        return !Files.exists(config) && Files.isRegularFile(legacyConfig) ? legacyConfig : config;
    }

    /**
     * Resolves the history file beside the running JAR, with an IDE-friendly
     * fallback.
     */
    private static Path getHistoryPath() {
        try {
            if (UX.class.getProtectionDomain().getCodeSource() != null) {
                Path codeLocation = Paths.get(
                        UX.class.getProtectionDomain().getCodeSource().getLocation().toURI());
                if (Files.isRegularFile(codeLocation) && codeLocation.getParent() != null) {
                    return codeLocation.getParent().resolve(HISTORY_FILE_NAME);
                }
            }
        } catch (URISyntaxException | RuntimeException exception) {
            System.err.println("无法定位运行中的 JAR，将使用应用目录保存历史: " + exception.getMessage());
        }

        Path fallbackDirectory = applicationRoot.isEmpty()
                ? Paths.get("").toAbsolutePath()
                : Paths.get(applicationRoot).toAbsolutePath();
        if (Files.isRegularFile(fallbackDirectory) && fallbackDirectory.getParent() != null) {
            fallbackDirectory = fallbackDirectory.getParent();
        }
        return fallbackDirectory.normalize().resolve(HISTORY_FILE_NAME);
    }

    /**
     * 从界面线程传递给签名线程的不可变参数快照。
     */
    private static final class SigningRequest {
        private final Path inputPath;
        private final Path outputPath;
        private final Path keyStorePath;
        private final Path channelListPath;
        private final String inputFileName;
        private final String keyStorePassword;
        private final String keyPassword;
        private final String keyAlias;
        private final String originalProgressText;
        private final String applicationPackageName;
        private final String projectName;
        private final SigningOptions signingOptions;

        private SigningRequest(Path inputPath, Path outputPath, Path keyStorePath, Path channelListPath,
                String inputFileName, String keyStorePassword, String keyPassword,
                String keyAlias, String originalProgressText, String applicationPackageName,
                               String projectName, SigningOptions signingOptions) {
            this.inputPath = inputPath;
            this.outputPath = outputPath;
            this.keyStorePath = keyStorePath;
            this.channelListPath = channelListPath;
            this.inputFileName = inputFileName;
            this.keyStorePassword = keyStorePassword;
            this.keyPassword = keyPassword;
            this.keyAlias = keyAlias;
            this.originalProgressText = originalProgressText;
            this.applicationPackageName = applicationPackageName;
            this.projectName = projectName;
            this.signingOptions = signingOptions;
        }

        private boolean hasChannelList() {
            return channelListPath != null;
        }
    }

    {
        // GUI initializer generated by IntelliJ IDEA GUI Designer
        // >>> IMPORTANT!! <<<
        // DO NOT EDIT OR ADD ANY CODE HERE!
        $$$setupUI$$$();
    }

    /**
     * Method generated by IntelliJ IDEA GUI Designer
     * >>> IMPORTANT!! <<<
     * DO NOT edit this method OR call it in your code!
     *
     * @noinspection ALL
     */
    private void $$$setupUI$$$() {
        topPanel = new JPanel();
        topPanel.setLayout(new GridLayoutManager(3, 1, new Insets(5, 5, 5, 5), -1, -1));
        tabbedPane1 = new JTabbedPane();
        topPanel.add(tabbedPane1,
                new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null,
                        new Dimension(200, 200), null, 0, false));
        final JPanel panel1 = new JPanel();
        panel1.setLayout(new GridLayoutManager(6, 3, new Insets(0, 0, 0, 0), -1, -1));
        tabbedPane1.addTab("Apk签名 & 多渠道", panel1);
        inPathTF = new JTextField();
        inPathTF.setEditable(false);
        inPathTF.setText("");
        panel1.add(inPathTF,
                new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL,
                        GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null,
                        new Dimension(150, -1), null, 0, false));
        ksPathTF = new JTextField();
        panel1.add(ksPathTF,
                new GridConstraints(1, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL,
                        GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null,
                        new Dimension(150, -1), null, 0, false));
        final JLabel label1 = new JLabel();
        label1.setText("输入apk/aab");
        panel1.add(label1, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_EAST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        inBtn = new JButton();
        inBtn.setText("1.选择输入APK");
        panel1.add(inBtn,
                new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_NONE,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                        GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label2 = new JLabel();
        label2.setText("KeyStore");
        panel1.add(label2, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_EAST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        ksBtn = new JButton();
        ksBtn.setText("2.选择KeyStore");
        panel1.add(ksBtn,
                new GridConstraints(1, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_NONE,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                        GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label3 = new JLabel();
        label3.setText("KeyStore密码");
        panel1.add(label3, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_EAST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label4 = new JLabel();
        label4.setText("3.输入KeyStore密码");
        panel1.add(label4, new GridConstraints(2, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        outPathTF = new JTextField();
        panel1.add(outPathTF,
                new GridConstraints(4, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL,
                        GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null,
                        new Dimension(150, -1), null, 0, false));
        final JLabel label5 = new JLabel();
        label5.setText("输出apk/aab");
        panel1.add(label5, new GridConstraints(4, 0, 1, 1, GridConstraints.ANCHOR_EAST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        savePwCheckBox = new JCheckBox();
        savePwCheckBox.setSelected(true);
        savePwCheckBox.setText("保存密码");
        panel1.add(savePwCheckBox,
                new GridConstraints(3, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                        GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        ksPassPF = new JPasswordField();
        panel1.add(ksPassPF,
                new GridConstraints(2, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL,
                        GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null,
                        new Dimension(150, -1), null, 0, false));
        channelPathTF = new JTextField();
        panel1.add(channelPathTF,
                new GridConstraints(5, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL,
                        GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null,
                        new Dimension(150, -1), null, 0, false));
        final JLabel label6 = new JLabel();
        label6.setText("渠道清单[可选]");
        panel1.add(label6, new GridConstraints(5, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        channelBtn = new JButton();
        channelBtn.setText("选择渠道清单");
        panel1.add(channelBtn,
                new GridConstraints(5, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                        GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JPanel panel2 = new JPanel();
        panel2.setLayout(new GridLayoutManager(6, 4, new Insets(0, 0, 0, 0), -1, -1));
        tabbedPane1.addTab("高级", panel2);
        keyAliasCB = new JComboBox<>();
        panel2.add(keyAliasCB,
                new GridConstraints(1, 1, 1, 3, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL,
                        GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0,
                        false));
        final JLabel label7 = new JLabel();
        label7.setText("KeyAlias");
        panel2.add(label7, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        keyPassPF = new JPasswordField();
        panel2.add(keyPassPF,
                new GridConstraints(2, 1, 1, 3, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL,
                        GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null,
                        new Dimension(150, -1), null, 0, false));
        final JLabel label8 = new JLabel();
        label8.setText("证书密码");
        panel2.add(label8, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label9 = new JLabel();
        label9.setText("<html>如果 KeyStore 包含多个证书，<br>或证书密码与 KeyStore 密码不同，请设置下列参数。</html>");
        panel2.add(label9, new GridConstraints(0, 1, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        v2SigningEnabledCheckBox = new JCheckBox();
        v2SigningEnabledCheckBox.setSelected(true);
        v2SigningEnabledCheckBox.setText("--v2-signing-enabled");
        panel2.add(v2SigningEnabledCheckBox,
                new GridConstraints(3, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                        GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        v1SigningEnabledCheckBox = new JCheckBox();
        v1SigningEnabledCheckBox.setSelected(true);
        v1SigningEnabledCheckBox.setText("--v1-signing-enabled");
        panel2.add(v1SigningEnabledCheckBox,
                new GridConstraints(3, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                        GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        v3SigningEnabledCheckBox = new JCheckBox();
        v3SigningEnabledCheckBox.setText("--v3-signing-enabled");
        v3SigningEnabledCheckBox.setToolTipText("APK V3 签名，Android 9 及以上支持");
        panel2.add(v3SigningEnabledCheckBox,
                new GridConstraints(4, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                        GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        v4SigningEnabledCheckBox = new JCheckBox();
        v4SigningEnabledCheckBox.setText("--v4-signing-enabled");
        v4SigningEnabledCheckBox.setToolTipText("用于增量安装，生成配套 .apk.idsig；必须同时启用 V2 或 V3");
        panel2.add(v4SigningEnabledCheckBox,
                new GridConstraints(4, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                        GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel signingHelp = new JLabel();
        signingHelp.setText("<html>V4 生成配套 .apk.idsig，需同时启用 V2 或 V3。<br>多渠道需要 V2；AAB 请保留 V1，并关闭 V3/V4。</html>");
        panel2.add(signingHelp,
                new GridConstraints(5, 1, 1, 3, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                        GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JPanel panel3 = new JPanel();
        panel3.setLayout(new GridLayoutManager(1, 2, new Insets(0, 0, 0, 0), -1, -1));
        topPanel.add(panel3,
                new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null,
                        0, false));
        signBtn = new JButton();
        signBtn.setText("         4.签名         ");
        panel3.add(signBtn,
                new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_NONE,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW,
                        GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        progressBar1 = new JProgressBar();
        progressBar1.setString("点击\"4.签名\"按钮开始  >>>>");
        progressBar1.setStringPainted(true);
        panel3.add(progressBar1,
                new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL,
                        GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0,
                        false));
        final JScrollPane scrollPane1 = new JScrollPane();
        topPanel.add(scrollPane1,
                new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW,
                        GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null,
                        0, false));
        scrollPane1.setBorder(BorderFactory.createTitledBorder("运行日志"));
        loggingTA = new JTextArea();
        loggingTA.setDoubleBuffered(true);
        loggingTA.setEditable(true);
        loggingTA.setInheritsPopupMenu(true);
        loggingTA.setLineWrap(true);
        loggingTA.setText("   点击“4.签名”按钮开始签名...");
        scrollPane1.setViewportView(loggingTA);
        label1.setLabelFor(inPathTF);
        label2.setLabelFor(ksPathTF);
        label3.setLabelFor(ksPassPF);
        label4.setLabelFor(ksPassPF);
        label5.setLabelFor(outPathTF);
        label7.setLabelFor(keyAliasCB);
        label8.setLabelFor(keyPassPF);
    }

    /**
     * @noinspection ALL
     */
    public JComponent $$$getRootComponent$$$() {
        return topPanel;
    }

}
