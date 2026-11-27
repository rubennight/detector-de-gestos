package gestos.ui;

import gestos.App;
import gestos.GestureEngine;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Boton flotante siempre visible que indica si el detector esta activo.
 *
 *   clic en el circulo   activar / desactivar el detector
 *   X roja (al pasar el mouse)  APAGAR el programa por completo
 *   arrastrar            moverlo (se recuerda la posicion)
 *   clic derecho         menu
 *
 * No roba el foco del teclado, asi que puedes seguir escribiendo sin problema.
 */
public final class Overlay extends JWindow {

    private static final int ICON = 56;                 // diametro del circulo
    private static final int W = 68;                    // ancho/alto de la ventana
    private static final int ICON_X = 0;
    private static final int ICON_Y = W - ICON;         // circulo abajo a la izquierda
    private static final int BADGE_R = 10;              // radio de la X roja
    private static final int BADGE_CX = W - BADGE_R - 2;
    private static final int BADGE_CY = BADGE_R + 2;
    private static final int MARGIN = 16;

    private final App app;
    private final JPanel panel;
    private volatile GestureEngine.Status status;
    private volatile long flashUntil;
    private volatile boolean hover;
    private volatile boolean overBadge;

    public Overlay(App app) {
        this.app = app;
        this.status = app.engine().status();

        setAlwaysOnTop(true);
        setFocusableWindowState(false);
        // Fondo transparente (solo se ve el circulo) si el sistema lo soporta; si no, fondo oscuro.
        boolean translucent = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice()
                .isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);
        if (translucent) setBackground(new Color(0, 0, 0, 0));

