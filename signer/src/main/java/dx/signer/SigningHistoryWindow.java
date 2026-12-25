package dx.signer;

import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.RowFilter;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.FlowLayout;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseEvent;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static dx.signer.SignerStyle.*;

/**
 * create by yekangqi
 * <hr>
 * time: 2026/09/22 11:53
 * description: 在主窗口右侧按项目分组展示可排序的签名记录，并独立记住窗口位置。
 */
final class SigningHistoryWindow extends JDialog {
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());
    private final HistoryTableModel model = new HistoryTableModel();
    private final TableRowSorter<HistoryTableModel> sorter = new TableRowSorter<>(model);
    private final JTable table = new JTable(model) {
        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (getRowCount() == 0) {
                String text = "尚无签名记录";
                graphics.setColor(color("muted"));
                graphics.drawString(text, Math.max(12, (getWidth() - graphics.getFontMetrics().stringWidth(text)) / 2),
                        Math.max(32, getHeight() / 2));
            }
        }

        @Override
        public String getToolTipText(MouseEvent event) {
            int row = rowAtPoint(event.getPoint());
            return row < 0 ? null : model.records.get(convertRowIndexToModel(row)).path();
        }
    };
    private final JScrollPane scrollPane = new JScrollPane(table);
    private final JLabel summaryLabel = label("", 14, true, "foreground");
    private final JLabel successLabel = label("", 14, true, "success");
    private final JLabel failureLabel = label("", 14, true, "failure");
    private final SigningHistoryProjectFilter projectFilter =
            new SigningHistoryProjectFilter(this::applyProjectFilter);
    private final int[] contentWidths = new int[]{180, 110, 85, 180, 70};
    private Map<String, Color> projectColors = Collections.emptyMap();

    SigningHistoryWindow(JFrame owner, WindowStateStore states) {
        super(owner, "签名历史", false);
        setDefaultCloseOperation(HIDE_ON_CLOSE);
        setResizable(true);
        setMinimumSize(new Dimension(420, 280));
        Color surface = themeColor("Signer.surface", table.getBackground());
        Color foreground = themeColor("Signer.foreground", table.getForeground());
        JPanel content = new JPanel(new BorderLayout());
        JPanel counts = panel(new FlowLayout(FlowLayout.RIGHT, 16, 8));
        successLabel.setIcon(icon(Symbol.CHECK, color("success")));
        failureLabel.setIcon(icon(Symbol.FAIL, color("failure")));
        counts.add(successLabel);
        counts.add(failureLabel);
        content.add(header("签名历史", Symbol.HISTORY, counts), BorderLayout.NORTH);
        JPanel results = card(new BorderLayout(0, 12));
        results.setBorder(BorderFactory.createEmptyBorder(15, 14, 12, 14));
        summaryLabel.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        results.add(summaryLabel, BorderLayout.NORTH);
        scrollPane.setBorder(null);
        results.add(scrollPane, BorderLayout.CENTER);
        results.setMinimumSize(new Dimension(208, 0));
        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, projectFilter, results);
        splitPane.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        splitPane.setDividerSize(12);
        splitPane.setResizeWeight(0);
        splitPane.setDividerLocation(188);
        projectFilter.setMinimumSize(new Dimension(120, 0));
        content.add(splitPane, BorderLayout.CENTER);
        setContentPane(content);
        table.setBackground(surface);
        table.setForeground(foreground);
        scrollPane.getViewport().setBackground(surface);
        table.setFillsViewportHeight(true);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.setShowVerticalLines(false);
        table.setGridColor(color("background"));
        table.setRowHeight(Math.max(42, table.getFontMetrics(table.getFont()).getHeight() + 12));
        table.getTableHeader().setPreferredSize(new Dimension(0, 38));
        table.getTableHeader().setReorderingAllowed(false);
        table.setDefaultRenderer(String.class, new HistoryCellRenderer());
        table.setDefaultRenderer(Date.class, new HistoryCellRenderer());
        sorter.setSortKeys(Collections.singletonList(new RowSorter.SortKey(3, SortOrder.DESCENDING)));
        table.setRowSorter(sorter);
        scrollPane.getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                applyColumnWidths();
            }
        });
        Rectangle fallback = new Rectangle(owner.getX() + owner.getWidth() + 8, owner.getY(),
                owner.getWidth(), owner.getHeight());
        if (states == null) {
            setBounds(WindowStateStore.fitToBounds(fallback, getMinimumSize(),
                    WindowStateStore.usableBounds(owner.getGraphicsConfiguration())));
        } else {
            states.track(this, "history", fallback);
        }
    }

    void showHistory() {
        setVisible(true);
        toFront();
    }

    /** 接收历史快照，所有表格更新都在事件分发线程执行。 */
    void setRecords(List<SigningHistoryStore.Record> records) {
        List<SigningHistoryStore.Record> snapshot = new ArrayList<>(records);
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> setRecords(snapshot));
            return;
        }
        model.records = snapshot;
        projectColors = createProjectColors(snapshot, isDark(table.getBackground()));
        model.fireTableDataChanged();
        projectFilter.setRecords(snapshot, projectColors);
        applyProjectFilter();
    }

    /** 只筛选当前表格视图，项目切换后的统计、排序和列宽使用同一批可见记录。 */
    private void applyProjectFilter() {
        sorter.setRowFilter(new RowFilter<HistoryTableModel, Integer>() {
            @Override
            public boolean include(Entry<? extends HistoryTableModel, ? extends Integer> entry) {
                return projectFilter.matches(model.records.get(entry.getIdentifier()));
            }
        });
        table.clearSelection();
        int total = table.getRowCount();
        int successful = 0;
        for (int row = 0; row < total; row++) {
            if (model.records.get(table.convertRowIndexToModel(row)).successful()) {
                successful++;
            }
        }
        summaryLabel.setText(projectFilter.selectedGroupLabel() + "   ·   " + total + " 条记录");
        summaryLabel.setToolTipText(summaryLabel.getText());
        successLabel.setText("成功  " + successful);
        failureLabel.setText("失败  " + (total - successful));
        measureColumnWidths();
        applyColumnWidths();
    }

    private void measureColumnWidths() {
        for (int column = 0; column < table.getColumnCount(); column++) {
            TableColumn tableColumn = table.getColumnModel().getColumn(column);
            TableCellRenderer header = table.getTableHeader().getDefaultRenderer();
            int width = header.getTableCellRendererComponent(table, tableColumn.getHeaderValue(),
                    false, false, -1, column).getPreferredSize().width + 30;
            for (int row = 0; row < table.getRowCount(); row++) {
                Component cell = table.prepareRenderer(table.getCellRenderer(row, column), row, column);
                width = Math.max(width, cell.getPreferredSize().width + 24);
            }
            contentWidths[column] = width;
        }
    }

    private void applyColumnWidths() {
        int total = 0;
        for (int width : contentWidths) {
            total += width;
        }
        int extra = Math.max(0, scrollPane.getViewport().getWidth() - total);
        for (int column = 0; column < contentWidths.length; column++) {
            TableColumn tableColumn = table.getColumnModel().getColumn(column);
            int width = contentWidths[column] + (column == 0 ? extra : 0);
            tableColumn.setPreferredWidth(width);
            tableColumn.setWidth(width);
        }
    }

    private static Color themeColor(String key, Color fallback) {
        Color color = UIManager.getColor(key);
        return color == null ? fallback : color;
    }

    static Map<String, Color> createProjectColors(List<SigningHistoryStore.Record> records,
                                                   boolean darkBackground) {
        Set<String> names = new TreeSet<>();
        for (SigningHistoryStore.Record record : records) {
            if (!record.projectName().isEmpty()) {
                names.add(record.projectName());
            }
        }
        Map<String, Color> colors = new HashMap<>();
        Set<Integer> usedRgb = new HashSet<>();
        Object configured = UIManager.get("Signer.projectColors");
        if (configured instanceof Map) {
            Map<?, ?> overrides = (Map<?, ?>) configured;
            for (String name : names) {
                Object color = overrides.get(name);
                if (color instanceof Color) {
                    colors.put(name, (Color) color);
                    usedRgb.add(((Color) color).getRGB());
                }
            }
        }
        int index = 0;
        for (String name : names) {
            if (colors.containsKey(name)) {
                index++;
                continue;
            }
            float hue = (index + 0.5f) / names.size();
            Color color;
            do {
                color = Color.getHSBColor(hue, darkBackground ? 0.55f : 0.65f,
                        darkBackground ? 0.82f : 0.62f);
                hue = (hue + 0.002f) % 1f;
            } while (!usedRgb.add(color.getRGB()));
            colors.put(name, color);
            index++;
        }
        return colors;
    }

    private static boolean isDark(Color color) {
        return (color.getRed() * 299 + color.getGreen() * 587 + color.getBlue() * 114) < 128000;
    }

    private final class HistoryCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable source, Object value, boolean selected,
                                                        boolean focused, int viewRow, int viewColumn) {
            Object displayValue = value instanceof Date
                    ? TIME_FORMAT.format(Instant.ofEpochMilli(((Date) value).getTime())) : value;
            super.getTableCellRendererComponent(source, displayValue, selected, focused, viewRow, viewColumn);
            SigningHistoryStore.Record record = model.records.get(source.convertRowIndexToModel(viewRow));
            String project = record.projectName();
            Color base = source.getBackground();
            Color accent = project.isEmpty() ? themeColor("Signer.muted", source.getForeground())
                    : projectColors.get(project);
            Color status = color(record.successful() ? "success" : "failure");
            setBackground(selected ? source.getSelectionBackground() : base);
            setForeground(selected ? source.getSelectionForeground()
                    : viewColumn == 4 ? status : viewColumn == 3 ? color("muted") : source.getForeground());
            setIcon(viewColumn == 1 ? icon(Symbol.DOT, accent) : viewColumn == 4
                    ? icon(record.successful() ? Symbol.CHECK : Symbol.FAIL, status) : null);
            setFont(source.getFont().deriveFont(viewColumn == 4 ? Font.BOLD : Font.PLAIN));
            setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 8));
            return this;
        }
    }

    private static final class HistoryTableModel extends AbstractTableModel {
        private final String[] columns = {"文件名", "项目", "签名类型", "时间", "状态"};
        private List<SigningHistoryStore.Record> records = Collections.emptyList();

        @Override
        public int getRowCount() {
            return records.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return column == 3 ? Date.class : String.class;
        }

        @Override
        public Object getValueAt(int row, int column) {
            SigningHistoryStore.Record record = records.get(row);
            switch (column) {
                case 0:
                    return record.fileName();
                case 1:
                    return record.projectName().isEmpty() ? "未记录" : record.projectName();
                case 2:
                    return SigningHistoryStore.signingTypeForFileName(record.fileName());
                case 3:
                    return new Date(record.timestamp());
                case 4:
                    return record.successful() ? "成功" : "失败";
                default:
                    throw new IndexOutOfBoundsException("不存在的历史记录列：" + column);
            }
        }
    }
}
