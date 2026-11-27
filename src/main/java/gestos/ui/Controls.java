package gestos.ui;

import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;

/** Controles dibujados a mano para el tema oscuro: deslizador, interruptor, opciones y "restablecer". */
final class Controls {

    private Controls() { }

    // ---------------------------------------------------------------- Deslizador

    /** Deslizador con paso fijo y una marca en el valor de fabrica. Flechas del teclado = un paso. */
    static final class Slider extends JComponent {
        private final double min, max, step;
        private double value, mark = Double.NaN;
        private final List<Runnable> listeners = new ArrayList<>();

        Slider(double min, double max, double step) {
            this.min = min;
            this.max = max;
            this.step = step;
            this.value = min;
            setPreferredSize(new Dimension(210, 26));
            setMinimumSize(new Dimension(120, 26));
            setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter m = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    requestFocusInWindow();
                    setFromX(e.getX());
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    setFromX(e.getX());
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
            addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    switch (e.getKeyCode()) {
                        case KeyEvent.VK_LEFT, KeyEvent.VK_DOWN -> setValue(value - step, true);
                        case KeyEvent.VK_RIGHT, KeyEvent.VK_UP -> setValue(value + step, true);
                        case KeyEvent.VK_PAGE_DOWN -> setValue(value - step * 10, true);
                        case KeyEvent.VK_PAGE_UP -> setValue(value + step * 10, true);
                        case KeyEvent.VK_HOME -> setValue(min, true);
                        case KeyEvent.VK_END -> setValue(max, true);
                        default -> { }
                    }
                }
            });
            addFocusListener(new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent e) {
                    repaint();
                }

                @Override
                public void focusLost(FocusEvent e) {
                    repaint();
                }
            });
        }

        void onChange(Runnable r) {
            listeners.add(r);
        }

        double value() {
            return value;
        }

        void setMark(double v) {
            mark = v;
            repaint();
        }

        void setValue(double v, boolean fire) {
            double snapped = snap(v);
            if (snapped == value) return;
            value = snapped;
            repaint();
            if (fire) listeners.forEach(Runnable::run);
        }

        private double snap(double v) {
            v = Math.max(min, Math.min(max, v));
            double n = Math.round((v - min) / step);
            double r = min + n * step;
            return Math.round(Math.min(max, r) * 1e6) / 1e6;
        }

        private static final int PAD = 9;

        private void setFromX(int x) {
            double t = (x - PAD) / (double) Math.max(1, getWidth() - 2 * PAD);
            setValue(min + t * (max - min), true);
        }

        private int xOf(double v) {
            double t = (v - min) / (max - min);
            return PAD + (int) Math.round(t * (getWidth() - 2 * PAD));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Theme.smooth(g);
            int cy = getHeight() / 2;
            int x0 = PAD, x1 = getWidth() - PAD;
            g2.setColor(Theme.BORDER);
            g2.fillRoundRect(x0, cy - 2, x1 - x0, 4, 4, 4);
            int xv = xOf(value);
            g2.setColor(isEnabled() ? Theme.ACCENT : Theme.FAINT);
            g2.fillRoundRect(x0, cy - 2, Math.max(0, xv - x0), 4, 4, 4);
            if (!Double.isNaN(mark)) {           // valor de fabrica
                int xm = xOf(mark);
                g2.setColor(Theme.FAINT);
                g2.fillRect(xm - 1, cy + 5, 2, 5);
            }
            if (isFocusOwner()) {
                g2.setColor(new java.awt.Color(0x38, 0xBD, 0xF8, 70));
                g2.fillOval(xv - 11, cy - 11, 22, 22);
            }
            g2.setColor(Theme.TEXT);
            g2.fillOval(xv - 7, cy - 7, 14, 14);
            g2.setColor(Theme.ACCENT);
            g2.setStroke(new BasicStroke(2f));
            g2.drawOval(xv - 7, cy - 7, 14, 14);
            g2.dispose();
        }
    }

    // ---------------------------------------------------------------- Interruptor

    static final class Switch extends JComponent {
        private boolean on;
        private final List<Runnable> listeners = new ArrayList<>();

        Switch() {
            setPreferredSize(new Dimension(40, 22));
            setMinimumSize(new Dimension(40, 22));
            setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    requestFocusInWindow();
                    toggle();
                }
            });
            addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.VK_SPACE || e.getKeyCode() == KeyEvent.VK_ENTER) toggle();
                }
            });
        }

        private void toggle() {
            on = !on;
            repaint();
            listeners.forEach(Runnable::run);
        }

        void onChange(Runnable r) {
            listeners.add(r);
        }

        boolean isOn() {
            return on;
        }

        void setOn(boolean v) {
            on = v;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Theme.smooth(g);
            int w = 38, h = 20, y = (getHeight() - h) / 2;
            g2.setColor(on ? Theme.ACCENT : Theme.BORDER);
            g2.fillRoundRect(1, y, w, h, h, h);
            if (isFocusOwner()) {
                g2.setColor(Theme.ACCENT_HOT);
                g2.drawRoundRect(0, y - 1, w + 1, h + 1, h + 2, h + 2);
            }
            g2.setColor(on ? Theme.ON_ACCENT : Theme.TEXT);
            int k = h - 6;
            g2.fillOval(on ? 1 + w - k - 3 : 4, y + 3, k, k);
            g2.dispose();
        }
    }

    // ---------------------------------------------------------------- Opciones

    /** Grupo de opciones excluyentes en una sola pieza (p. ej. dshow | msmf | any). */
    static final class Segmented extends JComponent {
        private final String[] options;
        private int selected;
        private final List<Runnable> listeners = new ArrayList<>();

        Segmented(String[] options) {
            this.options = options;
            setFont(Theme.font(Font.BOLD, 12));
            setPreferredSize(new Dimension(Math.max(210, options.length * 70), 28));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    int i = Math.min(options.length - 1, e.getX() * options.length / Math.max(1, getWidth()));
                    if (i != selected) {
                        selected = i;
                        repaint();
                        listeners.forEach(Runnable::run);
                    }
                }
            });
        }

        void onChange(Runnable r) {
            listeners.add(r);
        }

        String value() {
            return options[selected];
        }

        void setValue(String v) {
            for (int i = 0; i < options.length; i++) {
                if (options[i].equalsIgnoreCase(v)) selected = i;
            }
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Theme.smooth(g);
            int w = getWidth(), h = getHeight();
            g2.setColor(Theme.SURFACE_2);
            g2.fillRoundRect(0, 0, w, h, 10, 10);
            FontMetrics fm = g2.getFontMetrics(getFont());
            g2.setFont(getFont());
            for (int i = 0; i < options.length; i++) {
                int x0 = i * w / options.length, x1 = (i + 1) * w / options.length;
                if (i == selected) {
                    g2.setColor(Theme.ACCENT);
                    g2.fillRoundRect(x0 + 2, 2, x1 - x0 - 4, h - 4, 8, 8);
                }
                g2.setColor(i == selected ? Theme.ON_ACCENT : Theme.MUTED);
                String t = options[i];
                g2.drawString(t, x0 + (x1 - x0 - fm.stringWidth(t)) / 2, (h + fm.getAscent() - fm.getDescent()) / 2);
            }
            g2.dispose();
        }
    }

    // ---------------------------------------------------------------- Restablecer

    /** Flecha circular: vuelve el ajuste a su valor de fabrica. Solo se ve si el valor cambio. */
    static final class ResetButton extends JComponent {
        private boolean hot;

        ResetButton(Runnable action) {
            setPreferredSize(new Dimension(24, 24));
            setMinimumSize(new Dimension(24, 24));
            setToolTipText("Volver al valor de fábrica");
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (isVisibleLike()) action.run();
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    hot = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hot = false;
                    repaint();
                }
            });
        }

        private boolean shown = true;

        /** Se oculta dibujando nada (asi no se mueve el resto de la fila). */
        void setShown(boolean s) {
            shown = s;
            setCursor(Cursor.getPredefinedCursor(s ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            setToolTipText(s ? "Volver al valor de fábrica" : null);
            repaint();
        }

        private boolean isVisibleLike() {
            return shown;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (!shown) return;
            Graphics2D g2 = Theme.smooth(g);
            int c = getWidth() / 2, cy = getHeight() / 2, r = 6;
            if (hot) {
                g2.setColor(Theme.SURFACE_2);
                g2.fillOval(c - 11, cy - 11, 22, 22);
            }
            g2.setColor(hot ? Theme.ACCENT_HOT : Theme.MUTED);
            g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new Arc2D.Double(c - r, cy - r, 2 * r, 2 * r, 100, 280, Arc2D.OPEN));
            // punta de flecha al inicio del arco (arriba)
            double ax = c + r * Math.cos(Math.toRadians(100));
            double ay = cy - r * Math.sin(Math.toRadians(100));
            Path2D head = new Path2D.Double();
            head.moveTo(ax - 4, ay - 3);
            head.lineTo(ax + 1, ay);
            head.lineTo(ax - 3, ay + 4);
            g2.draw(head);
            g2.dispose();
        }
    }
}
