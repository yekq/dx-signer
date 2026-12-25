package dx.signer;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.Window;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JViewport;
import javax.swing.ListSelectionModel;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.filechooser.FileSystemView;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableRowSorter;

import static dx.signer.SignerStyle.*;

/**
 * create by yekangqi
 * <hr>
 * time: 2026/09/28 18:43
 * description: 使用公开的 Swing 和 {@link FileSystemView} API 选择文件，支持路径粘贴和 APK 签名历史筛选。
 */
public final class FileChooserDialog extends JDialog {
    private static final int NAME_COLUMN = 0;
    private static final int SIZE_COLUMN = 1;
    private static final int TYPE_COLUMN = 2;
    private static final int MODIFIED_COLUMN = 3;
    private static final int CELL_PADDING = 18;

    private final FileSystemView fileSystemView = FileSystemView.getFileSystemView();
    private final FileTableModel tableModel = new FileTableModel(fileSystemView);
    private final JTable fileTable = new JTable(tableModel) {
        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (getRowCount() == 0) {
                String text = "当前目录没有符合条件的文件";
                graphics.setColor(color("muted"));
                int width = graphics.getFontMetrics().stringWidth(text);
                graphics.drawString(text, Math.max(12, (getWidth() - width) / 2), Math.max(32, getHeight() / 2));
            }
        }

