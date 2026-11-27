package gestos;

/**
 * Clasifica la postura de la mano con geometria simple.
 *
 * Dedos: un dedo esta "extendido" si su punta esta mas lejos de la muneca que
 * su articulacion media (PIP). No depende de hacia donde apunta la mano.
 *
 * Pulgar: esta "afuera" si su punta esta mas lejos del nudillo del menique que
 * su articulacion (IP); un pulgar doblado sobre la palma queda mas cerca.
 * Su direccion (arriba/abajo) sale del vector nudillo(2) -> punta(4).
 */
public class GestureClassifier {

    private final double fingerMargin;
    private final double thumbMargin;

    public GestureClassifier(double fingerMargin, double thumbMargin) {
        this.fingerMargin = fingerMargin;
        this.thumbMargin = thumbMargin;
    }

    private boolean extended(Hand h, int tip, int pip) {
        return h.dist(tip, 0) > h.dist(pip, 0) * fingerMargin;
    }

    private boolean thumbOut(Hand h) {
        return h.dist(4, 17) > h.dist(3, 17) * thumbMargin;
    }

    public double fingerMargin() {
        return fingerMargin;
    }

    public double thumbMargin() {
        return thumbMargin;
    }

    /**
     * Proporciones que usa la clasificacion (para la ventana de calibracion), en orden
     * pulgar, indice, medio, anular, menique. Un dedo cuenta como extendido si su
     * proporcion supera finger.margin (thumb.margin para el pulgar).
     */
    public static double[] ratios(Hand h) {
        return new double[]{
                h.dist(4, 17) / Math.max(1e-9, h.dist(3, 17)),
                h.dist(8, 0) / Math.max(1e-9, h.dist(6, 0)),
                h.dist(12, 0) / Math.max(1e-9, h.dist(10, 0)),
                h.dist(16, 0) / Math.max(1e-9, h.dist(14, 0)),
                h.dist(20, 0) / Math.max(1e-9, h.dist(18, 0)),
        };
    }

    public Gesture classify(Hand h) {
        boolean index = extended(h, 8, 6);
        boolean middle = extended(h, 12, 10);
        boolean ring = extended(h, 16, 14);
        boolean pinky = extended(h, 20, 18);

        // Cuernos: el pulgar no importa (tambien cubre el gesto "te quiero").
        if (index && pinky && !middle && !ring) return Gesture.HORNS;

        if (index && middle && ring && pinky) return Gesture.OPEN_PALM;

        if (!index && !middle && !ring && !pinky) {
            if (!thumbOut(h)) return Gesture.FIST;
            double vx = h.x()[4] - h.x()[2];
            double vy = h.y()[4] - h.y()[2];
            if (vy < 0 && -vy >= 1.2 * Math.abs(vx)) return Gesture.THUMB_UP;
            if (vy > 0 && vy >= 1.2 * Math.abs(vx)) return Gesture.THUMB_DOWN;
            return Gesture.NONE;   // pulgar hacia un lado: ambiguo, se ignora
        }

        if (index && !middle && !ring && !pinky) return Gesture.POINT;
        if (index && middle && !ring && !pinky) return Gesture.TWO_FINGERS;
        if (index && middle && ring && !pinky) return Gesture.THREE_FINGERS;
        return Gesture.NONE;
    }
}
