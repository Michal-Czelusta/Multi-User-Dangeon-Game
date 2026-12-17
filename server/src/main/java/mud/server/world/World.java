package mud.server.world;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Niezmienna mapa świata. Sprawdza spójność: lokacja startowa istnieje,
 * a każde wyjście prowadzi do istniejącej lokacji.
 */
public final class World {
    private final Map<String, Room> rooms;
    private final String startRoomId;

    public World(Map<String, Room> rooms, String startRoomId) throws WorldFormatException {
        if (rooms.isEmpty()) {
            throw new WorldFormatException("świat nie zawiera żadnej lokacji");
        }
        if (!rooms.containsKey(startRoomId)) {
            throw new WorldFormatException("lokacja startowa '" + startRoomId + "' nie istnieje");
        }
        for (Room room : rooms.values()) {
            for (Map.Entry<mud.common.Direction, String> exit : room.exits().entrySet()) {
                if (!rooms.containsKey(exit.getValue())) {
                    throw new WorldFormatException("wyjście " + exit.getKey().wireName() + " z '"
                            + room.id() + "' prowadzi do nieistniejącej lokacji '" + exit.getValue() + "'");
                }
            }
        }
        this.rooms = Collections.unmodifiableMap(new LinkedHashMap<>(rooms));
        this.startRoomId = startRoomId;
    }

    public Room startRoom() {
        return rooms.get(startRoomId);
    }

    public Optional<Room> room(String id) {
        return Optional.ofNullable(rooms.get(id));
    }

    public Map<String, Room> rooms() {
        return rooms;
    }
}
