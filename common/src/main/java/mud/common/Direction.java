package mud.common;

import java.util.Locale;
import java.util.Optional;

/**
 * Kierunki ruchu. Na łączu zawsze używamy nazwy bez polskich znaków ({@link #wireName()}),
 * ale parser akceptuje też zapis z ogonkami.
 */
public enum Direction {
    POLNOC("polnoc", "północ"),
    POLUDNIE("poludnie", "południe"),
    WSCHOD("wschod", "wschód"),
    ZACHOD("zachod", "zachód");

    private final String wireName;
    private final String displayName;

    Direction(String wireName, String displayName) {
        this.wireName = wireName;
        this.displayName = displayName;
    }

    public String wireName() {
        return wireName;
    }

    public String displayName() {
        return displayName;
    }

    public Direction opposite() {
        return switch (this) {
            case POLNOC -> POLUDNIE;
            case POLUDNIE -> POLNOC;
            case WSCHOD -> ZACHOD;
            case ZACHOD -> WSCHOD;
        };
    }

    /** Parsuje kierunek (wielkość liter bez znaczenia, z ogonkami lub bez). */
    public static Optional<Direction> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String t = text.trim().toLowerCase(Locale.ROOT);
        for (Direction d : values()) {
            if (d.wireName.equals(t) || d.displayName.equals(t)) {
                return Optional.of(d);
            }
        }
        return Optional.empty();
    }
}
