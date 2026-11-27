package gestos.ui;

import gestos.Config;
import gestos.Gesture;
import gestos.GestureEngine;
import gestos.Hand;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.Line2D;
import java.util.EnumMap;
import java.util.Map;
import javax.swing.JPanel;

/**
 * Panel "En vivo": lo que el motor ve en cada fotograma. El esqueleto de la mano sobre el
 * cuadro de la camara con la zona del teclado, la proporcion de cada dedo contra su umbral
 * (para calibrar finger.margin / thumb.margin), el gesto reconocido y la ultima accion.
 */
final class LivePanel extends JPanel {

    private static final int[][] BONES = {
            {0, 1}, {1, 2}, {2, 3}, {3, 4}, {0, 5}, {5, 6}, {6, 7}, {7, 8}, {5, 9}, {9, 10}, {10, 11},
            {11, 12}, {9, 13}, {13, 14}, {14, 15}, {15, 16}, {13, 17}, {17, 18}, {18, 19}, {19, 20}, {0, 17}};
    private static final int[] TIPS = {4, 8, 12, 16, 20};
    private static final String[] FINGERS = {"Pulgar", "Índice", "Medio", "Anular", "Meñique"};
    private static final double R_MIN = 0.7, R_MAX = 1.9;   // rango de las barras de proporcion
    static final Map<Gesture, String> NAMES = new EnumMap<>(Gesture.class);

    static {
        NAMES.put(Gesture.NONE, "Sin gesto");
        NAMES.put(Gesture.OPEN_PALM, "Palma abierta");
        NAMES.put(Gesture.FIST, "Puño");
        NAMES.put(Gesture.POINT, "Índice");
        NAMES.put(Gesture.TWO_FINGERS, "Dos dedos");
        NAMES.put(Gesture.THREE_FINGERS, "Tres dedos");
        NAMES.put(Gesture.HORNS, "Cuernos");
        NAMES.put(Gesture.THUMB_UP, "Pulgar arriba");
        NAMES.put(Gesture.THUMB_DOWN, "Pulgar abajo");
    }

    private final Config cfg;
    private volatile GestureEngine.Frame frame;
    private volatile GestureEngine.Status status;
    private volatile String lastAction = "";
    private volatile long lastActionAt;
    private volatile int fps;
    private int framesThisSecond;
    private long secondStart;

    LivePanel(Config cfg, GestureEngine.Status initial) {
        this.cfg = cfg;
        this.status = initial;
        setBackground(Theme.SURFACE);
        setPreferredSize(new Dimension(340, 640));
    }

    // Llamados desde el hilo del detector: solo guardan el dato; el temporizador repinta.
    void setFrame(GestureEngine.Frame f) {
        frame = f;
        synchronized (this) {
            framesThisSecond++;
            if (f.time() - secondStart >= 1000) {
                fps = framesThisSecond;
                framesThisSecond = 0;
                secondStart = f.time();
            }
        }
    }

    void setStatus(GestureEngine.Status s) {
        status = s;
    }

