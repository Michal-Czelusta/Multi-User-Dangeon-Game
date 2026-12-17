package mud.server.world;

import mud.common.Direction;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Lokacja świata gry.
 *
 * @param id          unikalny identyfikator
 * @param name        nazwa wyświetlana graczom
 * @param description krótki opis
 * @param exits       wyjścia: kierunek -> id lokacji docelowej
 */
public record Room(String id, String name, String description, Map<Direction, String> exits) {

    public Room {
        EnumMap<Direction, String> copy = new EnumMap<>(Direction.class);
        copy.putAll(exits);
        exits = Collections.unmodifiableMap(copy);
    }

    public Optional<String> exit(Direction direction) {
        return Optional.ofNullable(exits.get(direction));
    }

    /** Nazwy wyjść na łączu w stałej kolejności (polnoc, poludnie, wschod, zachod). */
    public List<String> exitNames() {
        return exits.keySet().stream().map(Direction::wireName).toList();
    }
}