        panel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                if (translucent) {
                    // Casi invisible (alpha 2/255), pero hace que toda la ventana reciba el mouse:
                    // asi la X roja no desaparece mientras el puntero viaja hacia ella.
                    g2.setColor(new Color(0, 0, 0, 2));
                    g2.fillRect(0, 0, W, W);
                }
                g2.translate(ICON_X, ICON_Y);
                StatusIcon.paint(g2, ICON, status, System.currentTimeMillis() < flashUntil);
                g2.translate(-ICON_X, -ICON_Y);
                if (hover) StatusIcon.paintQuitBadge(g2, BADGE_CX, BADGE_CY, BADGE_R, overBadge);
                g2.dispose();
            }

            @Override
            public String getToolTipText(MouseEvent e) {
                if (hitBadge(e.getPoint())) return "Apagar el programa";
                return StatusIcon.text(status);
            }
        };
        panel.setOpaque(!translucent);
        panel.setBackground(new Color(0x1E293B));
        panel.setPreferredSize(new Dimension(W, W));
        panel.setToolTipText(StatusIcon.text(status));   // registra el panel en el ToolTipManager
        setContentPane(panel);
        pack();
        setLocation(initialLocation());

        JPopupMenu menu = buildMenu();
        MouseAdapter mouse = new MouseAdapter() {
            private Point pressScreen;
            private Point pressWindow;
            private boolean dragged;
            private boolean onBadge;

            @Override
            public void mouseEntered(MouseEvent e) {
                hover = true;
                panel.repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover = false;
                overBadge = false;
                panel.repaint();
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                boolean now = hitBadge(e.getPoint());
                if (now != overBadge) {
                    overBadge = now;
                    panel.repaint();
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    showMenu(menu, e);
                    return;
                }
                pressScreen = e.getLocationOnScreen();
                pressWindow = getLocation();
                dragged = false;
                onBadge = hitBadge(e.getPoint());
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (pressScreen == null || onBadge || !SwingUtilities.isLeftMouseButton(e)) return;
                int dx = e.getXOnScreen() - pressScreen.x;
                int dy = e.getYOnScreen() - pressScreen.y;
                if (!dragged && Math.hypot(dx, dy) > 4) dragged = true;
                if (dragged) setLocation(pressWindow.x + dx, pressWindow.y + dy);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    showMenu(menu, e);
                } else if (SwingUtilities.isLeftMouseButton(e) && pressScreen != null) {
                    if (onBadge) {
                        if (hitBadge(e.getPoint())) app.quit();          // X roja: apagar el programa
                    } else if (dragged) {
                        savePosition();
                    } else if (hitIcon(e.getPoint())) {
                        app.toggleEnabled();                              // circulo: activar/desactivar
                    }
                }
                pressScreen = null;
            }
        };
        panel.addMouseListener(mouse);
        panel.addMouseMotionListener(mouse);

        app.engine().addListener(new GestureEngine.Listener() {
            @Override
            public void onStatus(GestureEngine.Status s) {
                SwingUtilities.invokeLater(() -> {
                    status = s;
                    panel.repaint();
                });
            }

            @Override
            public void onAction(String description) {
                SwingUtilities.invokeLater(() -> {
                    flashUntil = System.currentTimeMillis() + 600;
                    panel.repaint();
                    Timer t = new Timer(650, e -> panel.repaint());
                    t.setRepeats(false);
                    t.start();
                });
            }
        });
    }

    // -------------------------------------------------------------- hit tests

    private static boolean hitBadge(Point p) {
        return Math.hypot(p.x - BADGE_CX, p.y - BADGE_CY) <= BADGE_R + 2;
    }

    private static boolean hitIcon(Point p) {
        return Math.hypot(p.x - (ICON_X + ICON / 2.0), p.y - (ICON_Y + ICON / 2.0)) <= ICON / 2.0;
    }

    // ---------------------------------------------------------------- menu

    private JPopupMenu buildMenu() {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem toggle = new JMenuItem("Activar / desactivar detector");
        toggle.addActionListener(e -> app.toggleEnabled());
        JMenuItem calibrate = new JMenuItem("Calibrar...");
        calibrate.addActionListener(e -> app.openCalibration());
        JCheckBoxMenuItem preview = new JCheckBoxMenuItem("Vista de camara");
        preview.addActionListener(e -> app.setPreview(preview.isSelected()));
        JMenuItem hide = new JMenuItem("Ocultar boton (queda en la bandeja)");
        hide.addActionListener(e -> setVisible(false));
        JMenuItem quit = new JMenuItem("Apagar el programa");
        quit.addActionListener(e -> app.quit());
        menu.add(toggle);
        menu.add(calibrate);
        menu.add(preview);
        menu.add(hide);
        menu.addSeparator();
        menu.add(quit);
        menu.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e) {
                preview.setSelected(app.previewOn());
            }

            @Override
            public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e) { }

            @Override
            public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e) { }
        });
        return menu;
    }

    private void showMenu(JPopupMenu menu, MouseEvent e) {
        menu.show(panel, e.getX(), e.getY());
    }

    // ------------------------------------------------------------ posicion

    private static Path positionFile() {
        return Path.of(System.getProperty("user.home"), ".detector-de-gestos", "overlay.properties");
    }

    private Point initialLocation() {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(positionFile())) {
            p.load(in);
            Point saved = new Point(Integer.parseInt(p.getProperty("x")), Integer.parseInt(p.getProperty("y")));
            if (onSomeScreen(saved)) return saved;
        } catch (IOException | RuntimeException ignored) {
            // sin posicion guardada: esquina inferior derecha
        }
        Rectangle area = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        return new Point(area.x + area.width - W - MARGIN, area.y + area.height - W - MARGIN);
    }

    private static boolean onSomeScreen(Point pt) {
        Rectangle probe = new Rectangle(pt.x, pt.y, W, W);
        for (GraphicsDevice d : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            if (d.getDefaultConfiguration().getBounds().contains(probe)) return true;
        }
        return false;
    }

    private void savePosition() {
        Properties p = new Properties();
        Point loc = getLocation();
        p.setProperty("x", String.valueOf(loc.x));
        p.setProperty("y", String.valueOf(loc.y));
        try {
            Files.createDirectories(positionFile().getParent());
            try (OutputStream out = Files.newOutputStream(positionFile())) {
                p.store(out, "Posicion del boton flotante");
            }
        } catch (IOException ignored) {
        }
    }
}
