package gestos;

/**
 * Filtro anti-parpadeo. El clasificador puede oscilar entre posturas de un
 * fotograma a otro; aqui un gesto nuevo solo se acepta tras N fotogramas
 * consecutivos iguales (histeresis).
 */
public class GestureSmoother {

    private final int framesNeeded;
    private Gesture stable = Gesture.NONE;
    private Gesture candidate = Gesture.NONE;
    private int count = 0;

    public GestureSmoother(int framesNeeded) {
        this.framesNeeded = framesNeeded;
    }

    public Gesture update(Gesture raw) {
        if (raw == stable) {
            candidate = raw;
            count = 0;
            return stable;
        }
        if (raw == candidate) {
            count++;
        } else {
            candidate = raw;
            count = 1;
        }
        if (count >= framesNeeded) {
            stable = candidate;
            count = 0;
        }
        return stable;
    }

    public void reset() {
        stable = Gesture.NONE;
        candidate = Gesture.NONE;
        count = 0;
    }
}
