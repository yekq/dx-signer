package dx.signer;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.UIManager;

/**
 * create by yekangqi
 * <hr>
 * time: 2026/12/25 04:46
 * description: 签名、文件选择与历史窗口共用的界面样式和矢量图标。
 */
final class SignerStyle {
    private SignerStyle() {
    }

    static Color color(String name) {
        Color value = UIManager.getColor("Signer." + name);
        return value == null ? Color.DARK_GRAY : value;
    }

    /** 在 Swing 更换外观后恢复业务控件自己的颜色和边框。 */
    static void themed(javax.swing.JComponent component, Runnable style) {
        style.run();
        component.addPropertyChangeListener("UI", event -> style.run());
    }

    static JPanel panel(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }

    static JPanel card(LayoutManager layout) {
        JPanel card = new JPanel(layout) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = smooth(graphics);
                g.setColor(color("surface"));
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
                g.setColor(color("border"));
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
                g.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(BorderFactory.createEmptyBorder(16, 20, 18, 20));
        return card;
    }

    static JLabel label(String text, int size, boolean bold, String tone) {
        JLabel label = new JLabel(text);
        label.setFont(label.getFont().deriveFont(bold ? Font.BOLD : Font.PLAIN, (float) size));
        themed(label, () -> label.setForeground(color(tone)));
        return label;
    }

    static JPanel header(String text, Symbol symbol, Component action) {
        JPanel bar = new JPanel(new BorderLayout(14, 0));
        themed(bar, () -> {
            bar.setBackground(color("surface"));
            bar.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, color("border")),
                    BorderFactory.createEmptyBorder(14, 22, 14, 22)));
        });
        JLabel title = label(text, 21, true, "foreground");
        title.setIcon(new Glyph(symbol, 38, Color.WHITE, true));
        title.setIconTextGap(12);
        bar.add(title, BorderLayout.WEST);
        if (action != null) {
            bar.add(action, BorderLayout.EAST);
        }
        return bar;
    }

    static JButton menuButton(String title) {
        JButton button = new JButton(title, icon(Symbol.DOWN));
        button.setHorizontalTextPosition(JButton.LEFT);
        button.setIconTextGap(6);
        return button;
    }

    static void primary(JButton button) {
        Color accent = color("accent");
        button.setBackground(accent);
        int brightness = accent.getRed() * 299 + accent.getGreen() * 587 + accent.getBlue() * 114;
        button.setForeground(brightness < 150000 ? Color.WHITE : Color.BLACK);
        button.setFont(button.getFont().deriveFont(Font.BOLD));
        button.putClientProperty("JButton.buttonType", "borderless");
        button.setIconTextGap(8);
    }

    static BufferedImage iconImage(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        new Glyph(Symbol.PEN, size, Color.WHITE, true).paintIcon(null, g, 0, 0);
        g.dispose();
        return image;
    }

    private static Graphics2D smooth(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    enum Symbol { PEN, BOX, KEY, LOG, HISTORY, FOLDER, UP, DOWN, HOME, REFRESH, CHECK, FAIL, DOT }

    static Icon icon(Symbol shape) {
        return new Glyph(shape, 19, null, false);
    }

    static Icon icon(Symbol shape, Color color) {
        return new Glyph(shape, 17, color, false);
    }

    private static final class Glyph implements Icon {
        private final Symbol symbol;
        private final int size;
        private final Color ink;
        private final boolean tile;

        Glyph(Symbol symbol, int size, Color ink, boolean tile) {
            this.symbol = symbol;
            this.size = size;
            this.ink = ink;
            this.tile = tile;
        }

        @Override public int getIconHeight() { return size; }
        @Override public int getIconWidth() { return size; }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = smooth(graphics);
            g.translate(x, y);
            g.scale(size / 24.0, size / 24.0);
            if (tile) {
                Color accent = color("accent");
                g.setPaint(new GradientPaint(0, 0, accent.brighter(), 24, 24, accent));
                g.fillRoundRect(0, 0, 24, 24, 7, 7);
                g.translate(4, 4);
                g.scale(2.0 / 3, 2.0 / 3);
            }
            g.setColor(ink == null ? color("accent") : ink);
            g.setStroke(new BasicStroke(1.85f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (symbol) {
                case PEN:
                    g.drawPolygon(new int[]{3, 5, 17, 21, 9}, new int[]{21, 15, 3, 7, 19}, 5);
                    g.drawLine(14, 6, 18, 10);
                    g.drawLine(14, 21, 21, 21);
                    break;
                case BOX:
                    g.drawPolygon(new int[]{2, 12, 22, 22, 12, 2}, new int[]{7, 2, 7, 17, 22, 17}, 6);
                    g.drawPolyline(new int[]{2, 12, 22}, new int[]{7, 12, 7}, 3);
                    g.drawLine(12, 12, 12, 22);
                    g.drawLine(7, 5, 17, 10);
                    break;
                case KEY:
                    g.drawOval(10, 2, 12, 12);
                    g.drawPolyline(new int[]{11, 2, 2, 6, 6, 9, 9, 14},
                            new int[]{11, 20, 22, 22, 19, 19, 17, 13}, 8);
                    g.fillOval(15, 5, 4, 4);
                    break;
                case LOG:
                    g.drawRoundRect(2, 4, 20, 16, 4, 4);
                    g.drawPolyline(new int[]{6, 9, 6}, new int[]{9, 12, 15}, 3);
                    g.drawLine(12, 15, 17, 15);
                    break;
                case HISTORY:
                case REFRESH:
                    g.drawArc(3, 3, 18, 18, 185, 334);
                    g.drawPolyline(new int[]{2, 2, 7}, new int[]{4, 9, 9}, 3);
                    if (symbol == Symbol.HISTORY) {
                        g.drawPolyline(new int[]{12, 12, 16}, new int[]{7, 12, 14}, 3);
                    }
                    break;
                case FOLDER:
                    g.drawPolygon(new int[]{2, 9, 11, 22, 22, 2}, new int[]{5, 5, 7, 7, 20, 20}, 6);
                    g.drawLine(2, 10, 22, 10);
                    break;
                case DOWN:
                    g.drawPolyline(new int[]{6, 12, 18}, new int[]{9, 15, 9}, 3);
                    break;
                case UP:
                    g.drawPolyline(new int[]{4, 12, 20}, new int[]{12, 4, 12}, 3);
                    g.drawLine(12, 4, 12, 21);
                    break;
                case HOME:
                    g.drawPolygon(new int[]{3, 12, 21, 21, 15, 15, 9, 9, 3},
                            new int[]{10, 3, 10, 21, 21, 14, 14, 21, 21}, 9);
                    break;
                case CHECK:
                    g.drawOval(2, 2, 20, 20);
                    g.drawPolyline(new int[]{7, 11, 17}, new int[]{12, 16, 9}, 3);
                    break;
                case FAIL:
                    g.drawOval(2, 2, 20, 20);
                    g.drawLine(9, 9, 15, 15);
                    g.drawLine(9, 15, 15, 9);
                    break;
                case DOT:
                    g.fillOval(6, 6, 12, 12);
                    break;
            }
            g.dispose();
        }
    }
}
