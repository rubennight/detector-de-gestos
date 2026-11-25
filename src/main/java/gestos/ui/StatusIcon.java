package gestos.ui;

import gestos.GestureEngine.Status;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/**
 * Dibuja el indicador de estado (boton flotante e icono de bandeja).
 *
 *   verde  = ARMED    detector activo y escuchando gestos
 *   ambar  = IDLE     activado, esperando la palma abierta para armarse
 *   gris   = DISABLED apagado (mano tachada)
 *   rojo   = sin conexion con la camara / el detector
 */
public final class StatusIcon {

    public static final Color GREEN = new Color(0x22C55E);
    public static final Color AMBER = new Color(0xF59E0B);
    public static final Color GRAY = new Color(0x6B7280);
    public static final Color RED = new Color(0xEF4444);

    private StatusIcon() { }

    public static Color color(Status s) {
        if (!s.connected()) return RED;
        return switch (s.state()) {
            case DISABLED -> GRAY;
            case IDLE -> AMBER;
            case ARMED -> GREEN;
        };
    }

    public static String text(Status s) {
        if (!s.connected()) return "Detector sin camara: reintentando...";
        return switch (s.state()) {
            case DISABLED -> "Detector APAGADO - clic o cuernos para activar";
            case IDLE -> "ACTIVADO en espera - muestra la palma abierta";
            case ARMED -> "ACTIVO - gestos habilitados";
        };
    }

    public static BufferedImage render(int size, Status s, boolean flash) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        paint(g, size, s, flash);
        g.dispose();
        return img;
    }

    /** Insignia roja con "x" para cerrar el programa (se muestra al pasar el mouse). */
    public static void paintQuitBadge(Graphics2D g, double cx, double cy, double r, boolean hot) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(new Color(0, 0, 0, 70));
        g.fill(new Ellipse2D.Double(cx - r + 1, cy - r + 2, 2 * r, 2 * r));
        g.setColor(hot ? new Color(0xB91C1C) : RED);
        g.fill(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke((float) (r * 0.18)));
        g.draw(new Ellipse2D.Double(cx - r + 1, cy - r + 1, 2 * r - 2, 2 * r - 2));
        double d = r * 0.42;
        g.setStroke(new BasicStroke((float) (r * 0.24), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(cx - d, cy - d, cx + d, cy + d));
        g.draw(new Line2D.Double(cx - d, cy + d, cx + d, cy - d));
    }

    public static void paint(Graphics2D g, int size, Status s, boolean flash) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double S = size;
        Color base = color(s);

        // sombra suave
        g.setColor(new Color(0, 0, 0, 55));
        g.fill(new Ellipse2D.Double(S * 0.06, S * 0.09, S * 0.88, S * 0.88));

        // disco de color
        g.setColor(base);
        g.fill(new Ellipse2D.Double(S * 0.04, S * 0.04, S * 0.88, S * 0.88));

        // borde claro (o anillo blanco grueso cuando acaba de ejecutar una accion)
        g.setColor(flash ? Color.WHITE : new Color(255, 255, 255, 190));
        g.setStroke(new BasicStroke((float) (flash ? S * 0.07 : S * 0.035)));
        g.draw(new Ellipse2D.Double(S * 0.07, S * 0.07, S * 0.82, S * 0.82));

        drawHand(g, S);

        if (s.state() == gestos.GestureEngine.State.DISABLED) {
            // tachado
            Line2D slash = new Line2D.Double(S * 0.26, S * 0.22, S * 0.70, S * 0.72);
            g.setStroke(new BasicStroke((float) (S * 0.10), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(darker(base));
            g.draw(slash);
            g.setStroke(new BasicStroke((float) (S * 0.045), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(Color.WHITE);
            g.draw(slash);
        }
    }

    private static void drawHand(Graphics2D g, double S) {
        g.setColor(Color.WHITE);
        // palma
        g.fill(new RoundRectangle2D.Double(S * 0.30, S * 0.45, S * 0.36, S * 0.27, S * 0.10, S * 0.10));
        // cuatro dedos
        double[] heights = {0.19, 0.26, 0.24, 0.17};
        for (int i = 0; i < 4; i++) {
            double w = S * 0.075;
            double x = S * 0.305 + i * S * 0.0875;
            double h = S * heights[i];
            g.fill(new RoundRectangle2D.Double(x, S * 0.50 - h, w, h + S * 0.06, w, w));
        }
        // pulgar (inclinado)
        AffineTransform old = g.getTransform();
        g.rotate(Math.toRadians(-32), S * 0.36, S * 0.64);
        g.fill(new RoundRectangle2D.Double(S * 0.215, S * 0.50, S * 0.08, S * 0.20, S * 0.08, S * 0.08));
        g.setTransform(old);
    }

    private static Color darker(Color c) {
        return new Color((int) (c.getRed() * 0.55), (int) (c.getGreen() * 0.55), (int) (c.getBlue() * 0.55));
    }
}