        @Override
        public Component prepareRenderer(TableCellRenderer renderer, int row, int column) {
            Component component = super.prepareRenderer(renderer, row, column);
            if (isRowSelected(row)) {
                component.setForeground(getSelectionForeground());
                component.setBackground(getSelectionBackground());
            } else {
                Color disabledColor = UIManager.getColor("Label.disabledForeground");
                component.setForeground(isInSigningHistory(row)
                        ? disabledColor == null ? Color.GRAY : disabledColor
                        : getForeground());
                boolean recent = isRecentUnencryptedApk(row);
                component.setBackground(recent
                        ? blend(getBackground(), new Color(0xFFCF65))
                        : getBackground());
                if (convertColumnIndexToModel(column) == NAME_COLUMN && recent
                        && component instanceof JLabel) {
                    JLabel name = (JLabel) component;
                    name.setIcon(icon(Symbol.BOX, new Color(0xB16D05)));
                    name.setText(name.getText() + "    ·    最新未加固");
                    name.setToolTipText("该目录最近新增的未加固 APK");
                }
            }
            return component;
        }
    };
    private final JTextField addressField = new JTextField();
    private final JLabel entryCount = label("", 13, false, "muted");
    private final JCheckBox hideHistoryApksCheckBox = new JCheckBox("隐藏签名历史中的 APK", true);
    private final JCheckBox hideCustomFilesCheckBox = new JCheckBox("隐藏自定义文件", true);
    private final JButton selectButton = new JButton("选择");
    private final List<String> acceptedExtensions;
    private final Set<String> historyPathKeys;
    private final boolean choosingApk;
    private final CustomHiddenFileStore customHiddenFiles;

    private final WindowStateStore states;
    private final List<File> previousInputs;
    private File currentDirectory;
    private File selectedFile;
    private File recentUnencryptedApk;

    private FileChooserDialog(Window owner, File initialPath, String filterDescription,
                              Set<String> historyPathKeys, CustomHiddenFileStore customHiddenFiles,
                              WindowStateStore states, List<File> previousInputs, String... acceptedExtensions) {
        super(owner, "选择文件", ModalityType.APPLICATION_MODAL);
        this.acceptedExtensions = normalizeExtensions(acceptedExtensions);
        this.historyPathKeys = historyPathKeys;
        this.choosingApk = this.acceptedExtensions.contains(".apk");
        this.customHiddenFiles = customHiddenFiles;
        this.states = states;
        this.previousInputs = previousInputs;
        initializeUi(filterDescription);
        navigateToInitialPath(initialPath);
    }

    /** 打开文件选择器；取消时返回 {@code null}。 */
    public static File chooseFile(Component parent, File initialPath, String filterDescription,
                                  Set<String> historyPathKeys, String... acceptedExtensions) {
        return chooseFile(parent, initialPath, filterDescription, historyPathKeys, null,
                Collections.emptyList(), acceptedExtensions);
    }

    static File chooseFile(Component parent, File initialPath, String filterDescription,
                           Set<String> historyPathKeys, WindowStateStore states,
                           List<File> previousInputs, String... acceptedExtensions) {
        Window owner = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        CustomHiddenFileStore hiddenFiles;
        try {
            hiddenFiles = CustomHiddenFileStore.loadDefault();
        } catch (IOException exception) {
            JOptionPane.showMessageDialog(parent, "无法读取自定义隐藏列表：" + exception.getMessage(),
                    "选择文件", JOptionPane.ERROR_MESSAGE);
            return null;
        }
        FileChooserDialog dialog = new FileChooserDialog(
                owner, initialPath, filterDescription, historyPathKeys, hiddenFiles, states, previousInputs, acceptedExtensions);
        dialog.setVisible(true);
        return dialog.selectedFile;
    }

    private void initializeUi(String filterDescription) {
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout());
        String title = choosingApk ? "选择安装包" : acceptedExtensions.contains(".txt")
                ? "选择渠道清单" : "选择密钥库";
        setTitle(title);
        add(header(title, choosingApk ? Symbol.BOX : Symbol.FOLDER, entryCount), BorderLayout.NORTH);
        JPanel body = panel(new BorderLayout(0, 14));
        body.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        body.add(createAddressBar(), BorderLayout.NORTH);
        JPanel files = card(new BorderLayout(0, 10));
        files.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        JPanel filters = panel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        if (choosingApk) {
            hideHistoryApksCheckBox.setOpaque(false);
            hideHistoryApksCheckBox.addActionListener(event -> refreshDirectory());
            filters.add(hideHistoryApksCheckBox);
        }
        hideCustomFilesCheckBox.setOpaque(false);
        hideCustomFilesCheckBox.setToolTipText("取消勾选后显示已手动隐藏的文件，可右键取消隐藏");
        hideCustomFilesCheckBox.addActionListener(event -> refreshDirectory());
        filters.add(hideCustomFilesCheckBox);
        files.add(filters, BorderLayout.NORTH);
        configureTable();
        JScrollPane scroll = new JScrollPane(fileTable);
        scroll.setBorder(null);
        scroll.getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                fitNameColumn();
            }
        });
        files.add(scroll, BorderLayout.CENTER);
        body.add(files, BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);
        add(createFooter(filterDescription), BorderLayout.SOUTH);
        getRootPane().registerKeyboardAction(event -> dispose(),
                javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);

        Rectangle screen = WindowStateStore.usableBounds(getGraphicsConfiguration());
        setMinimumSize(new Dimension(Math.min(screen.width, 540), Math.min(screen.height, 380)));
        setPreferredSize(new Dimension(Math.min(1240, screen.width * 3 / 4), Math.min(840, screen.height * 3 / 4)));
        pack();
        setLocationRelativeTo(getOwner());
    }

    private JPanel createAddressBar() {
        JButton upButton = createToolbarButton(icon(Symbol.UP), "上级目录", this::navigateUp);
        JButton homeButton = createToolbarButton(icon(Symbol.HOME), "主目录", this::navigateHome);
        JButton refreshButton = createToolbarButton(icon(Symbol.REFRESH), "刷新", this::refreshDirectory);
        addressField.putClientProperty("JTextField.leadingIcon", icon(Symbol.FOLDER));
        addressField.setToolTipText("粘贴文件或目录路径后按 Enter");
        addressField.addActionListener(event -> navigateFromAddress());

        JPanel panel = panel(new BorderLayout(8, 0));
        JPanel buttons = panel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        buttons.add(upButton);
        buttons.add(homeButton);
        buttons.add(refreshButton);
        panel.add(buttons, BorderLayout.WEST);
        panel.add(addressField, BorderLayout.CENTER);
        if (choosingApk) {
            JButton recent = menuButton("最近目录");
            recent.setToolTipText("从最近使用过的安装包目录中选择");
            recent.addActionListener(event -> showDirectories(recent));
            panel.add(recent, BorderLayout.EAST);
        }
        return panel;
    }

    /** 在后台检查历史目录，避免断开的网络盘阻塞窗口。 */
    private void showDirectories(JButton button) {
        List<File> saved = states == null ? Collections.emptyList() : states.recentDirectories();
        button.setEnabled(false);
        new javax.swing.SwingWorker<List<File>, Void>() {
            @Override
            protected List<File> doInBackground() {
                return usableDirectories(saved, previousInputs);
            }

            @Override
            protected void done() {
                button.setEnabled(true);
                if (!button.isShowing()) return;
                JPopupMenu menu = new JPopupMenu();
                try {
                    for (File path : get()) {
                        JMenuItem item = new JMenuItem(path.getPath(), icon(Symbol.FOLDER));
                        item.setToolTipText(path.getPath());
                        item.addActionListener(event -> {
                            if (path.isDirectory()) {
                                loadDirectory(path);
                                rememberDirectory(path);
                            } else {
                                showPathError("目录已不可用，请重新选择");
                            }
                        });
                        menu.add(item);
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (java.util.concurrent.ExecutionException ex) {
                    showPathError("读取历史路径失败，请手动输入目录");
                    return;
                }
                if (menu.getComponentCount() == 0) {
                    menu.add("暂无可用的历史目录").setEnabled(false);
                }
                int width = Math.min(getWidth() - 42, menu.getPreferredSize().width);
                menu.setPopupSize(width, menu.getPreferredSize().height);
                menu.show(button, button.getWidth() - width, button.getHeight());
            }
        }.execute();
    }

    static List<File> usableDirectories(List<File> saved, List<File> inputs) {
        Set<File> candidates = new java.util.LinkedHashSet<>(saved);
        for (File input : inputs) {
            if (input.isAbsolute()) candidates.add(input.getParentFile());
        }
        List<File> result = new ArrayList<>();
        for (File directory : candidates) {
            if (directory != null && directory.isDirectory() && directory.canRead()) {
                result.add(directory);
                if (result.size() == 12) break;
            }
        }
        return result;
    }

    private void rememberDirectory(File path) {
        if (choosingApk && states != null) states.rememberDirectory(path);
    }

    private JButton createToolbarButton(Icon icon, String tooltip, Runnable action) {
        JButton button = new JButton(icon);
        button.setPreferredSize(new Dimension(38, 36));
        button.getAccessibleContext().setAccessibleName(tooltip);
        button.setToolTipText(tooltip);
        button.addActionListener(event -> action.run());
        return button;
    }

    private JPanel createFooter(String filterDescription) {
        JLabel filterLabel = label("文件类型    " + filterDescription, 13, false, "muted");
        filterLabel.setToolTipText(filterDescription);
        JButton cancelButton = new JButton("取消");
        cancelButton.addActionListener(event -> dispose());
        selectButton.setText(choosingApk ? "选择并签名" : "选择文件");
        primary(selectButton);
        selectButton.setPreferredSize(new Dimension(124, 40));
        cancelButton.setPreferredSize(new Dimension(88, 40));
        selectButton.setEnabled(false);
        selectButton.addActionListener(event -> approveSelection());

        JPanel actions = panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.add(cancelButton);
        actions.add(selectButton);
        JPanel footer = new JPanel(new BorderLayout(8, 0));
        footer.setBackground(color("surface"));
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, color("border")),
                BorderFactory.createEmptyBorder(12, 22, 12, 14)));
        footer.add(filterLabel, BorderLayout.CENTER);
        footer.add(actions, BorderLayout.EAST);
        return footer;
    }

    private void configureTable() {
        fileTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        fileTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        fileTable.setFillsViewportHeight(true);
        fileTable.setShowVerticalLines(false);
        fileTable.setRowHeight(Math.max(fileTable.getRowHeight(), 40));
        fileTable.setDefaultRenderer(File.class,
                new FileNameRenderer(fileSystemView, historyPathKeys));
        fileTable.setDefaultRenderer(Long.class, new FileSizeRenderer());
        fileTable.setDefaultRenderer(Date.class, new DateRenderer());

        TableRowSorter<FileTableModel> sorter = new TableRowSorter<>(tableModel);
        sorter.setSortKeys(Collections.singletonList(
                new RowSorter.SortKey(MODIFIED_COLUMN, SortOrder.DESCENDING)));
        fileTable.setRowSorter(sorter);
        fileTable.getSelectionModel().addListSelectionListener(event -> updateSelection());
        fileTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                showFileMenu(event);
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                showFileMenu(event);
            }

            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(event)) {
                    openSelectedEntry();
                }
            }
        });
        fileTable.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_ENTER) {
                    event.consume();
                    openSelectedEntry();
                } else if (event.getKeyCode() == KeyEvent.VK_BACK_SPACE) {
                    navigateUp();
                }
            }
        });
    }

    /** 根据实际右键行操作文件，兼容不同系统的弹出菜单触发时机。 */
    private void showFileMenu(MouseEvent event) {
        if (!event.isPopupTrigger()) {
            return;
        }
        int viewRow = fileTable.rowAtPoint(event.getPoint());
        if (viewRow < 0) {
            return;
        }
        fileTable.setRowSelectionInterval(viewRow, viewRow);
        File file = tableModel.getFile(fileTable.convertRowIndexToModel(viewRow));
        if (!file.isFile()) {
            return;
        }
        boolean hidden = customHiddenFiles.contains(file);
        JMenuItem action = new JMenuItem(hidden ? "取消隐藏" : "隐藏");
        action.addActionListener(ignored -> setCustomHidden(file, !hidden));
        JPopupMenu menu = new JPopupMenu();
        menu.add(action);
        menu.show(fileTable, event.getX(), event.getY());
    }

    private void setCustomHidden(File file, boolean hidden) {
        try {
            if (hidden) {
                customHiddenFiles.hide(file);
            } else {
                customHiddenFiles.unhide(file);
            }
            refreshDirectory();
            selectFile(file);
        } catch (IOException exception) {
            JOptionPane.showMessageDialog(this, "无法保存自定义隐藏列表：" + exception.getMessage(),
                    "隐藏文件", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void navigateToInitialPath(File initialPath) {
        File target = initialPath;
        if (target == null || !target.exists()) {
            target = fileSystemView.getDefaultDirectory();
        }
        if (target.isFile()) {
            File fileToSelect = target;
            loadDirectory(target.getParentFile());
            selectFile(fileToSelect);
        } else {
            loadDirectory(target);
        }
    }

    private void navigateFromAddress() {
        String rawPath = addressField.getText().trim();
        if (rawPath.length() >= 2 && rawPath.startsWith("\"") && rawPath.endsWith("\"")) {
            rawPath = rawPath.substring(1, rawPath.length() - 1);
        }
        if (rawPath.isEmpty()) {
            return;
        }
        File target = new File(rawPath);
        if (!target.exists()) {
            showPathError("路径不存在: " + rawPath);
        } else if (target.isDirectory()) {
            loadDirectory(target);
            rememberDirectory(target);
        } else if (accepts(target) && !shouldHideHistoryApk(target) && !shouldHideCustomFile(target)) {
            loadDirectory(target.getParentFile());
            selectFile(target);
        } else if (shouldHideCustomFile(target)) {
            showPathError("该文件已被自定义隐藏，请取消勾选“隐藏自定义文件”后选择");
        } else if (shouldHideHistoryApk(target)) {
            showPathError("该 APK 已在签名历史中，请取消勾选隐藏选项后选择");
        } else {
            showPathError("文件类型不符合当前过滤条件");
        }
    }

    private void navigateUp() {
        if (currentDirectory != null && currentDirectory.getParentFile() != null) {
            loadDirectory(currentDirectory.getParentFile());
        }
    }

    private void navigateHome() {
        loadDirectory(fileSystemView.getDefaultDirectory());
    }

    private void refreshDirectory() {
        if (currentDirectory != null) {
            loadDirectory(currentDirectory);
        }
    }

    private void loadDirectory(File directory) {
        if (directory == null || !directory.isDirectory()) {
            showPathError("无法打开目录");
            return;
        }
        File[] files = fileSystemView.getFiles(directory, true);
        List<File> visibleFiles = new ArrayList<>();
        for (File file : files) {
            if (isVisibleEntry(file, accepts(file), shouldHideHistoryApk(file),
                    shouldHideCustomFile(file))) {
                visibleFiles.add(file);
            }
        }
        recentUnencryptedApk = choosingApk
                ? findRecentUnencryptedApk(visibleFiles, historyPathKeys)
                : null;
        currentDirectory = directory;
        selectedFile = null;
        selectButton.setEnabled(false);
        addressField.setText(directory.getAbsolutePath());
        tableModel.setFiles(visibleFiles);
        entryCount.setText("共 " + visibleFiles.size() + " 项");
        SwingUtilities.invokeLater(this::fitColumnsToContent);
    }

    private boolean isInSigningHistory(int viewRow) {
        File file = tableModel.getFile(fileTable.convertRowIndexToModel(viewRow));
        return historyPathKeys.contains(
                SigningHistoryStore.normalizePathKey(file.getAbsolutePath()));
    }

    private boolean isRecentUnencryptedApk(int viewRow) {
        return recentUnencryptedApk != null && recentUnencryptedApk.equals(
                tableModel.getFile(fileTable.convertRowIndexToModel(viewRow)));
    }

    private boolean shouldHideHistoryApk(File file) {
        return choosingApk && hideHistoryApksCheckBox.isSelected()
                && isInSigningHistoryApk(file, historyPathKeys);
    }

    private boolean shouldHideCustomFile(File file) {
        return hideCustomFilesCheckBox.isSelected() && customHiddenFiles.contains(file);
    }

    /** 目录保持可导航；文件同时满足类型和两个独立隐藏条件才显示。 */
    static boolean isVisibleEntry(File file, boolean accepted, boolean historyHidden,
                                  boolean customHidden) {
        return file.isDirectory() || (accepted && !historyHidden && !customHidden);
    }

    static boolean isInSigningHistoryApk(File file, Set<String> historyPathKeys) {
        return file.isFile() && file.getName().toLowerCase(Locale.ROOT).endsWith(".apk")
                && historyPathKeys.contains(
                        SigningHistoryStore.normalizePathKey(file.getAbsolutePath()));
    }

    static boolean isUnencryptedApk(File file) {
        if (!file.isFile()) {
            return false;
        }
        String name = file.getName().toLowerCase(Locale.ROOT);
        if (!name.endsWith(".apk")) {
            return false;
        }
        String stem = name.substring(0, name.length() - 4);
        return !stem.startsWith("dx_unsigned")
                && !stem.endsWith("_360")
                && !stem.contains("_jiagu")
                && !stem.contains("_unsign")
                && !stem.contains("_protected");
    }

    static File findRecentUnencryptedApk(List<File> files, Set<String> historyPathKeys) {
        File newest = null;
        long newestTime = Long.MIN_VALUE;
        for (File file : files) {
            if (!isUnencryptedApk(file) || isInSigningHistoryApk(file, historyPathKeys)) {
                continue;
            }
            long createdAt = creationTime(file);
            if (createdAt > newestTime) {
                newest = file;
                newestTime = createdAt;
            }
        }
        return newest;
    }

    private static long creationTime(File file) {
        try {
            long createdAt = Files.readAttributes(file.toPath(), BasicFileAttributes.class)
                    .creationTime().toMillis();
            if (createdAt > 0) {
                return createdAt;
            }
        } catch (IOException | SecurityException ignored) {
            // 创建时间不可用时仍可按修改时间找出最新文件。
        }
        return file.lastModified();
    }

    private static Color blend(Color background, Color accent) {
        return new Color(
                (background.getRed() * 4 + accent.getRed()) / 5,
                (background.getGreen() * 4 + accent.getGreen()) / 5,
                (background.getBlue() * 4 + accent.getBlue()) / 5);
    }

    private boolean accepts(File file) {
        if (acceptedExtensions.isEmpty()) {
            return true;
        }
        String lowerCaseName = file.getName().toLowerCase(Locale.ROOT);
        for (String extension : acceptedExtensions) {
            if (lowerCaseName.endsWith(extension)) {
                return true;
            }
        }
        return false;
    }

    private void updateSelection() {
        int viewRow = fileTable.getSelectedRow();
        if (viewRow < 0) {
            selectButton.setEnabled(false);
            return;
        }
        File file = tableModel.getFile(fileTable.convertRowIndexToModel(viewRow));
        addressField.setText(file.getAbsolutePath());
        selectButton.setEnabled(file.isFile() && accepts(file));
    }

    private void openSelectedEntry() {
        int viewRow = fileTable.getSelectedRow();
        if (viewRow < 0) {
            return;
        }
        File file = tableModel.getFile(fileTable.convertRowIndexToModel(viewRow));
        if (file.isDirectory()) {
            loadDirectory(file);
            rememberDirectory(file);
        } else {
            approveSelection();
        }
    }

    private void approveSelection() {
        int viewRow = fileTable.getSelectedRow();
        File candidate = viewRow < 0
                ? new File(addressField.getText().trim())
                : tableModel.getFile(fileTable.convertRowIndexToModel(viewRow));
        if (candidate.isDirectory()) {
            loadDirectory(candidate);
        } else if (shouldHideCustomFile(candidate)) {
            showPathError("该文件已被自定义隐藏，请取消勾选“隐藏自定义文件”后选择");
        } else if (shouldHideHistoryApk(candidate)) {
            showPathError("该 APK 已在签名历史中，请取消勾选隐藏选项后选择");
        } else if (candidate.isFile() && accepts(candidate)) {
            rememberDirectory(candidate.getAbsoluteFile().getParentFile());
            selectedFile = candidate;
            dispose();
        } else {
            showPathError("请选择符合文件类型要求的文件");
        }
    }

    private void selectFile(File file) {
        int modelRow = tableModel.indexOf(file);
        if (modelRow < 0) {
            return;
        }
        int viewRow = fileTable.convertRowIndexToView(modelRow);
        fileTable.setRowSelectionInterval(viewRow, viewRow);
        fileTable.scrollRectToVisible(fileTable.getCellRect(viewRow, NAME_COLUMN, true));
    }

    private final int[] columnWidths = new int[4];

    /** 仅在目录内容变化后重新测量，拖动窗口时复用测量值并将剩余宽度留给名称。 */
    private void fitColumnsToContent() {
        JTableHeader header = fileTable.getTableHeader();
        for (int columnIndex = 0; columnIndex < fileTable.getColumnCount(); columnIndex++) {
            TableColumn column = fileTable.getColumnModel().getColumn(columnIndex);
            int width = preferredHeaderWidth(header, column);
            for (int row = 0; row < fileTable.getRowCount(); row++) {
                TableCellRenderer renderer = fileTable.getCellRenderer(row, columnIndex);
                Component component = fileTable.prepareRenderer(renderer, row, columnIndex);
                width = Math.max(width, component.getPreferredSize().width + CELL_PADDING);
            }
            columnWidths[column.getModelIndex()] = width;
        }
        fitNameColumn();
    }

    private void fitNameColumn() {
        if (!(fileTable.getParent() instanceof JViewport) || columnWidths[NAME_COLUMN] == 0) {
            return;
        }
        int extra = Math.max(0, fileTable.getParent().getWidth() - Arrays.stream(columnWidths).sum());
        for (int index = 0; index < fileTable.getColumnCount(); index++) {
            TableColumn column = fileTable.getColumnModel().getColumn(index);
            int width = columnWidths[column.getModelIndex()] + (column.getModelIndex() == NAME_COLUMN ? extra : 0);
            column.setPreferredWidth(width);
            column.setWidth(width);
        }
    }

    private static int preferredHeaderWidth(JTableHeader header, TableColumn column) {
        TableCellRenderer renderer = column.getHeaderRenderer();
        if (renderer == null) {
            renderer = header.getDefaultRenderer();
        }
        Component component = renderer.getTableCellRendererComponent(
                header.getTable(), column.getHeaderValue(), false, false, -1, column.getModelIndex());
        return component.getPreferredSize().width + CELL_PADDING;
    }

    private void showPathError(String message) {
        JOptionPane.showMessageDialog(this, message, "路径错误", JOptionPane.WARNING_MESSAGE);
        addressField.requestFocusInWindow();
        addressField.selectAll();
    }

    private static List<String> normalizeExtensions(String[] extensions) {
        List<String> normalized = new ArrayList<>();
        Arrays.stream(extensions)
                .map(extension -> extension.toLowerCase(Locale.ROOT))
                .map(extension -> extension.startsWith(".") ? extension : "." + extension)
                .forEach(normalized::add);
        return normalized;
    }

    private static final class FileTableModel extends AbstractTableModel {
        private static final String[] COLUMN_NAMES = {"名称", "大小", "类型", "修改日期"};
        private static final Class<?>[] COLUMN_TYPES = {File.class, Long.class, String.class, Date.class};
        private final FileSystemView fileSystemView;
        private List<File> files = Collections.emptyList();

        private FileTableModel(FileSystemView fileSystemView) {
            this.fileSystemView = fileSystemView;
        }

        private void setFiles(List<File> files) {
            this.files = new ArrayList<>(files);
            fireTableDataChanged();
        }

        private File getFile(int row) {
            return files.get(row);
        }

        private int indexOf(File file) {
            return files.indexOf(file);
        }

        @Override public int getRowCount() { return files.size(); }
        @Override public int getColumnCount() { return COLUMN_NAMES.length; }
        @Override public String getColumnName(int column) { return COLUMN_NAMES[column]; }
        @Override public Class<?> getColumnClass(int column) { return COLUMN_TYPES[column]; }

        @Override
        public Object getValueAt(int row, int column) {
            File file = files.get(row);
            switch (column) {
                case NAME_COLUMN: return file;
                case SIZE_COLUMN: return file.isDirectory() ? null : file.length();
                case TYPE_COLUMN: return fileSystemView.getSystemTypeDescription(file);
                case MODIFIED_COLUMN: return new Date(file.lastModified());
                default: throw new IllegalArgumentException("Unknown column: " + column);
            }
        }
    }

    private static final class FileNameRenderer extends DefaultTableCellRenderer {
        private final FileSystemView fileSystemView;
        private final Set<String> historyPathKeys;

        private FileNameRenderer(FileSystemView fileSystemView, Set<String> historyPathKeys) {
            this.fileSystemView = fileSystemView;
            this.historyPathKeys = historyPathKeys;
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focused, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            File file = (File) value;
            String name = fileSystemView.getSystemDisplayName(file);
            setText(name == null || name.isEmpty() ? file.getName() : name);
            setIconTextGap(10);
            if (file.isDirectory()) {
                setIcon(icon(Symbol.FOLDER, new Color(0xBA821E)));
            } else if (file.getName().toLowerCase(Locale.ROOT).endsWith(".apk")
                    || file.getName().toLowerCase(Locale.ROOT).endsWith(".aab")) {
                setIcon(icon(Symbol.BOX));
            } else {
                setIcon(fileSystemView.getSystemIcon(file));
            }
            boolean hasSigningHistory = historyPathKeys.contains(
                    SigningHistoryStore.normalizePathKey(file.getAbsolutePath()));

            setToolTipText(hasSigningHistory ? "该文件有签名历史，仍可继续选择" : null);
            return this;
        }
    }
    private static final class FileSizeRenderer extends DefaultTableCellRenderer {
        private FileSizeRenderer() { setHorizontalAlignment(RIGHT); }

        @Override
        protected void setValue(Object value) {
            setText(value == null ? "" : formatSize((Long) value));
        }

        private static String formatSize(long bytes) {
            if (bytes < 1024) {
                return bytes + " B";
            }
            double size = bytes;
            String[] units = {"KB", "MB", "GB", "TB"};
            int unit = -1;
            do {
                size /= 1024;
                unit++;
            } while (size >= 1024 && unit < units.length - 1);
            return String.format(Locale.ROOT, "%.1f %s", size, units[unit]);
        }
    }

    private static final class DateRenderer extends DefaultTableCellRenderer {
        private final DateFormat formatter = DateFormat.getDateTimeInstance(
                DateFormat.MEDIUM, DateFormat.MEDIUM);

        @Override
        protected void setValue(Object value) {
            setText(value == null ? "" : formatter.format((Date) value));
        }
    }
}
