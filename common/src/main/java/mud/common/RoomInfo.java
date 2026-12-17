package mud.common;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Opis lokacji przesyłany w ROOM i WELCOME.
 *
 * @param re          seq komendy klienta, na którą odpowiada ten opis (LOOK/MOVE), 0 = brak
 * @param id          identyfikator lokacji
 * @param name        nazwa lokacji
 * @param description krótki opis
 * @param exits       dostępne wyjścia (nazwy kierunków na łączu)
 * @param players     inni gracze obecni w lokacji (bez odbiorcy)
 */
public record RoomInfo(long re, String id, String name, String description,
                       List<String> exits, List<String> players) {

    public RoomInfo {
        exits = List.copyOf(exits);
        players = List.copyOf(players);
    }

    public String toPayload() {
        return KeyValuePayload.encode(toFields());
    }

    Map<String, String> toFields() {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("re", Long.toString(re));
        f.put("id", id);
        f.put("name", name);
        f.put("description", description);
        f.put("exits", String.join(",", exits));
        f.put("players", String.join(",", players));
        return f;
    }

    public static RoomInfo fromPayload(String payload) throws ProtocolException {
        return fromFields(KeyValuePayload.decode(payload));
    }

    static RoomInfo fromFields(Map<String, String> f) throws ProtocolException {
        long re;
        try {
            re = Long.parseLong(KeyValuePayload.require(f, "re"));
        } catch (NumberFormatException e) {
            throw new ProtocolException("nieprawidłowe pole re");
        }
        return new RoomInfo(re,
                KeyValuePayload.require(f, "id"),
                KeyValuePayload.require(f, "name"),
                KeyValuePayload.require(f, "description"),
                splitList(KeyValuePayload.require(f, "exits")),
                splitList(KeyValuePayload.require(f, "players")));
    }

    private static List<String> splitList(String value) {
        if (value.isEmpty()) {
            return List.of();
        }
        return new ArrayList<>(Arrays.asList(value.split(",")));
    }
}
