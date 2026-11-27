package gestos;

import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Abre la ventana de calibracion con una mano sintetica (sin camara ni detector) y guarda
 * capturas en PNG para revisarla. Uso: java ... gestos.CalibrationPreview carpeta_salida
 * Trabaja sobre una copia de config.properties: no modifica el archivo real.
 */
public class CalibrationPreview {

    public static void main(String[] args) throws Exception {
        File outDir = new File(args.length > 0 ? args[0] : ".");
        Path tmp = Files.createTempFile("gestos-preview", ".properties");
        Files.copy(Path.of("config.properties"), tmp, StandardCopyOption.REPLACE_EXISTING);
        Config cfg = Config.load(tmp).with("dry.run", "true").with("detector.autostart", "false");
        App app = new App(cfg);
        GestureEngine engine = app.engine();

        SwingUtilities.invokeAndWait(app::openCalibration);
        engine.setConnected(true);
        engine.setEnabled(true);

        long t = System.currentTimeMillis();
        // tres dedos un rato (para que se vea "Reconocido" y las barras), luego una accion
        for (int i = 0; i < 45; i++) {
            engine.onHand(GestureEngineTest.hand(GestureEngineTest.TWO, GestureEngineTest.Thumb.TUCKED,
                    -0.05 + i * 0.002, -0.12), t);
            t += 33;
            Thread.sleep(33);
        }
        capture(outDir, "calibracion-1.png", 0);
        capture(outDir, "calibracion-2.png", 5);
        capture(outDir, "calibracion-3.png", 6);
        Files.deleteIfExists(tmp);
        System.exit(0);
    }

    private static void capture(File dir, String name, int section) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (Window w : Window.getWindows()) {
                if (!(w instanceof JFrame f) || !w.isVisible()) continue;
                try {
                    Method m = f.getClass().getDeclaredMethod("showSection", int.class);
                    m.setAccessible(true);
                    m.invoke(f, section);
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException(e);
                }
                f.validate();
            }
        });
        Thread.sleep(300);
        SwingUtilities.invokeAndWait(() -> {
            for (Window w : Window.getWindows()) {
                if (!(w instanceof JFrame f) || !w.isVisible()) continue;
                BufferedImage img = new BufferedImage(f.getRootPane().getWidth(), f.getRootPane().getHeight(),
                        BufferedImage.TYPE_INT_RGB);
                f.getRootPane().paint(img.getGraphics());
                try {
                    ImageIO.write(img, "png", new File(dir, name));
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        });
    }
}
