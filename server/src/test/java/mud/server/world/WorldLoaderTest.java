package mud.server.world;

import mud.common.Direction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WorldLoaderTest {

    @Test
    void defaultWorldHasFourConnectedRoomsInGrid() throws Exception {
        World world = WorldLoader.loadDefault();
        assertEquals(4, world.rooms().size());
        assertEquals("brama", world.startRoom().id());

        // Każde wyjście ma wyjście powrotne w przeciwnym kierunku (spójna siatka 2x2).
        for (Room room : world.rooms().values()) {
            assertEquals(2, room.exits().size(), "lokacja " + room.id());
            for (Map.Entry<Direction, String> exit : room.exits().entrySet()) {
                Room target = world.room(exit.getValue()).orElseThrow();
                assertEquals(room.id(), target.exit(exit.getKey().opposite()).orElseThrow(),
                        "brak drogi powrotnej z " + target.id());
            }
        }
    }

    @Test
    void polishCharactersAreLoaded() throws Exception {
        World world = WorldLoader.loadDefault();
        assertEquals("Kuźnia", world.room("kuznia").orElseThrow().name());
    }

    @Test
    void loadsFromFile(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("swiat.json");
        Files.writeString(file, """
                {"rooms": [
                  {"id": "a", "name": "A", "description": "Pierwsza \\"lokacja\\"", "exits": {"północ": "b"}},
                  {"id": "b", "name": "B", "description": "Druga", "exits": {"poludnie": "a"}}
                ]}
                """, StandardCharsets.UTF_8);
        World world = WorldLoader.load(file);
        assertEquals("a", world.startRoom().id(), "bez pola start startem jest pierwsza lokacja");
        assertEquals("Pierwsza \"lokacja\"", world.startRoom().description());
        assertEquals("b", world.startRoom().exit(Direction.POLNOC).orElseThrow());
        assertEquals(List.of("polnoc"), world.startRoom().exitNames());
        assertTrue(world.startRoom().exit(Direction.WSCHOD).isEmpty());
    }

    @Test
    void exitToUnknownRoomIsRejected() {
        String json = """
                {"rooms": [{"id": "a", "name": "A", "description": "", "exits": {"wschod": "nie_ma"}}]}
                """;
        WorldFormatException e = assertThrows(WorldFormatException.class, () -> WorldLoader.parse(json));
        assertTrue(e.getMessage().contains("nie_ma"));
    }

    @Test
    void unknownDirectionIsRejected() {
        String json = """
                {"rooms": [{"id": "a", "name": "A", "description": "", "exits": {"gora": "a"}}]}
                """;
        assertThrows(WorldFormatException.class, () -> WorldLoader.parse(json));
    }

    @Test
    void duplicateIdIsRejected() {
        String json = """
                {"rooms": [{"id": "a", "name": "A", "description": ""},
                           {"id": "a", "name": "B", "description": ""}]}
                """;
        assertThrows(WorldFormatException.class, () -> WorldLoader.parse(json));
    }

    @Test
    void unknownStartIsRejected() {
        String json = """
                {"start": "x", "rooms": [{"id": "a", "name": "A", "description": ""}]}
                """;
        assertThrows(WorldFormatException.class, () -> WorldLoader.parse(json));
    }

    @Test
    void brokenJsonIsRejected() {
        for (String json : List.of("", "{", "{\"rooms\": [}", "[1, 2", "{\"rooms\": []}",
                "{\"rooms\": [{\"id\": 5}]}", "{} nadmiar", "{\"a\": tru}")) {
            assertThrows(WorldFormatException.class, () -> WorldLoader.parse(json), json);
        }
    }

    @Test
    void jsonParserHandlesAllValueTypes() throws Exception {
        Object v = JsonParser.parse("{\"a\": [1, -2.5, true, false, null, \"\\u0105\"]}");
        assertEquals(Map.of("a", java.util.Arrays.asList(1.0, -2.5, true, false, null, "ą")), v);
    }
}
