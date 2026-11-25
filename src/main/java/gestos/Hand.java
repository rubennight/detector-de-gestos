package gestos;

/**
 * Una mano en un fotograma: 21 puntos (landmarks) de MediaPipe.
 * Coordenadas normalizadas 0..1; en la imagen, "y" crece hacia abajo.
 *
 * Indices utiles: 0 = muneca, 9 = centro de la palma (nudillo del medio),
 * pulgar 1-4 (4 = punta), puntas: 8 (indice), 12 (medio), 16 (anular), 20 (menique).
 */
public record Hand(double[] x, double[] y) {

    public double dist(int a, int b) {
        return Math.hypot(x[a] - x[b], y[a] - y[b]);
    }

    public double palmX() {
        return x[9];
    }

    public double palmY() {
        return y[9];
    }
}
