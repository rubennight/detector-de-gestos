package gestos;

/** Lo que el motor puede "hacer" en el sistema. Permite sustituirlo en las pruebas. */
public interface ActionSink {

    /** Rueda del mouse: positivo = abajo, negativo = arriba. */
    void scroll(int notches);

    /** Un atajo ("WIN+D", "ALT+TAB") o una tecla multimedia ("MEDIA:VOLUME_UP"). */
    void combo(String spec);

    /** Mantiene una tecla pulsada (p. ej. "ALT" mientras dura el cambio de ventanas). */
    void keyDown(String key);

    /** Suelta una tecla mantenida con keyDown. */
    void keyUp(String key);
}
