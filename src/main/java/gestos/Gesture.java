package gestos;

/** Posturas estaticas que reconoce el clasificador. */
public enum Gesture {
    NONE,
    OPEN_PALM,      // 4 dedos extendidos: arma el sistema y permite swipes
    FIST,           // ningun dedo extendido
    POINT,          // solo indice
    TWO_FINGERS,    // indice + medio: modo scroll
    THREE_FINGERS,  // indice + medio + anular
    HORNS,          // indice + menique (el pulgar da igual): activa/desactiva el detector
    THUMB_UP,       // puno con pulgar hacia arriba: subir volumen
    THUMB_DOWN      // puno con pulgar hacia abajo: bajar volumen
}