    void setAction(String a) {
        lastAction = a;
        lastActionAt = System.currentTimeMillis();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = Theme.smooth(g);
        int pad = 18, w = getWidth() - 2 * pad, y = pad;
        GestureEngine.Frame f = frame;
        GestureEngine.Status s = status;
        long now = System.currentTimeMillis();
        boolean stale = f == null || now - f.time() > 1500;
        Hand hand = stale ? null : f.hand();

        // --- Titulo + estado
        g2.setFont(Theme.font(Font.BOLD, 11));
        g2.setColor(Theme.FAINT);
        g2.drawString("EN VIVO", pad, y + 10);
        String st;
        Color sc;
        if (!s.connected()) {
            st = "Sin cámara";
            sc = Theme.RED;
        } else {
            switch (s.state()) {
                case ARMED -> { st = "Activo"; sc = Theme.GREEN; }
                case IDLE -> { st = "En espera"; sc = Theme.AMBER; }
                default -> { st = "Apagado"; sc = Theme.FAINT; }
            }
        }
        String right = st + (s.connected() && !stale ? "  ·  " + fps + " fps" : "");
        FontMetrics fm = g2.getFontMetrics();
        int rx = pad + w - fm.stringWidth(right);
        g2.setColor(sc);
        g2.fillOval(rx - 12, y + 3, 7, 7);
        g2.setColor(Theme.MUTED);
        g2.drawString(right, rx, y + 10);
        y += 26;

        // --- Gesto
        g2.setFont(Theme.font(Font.BOLD, 24));
        g2.setColor(hand == null ? Theme.FAINT : Theme.TEXT);
        String big = hand == null ? (s.connected() ? "Sin mano" : "Esperando cámara…") : NAMES.get(f.stable());
        g2.drawString(big, pad, y + 22);
        y += 34;
        g2.setFont(Theme.font(Font.PLAIN, 12));
        String sub;
        Color subC = Theme.MUTED;
        if (hand == null) {
            sub = s.connected() ? "Pon la mano frente a la cámara." : "El detector está arrancando o la cámara está ocupada.";
        } else if (f.blocked()) {
            boolean zone = hand.palmY() > zone();
            sub = zone ? "Ignorada: la mano está en la zona del teclado" : "Ignorada: estás tecleando";
            subC = Theme.AMBER;
        } else if (f.raw() != f.stable()) {
            sub = "Leyendo: " + NAMES.get(f.raw()) + "…";
        } else {
            sub = "Reconocido";
            subC = Theme.GREEN;
        }
        g2.setColor(subC);
        g2.drawString(sub, pad, y + 4);
        y += 20;

        // --- Cuadro de la camara (4:3) con el esqueleto y la zona del teclado
        int ch = (int) Math.round(w * 3 / 4.0);
        int cx0 = pad, cy0 = y;
        g2.setColor(Theme.BG);
        g2.fillRoundRect(cx0, cy0, w, ch, 12, 12);
        double zy = zone();
        if (zy < 1.0) {
            int zpx = cy0 + (int) Math.round(zy * ch);
            g2.setColor(new Color(0xF5, 0x9E, 0x0B, 26));
            g2.fillRect(cx0, zpx, w, cy0 + ch - zpx);
            g2.setColor(new Color(0xF5, 0x9E, 0x0B, 150));
            g2.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{5, 4}, 0));
            g2.drawLine(cx0, zpx, cx0 + w, zpx);
            g2.setFont(Theme.font(Font.PLAIN, 11));
            g2.drawString("zona del teclado (se ignora)", cx0 + 8, Math.min(cy0 + ch - 6, zpx + 15));
        }
        g2.setColor(Theme.BORDER);
        g2.setStroke(new BasicStroke(1f));
        g2.drawRoundRect(cx0, cy0, w, ch, 12, 12);
        if (hand != null) {
            Color bone = f.blocked() ? Theme.FAINT : Theme.ACCENT;
            g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(bone);
            for (int[] b : BONES) {
                g2.draw(new Line2D.Double(px(hand.x()[b[0]], cx0, w), py(hand.y()[b[0]], cy0, ch),
                        px(hand.x()[b[1]], cx0, w), py(hand.y()[b[1]], cy0, ch)));
            }
            boolean[] ext = extended(f);
            for (int i = 0; i < 21; i++) {
                double x = px(hand.x()[i], cx0, w), yy = py(hand.y()[i], cy0, ch);
                int tip = indexOf(TIPS, i);
                boolean on = tip >= 0 && ext[tip];
                int r = tip >= 0 ? 5 : 3;
                g2.setColor(on ? Theme.GREEN : (tip >= 0 ? Theme.MUTED : Theme.TEXT));
                g2.fillOval((int) (x - r), (int) (yy - r), 2 * r, 2 * r);
            }
            // centro de la palma (lo que usan scroll y selector)
            double mx = px(hand.palmX(), cx0, w), my = py(hand.palmY(), cy0, ch);
            g2.setColor(Theme.TEXT);
            g2.setStroke(new BasicStroke(1.5f));
            g2.drawOval((int) mx - 7, (int) my - 7, 14, 14);
        }
        y += ch + 22;

        // --- Dedos: proporcion vs umbral
        g2.setFont(Theme.font(Font.BOLD, 11));
        g2.setColor(Theme.FAINT);
        g2.drawString("DEDOS  (barra pasa la marca = estirado)", pad, y);
        y += 12;
        double[] ratios = hand == null ? null : f.ratios();
        boolean[] ext = hand == null ? new boolean[5] : extended(f);
        int labelW = 70, valW = 40, barX = pad + labelW, barW = w - labelW - valW;
        for (int i = 0; i < 5; i++) {
            int rowY = y + i * 24;
            g2.setFont(Theme.font(Font.PLAIN, 12.5f));
            g2.setColor(ext[i] ? Theme.TEXT : Theme.MUTED);
            g2.drawString(FINGERS[i], pad, rowY + 15);
            g2.setColor(Theme.BG);
            g2.fillRoundRect(barX, rowY + 7, barW, 9, 9, 9);
            double margin = i == 0 ? f == null ? 1.1 : f.thumbMargin() : f == null ? 1.1 : f.fingerMargin();
            if (ratios != null) {
                double t = clamp01((ratios[i] - R_MIN) / (R_MAX - R_MIN));
                g2.setColor(ext[i] ? Theme.GREEN : Theme.FAINT);
                g2.fillRoundRect(barX, rowY + 7, (int) Math.round(t * barW), 9, 9, 9);
            }
            int mx = barX + (int) Math.round(clamp01((margin - R_MIN) / (R_MAX - R_MIN)) * barW);
            g2.setColor(Theme.TEXT);
            g2.fillRect(mx - 1, rowY + 3, 2, 17);
            g2.setFont(Theme.font(Font.PLAIN, 12));
            g2.setColor(Theme.MUTED);
            String v = ratios == null ? "–" : String.format(java.util.Locale.ROOT, "%.2f", ratios[i]);
            g2.drawString(v, pad + w - fm(g2).stringWidth(v), rowY + 15);
        }
        y += 5 * 24 + 18;

        // --- Ultima accion
        g2.setFont(Theme.font(Font.BOLD, 11));
        g2.setColor(Theme.FAINT);
        g2.drawString("ÚLTIMA ACCIÓN", pad, y);
        y += 20;
        g2.setFont(Theme.font(Font.PLAIN, 13));
        if (lastAction.isEmpty()) {
            g2.setColor(Theme.FAINT);
            g2.drawString("Ninguna todavía", pad, y);
        } else {
            long ago = (now - lastActionAt) / 1000;
            boolean fresh = now - lastActionAt < 1200;
            g2.setColor(fresh ? Theme.GREEN : Theme.TEXT);
            g2.drawString(lastAction, pad, y);
            g2.setColor(Theme.FAINT);
            String a = ago < 1 ? "ahora" : "hace " + ago + " s";
            g2.drawString(a, pad + w - fm(g2).stringWidth(a), y);
        }
        g2.dispose();
    }

    private static FontMetrics fm(Graphics2D g2) {
        return g2.getFontMetrics();
    }

    private double zone() {
        try {
            return cfg.num("zone.max.y");
        } catch (RuntimeException e) {
            return 1.0;
        }
    }

    private static boolean[] extended(GestureEngine.Frame f) {
        boolean[] e = new boolean[5];
        if (f.ratios() == null) return e;
        e[0] = f.ratios()[0] > f.thumbMargin();
        for (int i = 1; i < 5; i++) e[i] = f.ratios()[i] > f.fingerMargin();
        return e;
    }

    private static int indexOf(int[] a, int v) {
        for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
        return -1;
    }

    private static double clamp01(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double px(double x, int x0, int w) {
        return x0 + clamp01(x) * w;
    }

    private static double py(double y, int y0, int h) {
        return y0 + clamp01(y) * h;
    }
}
