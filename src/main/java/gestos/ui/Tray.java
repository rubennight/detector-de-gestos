package gestos.ui;

import gestos.App;
import gestos.GestureEngine;

import java.awt.AWTException;
import java.awt.CheckboxMenuItem;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import javax.swing.SwingUtilities;

/** Icono en la bandeja del sistema: refleja el estado y ofrece el mismo menu. */
public final class Tray {

    private Tray() { }

    /** Devuelve null si el sistema no soporta bandeja. */
    public static Tray create(App app) {
        if (!SystemTray.isSupported()) return null;

        SystemTray tray = SystemTray.getSystemTray();
        int size = Math.max(16, tray.getTrayIconSize().width);
        TrayIcon icon = new TrayIcon(StatusIcon.render(size, app.engine().status(), false), "Detector de gestos");
        icon.setImageAutoSize(true);

        PopupMenu menu = new PopupMenu();
        MenuItem toggle = new MenuItem("Activar / desactivar detector");
        toggle.addActionListener(e -> app.toggleEnabled());
        MenuItem calibrate = new MenuItem("Calibrar...");
        calibrate.addActionListener(e -> SwingUtilities.invokeLater(app::openCalibration));
        CheckboxMenuItem preview = new CheckboxMenuItem("Vista de camara", app.previewOn());
        preview.addItemListener(e -> app.setPreview(preview.getState()));
        CheckboxMenuItem button = new CheckboxMenuItem("Mostrar boton flotante", true);
        button.addItemListener(e -> app.setOverlayVisible(button.getState()));
        MenuItem quit = new MenuItem("Salir");
        quit.addActionListener(e -> app.quit());
        menu.add(toggle);
        menu.add(calibrate);
        menu.add(preview);
        menu.add(button);
        menu.addSeparator();
        menu.add(quit);
        icon.setPopupMenu(menu);
        icon.addActionListener(e -> app.toggleEnabled());   // doble clic

        try {
            tray.add(icon);
        } catch (AWTException e) {
            System.err.println("[Bandeja] No pude agregar el icono: " + e.getMessage());
            return null;
        }

        app.engine().addListener(new GestureEngine.Listener() {
            @Override
            public void onStatus(GestureEngine.Status s) {
                SwingUtilities.invokeLater(() -> {
                    icon.setImage(StatusIcon.render(size, s, false));
                    icon.setToolTip("Detector de gestos - " + StatusIcon.text(s));
                    preview.setState(app.previewOn());
                    button.setState(app.overlayVisible());
                });
            }
        });
        return new Tray();
    }
}
