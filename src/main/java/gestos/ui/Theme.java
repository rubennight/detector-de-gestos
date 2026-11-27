package gestos.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Arrays;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.plaf.basic.BasicScrollBarUI;

/** Colores, tipografia y piezas basicas del tema oscuro (mismo tono que el boton flotante). */
final class Theme {

    static final Color BG = new Color(0x0F172A);
    static final Color SURFACE = new Color(0x1E293B);
    static final Color SURFACE_2 = new Color(0x273449);
    static final Color BORDER = new Color(0x334155);
    static final Color TEXT = new Color(0xE2E8F0);
    static final Color MUTED = new Color(0x94A3B8);
    static final Color FAINT = new Color(0x64748B);
    static final Color ACCENT = new Color(0x38BDF8);
    static final Color ACCENT_HOT = new Color(0x7DD3FC);
    static final Color ON_ACCENT = new Color(0x082F49);
    static final Color GREEN = StatusIcon.GREEN;
    static final Color AMBER = StatusIcon.AMBER;
    static final Color RED = StatusIcon.RED;

    private static final String FAMILY = pickFamily();

    private Theme() { }

    private static String pickFamily() {
        String[] have = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        for (String f : new String[]{"Segoe UI", "Inter", "Helvetica Neue", "Arial"}) {
            if (Arrays.asList(have).contains(f)) return f;
        }
        return Font.SANS_SERIF;
    }

    static Font font(int style, float size) {
        return new Font(FAMILY, style, Math.round(size));
    }

    static Graphics2D smooth(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g2;
    }

    static JLabel label(String text, Font font, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(font);
        l.setForeground(color);
        return l;
    }

    /** Texto de ayuda que se ajusta al ancho disponible. */
    static JTextArea help(String text) {
        JTextArea a = new JTextArea(text);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        a.setEditable(false);
        a.setFocusable(false);
        a.setOpaque(false);
        a.setBorder(null);
        a.setFont(font(Font.PLAIN, 12));
        a.setForeground(MUTED);
        return a;
    }

    /** Boton redondeado: primario (relleno de acento) o secundario. */
    static JButton button(String text, boolean primary) {
        JButton b = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = smooth(g);
                boolean hot = getModel().isRollover() && isEnabled();
                boolean down = getModel().isPressed();
                Color fill = primary
                        ? (down ? ACCENT.darker() : hot ? ACCENT_HOT : ACCENT)
                        : (down ? SURFACE : hot ? BORDER : SURFACE_2);
                if (!isEnabled()) fill = SURFACE_2;
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                if (!primary) {
                    g2.setColor(BORDER);
                    g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                }
                g2.dispose();
                super.paintComponent(g);
            }
        };
        b.setContentAreaFilled(false);
        b.setFocusPainted(false);
        b.setBorderPainted(false);
        b.setOpaque(false);
        b.setRolloverEnabled(true);
        b.setFont(font(Font.BOLD, 12.5f));
        b.setForeground(primary ? ON_ACCENT : TEXT);
        b.setBorder(BorderFactory.createEmptyBorder(7, 16, 7, 16));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    /** Panel con scroll sin bordes y con barras oscuras delgadas. */
    static JScrollPane scroll(Component view, Color bg) {
        JScrollPane sp = new JScrollPane(view);
        sp.setBorder(null);
        sp.getViewport().setBackground(bg);
        sp.setBackground(bg);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        styleBar(sp.getVerticalScrollBar(), bg);
        styleBar(sp.getHorizontalScrollBar(), bg);
        return sp;
    }

    private static void styleBar(JScrollBar bar, Color bg) {
        bar.setPreferredSize(new Dimension(10, 10));
        bar.setBackground(bg);
        bar.setUI(new BasicScrollBarUI() {
            @Override
            protected void configureScrollBarColors() {
                thumbColor = BORDER;
                trackColor = bg;
            }

            @Override
            protected JButton createDecreaseButton(int orientation) {
                return zero();
            }

            @Override
            protected JButton createIncreaseButton(int orientation) {
                return zero();
            }

            private JButton zero() {
                JButton b = new JButton();
                b.setPreferredSize(new Dimension(0, 0));
                return b;
            }

            @Override
            protected void paintThumb(Graphics g, JComponent c, java.awt.Rectangle r) {
                Graphics2D g2 = smooth(g);
                g2.setColor(isDragging ? FAINT : BORDER);
                g2.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 6, 6);
                g2.dispose();
            }

            @Override
            protected void paintTrack(Graphics g, JComponent c, java.awt.Rectangle r) {
                g.setColor(bg);
                g.fillRect(r.x, r.y, r.width, r.height);
            }
        });
    }
}
