package gestos.ui;

import gestos.Gesture;
import gestos.GestureEngine.State;
import gestos.GestureEngine.Status;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

/** Dibuja los estados del indicador en un PNG para revisarlos sin abrir la app. */
public class IconPreview {

    public static void main(String[] args) throws IOException {
        File out = new File(args.length > 0 ? args[0] : "iconos.png");
        Status[] states = {
                new Status(State.ARMED, Gesture.NONE, true),
                new Status(State.IDLE, Gesture.NONE, true),
                new Status(State.DISABLED, Gesture.NONE, true),
                new Status(State.ARMED, Gesture.NONE, false),
        };
        int size = 168;
        BufferedImage img = new BufferedImage(size * states.length + 20 * (states.length + 1), size * 2 + 60,
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0xF1F5F9));
        g.fillRect(0, 0, img.getWidth() / 2, img.getHeight());
        g.setColor(new Color(0x1E293B));
        g.fillRect(img.getWidth() / 2, 0, img.getWidth() / 2, img.getHeight());
        for (int i = 0; i < states.length; i++) {
            g.drawImage(StatusIcon.render(size, states[i], false), 20 + i * (size + 20), 20, null);
            g.drawImage(StatusIcon.render(size, states[i], true), 20 + i * (size + 20), size + 40, null);
        }
        // Insignia de apagar (al pasar el mouse): normal y resaltada
        Graphics2D gb = img.createGraphics();
        StatusIcon.paintQuitBadge(gb, 40, img.getHeight() - 30, 20, false);
        StatusIcon.paintQuitBadge(gb, 90, img.getHeight() - 30, 20, true);
        gb.dispose();
        g.dispose();
        ImageIO.write(img, "png", out);
        System.out.println("Escrito " + out.getAbsolutePath());
    }
}
