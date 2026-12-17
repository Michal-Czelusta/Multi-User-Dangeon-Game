package mud.common;

import java.util.Optional;

/**
 * Rodzaje powiadomień EVENT.
 */
public enum EventKind {
    /** Gracz dołączył do gry w tej lokacji. */
    JOIN("join"),
    /** Gracz opuścił grę (LEAVE). */
    LEAVE("leave"),
    /** Gracz został usunięty po 15 s braku aktywności. */
    TIMEOUT("timeout"),
    /** Gracz wszedł do lokacji; pole dir = strona, z której przyszedł. */
    ENTER("enter"),
    /** Gracz wyszedł z lokacji; pole dir = kierunek, w którym poszedł. */
    EXIT("exit"),
    /** Wypowiedź na czacie; pole text = treść. */
    SAY("say");

    private final String wireName;

    EventKind(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    public static Optional<EventKind> fromWire(String name) {
        for (EventKind k : values()) {
            if (k.wireName.equals(name)) {
                return Optional.of(k);
            }
        }
        return Optional.empty();
    }
}
