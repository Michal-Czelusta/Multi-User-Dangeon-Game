package mud.server.world;

import mud.common.Direction;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Wczytuje świat z pliku JSON. Format:
 * <pre>
 * {
 *   "start": "brama",
 *   "rooms": [
 *     {"id": "brama", "name": "Brama zamku", "description": "...",
 *      "exits": {"wschod": "dziedziniec", "poludnie": "kuznia"}}
 *   ]
 * }
 * </pre>
 * Jeśli pole {@code start} pominięto, startem jest pierwsza lokacja.
 */
public final class WorldLoader {
    /** Nazwa zasobu z domyślnym światem (w server.jar). */
    public static final String DEFAULT_RESOURCE = "/world.json";

    private WorldLoader() {
    }

    public static World load(Path path) throws IOException, WorldFormatException {
        return parse(Files.readString(path, StandardCharsets.UTF_8));
    }

    public static World loadDefault() throws IOException, WorldFormatException {
        try (InputStream in = WorldLoader.class.getResourceAsStream(DEFAULT_RESOURCE)) {
            if (in == null) {
                throw new IOException("brak zasobu " + DEFAULT_RESOURCE);
            }
            return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    public static World parse(String json) throws WorldFormatException {
        Object root = JsonParser.parse(json);
        Map<String, Object> obj = asObject(root, "dokument");
        List<Object> roomList = asArray(obj.get("rooms"), "rooms");

        Map<String, Room> rooms = new LinkedHashMap<>();
        for (Object item : roomList) {
            Room room = parseRoom(asObject(item, "lokacja"));
            if (rooms.putIfAbsent(room.id(), room) != null) {
                throw new WorldFormatException("zdublowane id lokacji: " + room.id());
            }
        }
        if (rooms.isEmpty()) {
            throw new WorldFormatException("świat nie zawiera żadnej lokacji");
        }
        Object start = obj.get("start");
        String startId = start == null ? rooms.keySet().iterator().next() : asString(start, "start");
        return new World(rooms, startId);
    }

    private static Room parseRoom(Map<String, Object> obj) throws WorldFormatException {
        String id = asString(obj.get("id"), "id");
        if (id.isBlank()) {
            throw new WorldFormatException("puste id lokacji");
        }
        String name = asString(obj.get("name"), "name w '" + id + "'");
        String description = asString(obj.get("description"), "description w '" + id + "'");
        Map<Direction, String> exits = new EnumMap<>(Direction.class);
        Object exitsObj = obj.get("exits");
        if (exitsObj != null) {
            for (Map.Entry<String, Object> e : asObject(exitsObj, "exits w '" + id + "'").entrySet()) {
                Direction d = Direction.parse(e.getKey()).orElseThrow(() ->
                        new WorldFormatException("nieznany kierunek '" + e.getKey() + "' w '" + id + "'"));
                exits.put(d, asString(e.getValue(), "wyjście " + e.getKey() + " w '" + id + "'"));
            }
        }
        return new Room(id, name, description, exits);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asObject(Object o, String what) throws WorldFormatException {
        if (o instanceof Map<?, ?> m) {
            return (Map<String, Object>) m;
        }
        throw new WorldFormatException("oczekiwano obiektu: " + what);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> asArray(Object o, String what) throws WorldFormatException {
        if (o instanceof List<?> l) {
            return (List<Object>) l;
        }
        throw new WorldFormatException("oczekiwano tablicy: " + what);
    }

    private static String asString(Object o, String what) throws WorldFormatException {
        if (o instanceof String s) {
            return s;
        }
        throw new WorldFormatException("oczekiwano tekstu: " + what);
    }
}
