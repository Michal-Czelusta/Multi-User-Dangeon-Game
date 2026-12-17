package mud.common;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PayloadTest {

    @Test
    void keyValueRoundTripWithSpecialCharacters() throws ProtocolException {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("a", "zwykły");
        fields.put("b", "linia1\nlinia2");
        fields.put("c", "back\\slash i | pipe i = znak");
        fields.put("d", "");
        assertEquals(fields, KeyValuePayload.decode(KeyValuePayload.encode(fields)));
    }

    @Test
    void keyValueSurvivesWholeMessageRoundTrip() throws ProtocolException {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("text", "a|b\nc\\n");
        Message m = new Message(MessageType.EVENT, 3, KeyValuePayload.encode(fields));
        Message decoded = Message.decode(m.encode());
        assertEquals(fields, KeyValuePayload.decode(decoded.payload()));
    }

    @Test
    void malformedKeyValueIsRejected() {
        assertThrows(ProtocolException.class, () -> KeyValuePayload.decode("bez znaku rownosci"));
        assertThrows(ProtocolException.class, () -> KeyValuePayload.decode("=pusty klucz"));
        assertThrows(ProtocolException.class, () -> KeyValuePayload.decode("k=zly \\x"));
    }

    @Test
    void roomInfoRoundTrip() throws ProtocolException {
        RoomInfo room = new RoomInfo(7, "brama", "Brama zamku", "Wysoka brama.\nDruga linia.",
                List.of("wschod", "poludnie"), List.of("Anna", "Żaneta"));
        assertEquals(room, RoomInfo.fromPayload(room.toPayload()));
    }

    @Test
    void roomInfoWithEmptyLists() throws ProtocolException {
        RoomInfo room = new RoomInfo(0, "x", "X", "", List.of(), List.of());
        assertEquals(room, RoomInfo.fromPayload(room.toPayload()));
    }

    @Test
    void welcomeInfoRoundTrip() throws ProtocolException {
        WelcomeInfo w = new WelcomeInfo("Łukasz",
                new RoomInfo(0, "brama", "Brama", "opis", List.of("wschod"), List.of()));
        assertEquals(w, WelcomeInfo.fromPayload(w.toPayload()));
    }

    @Test
    void eventInfoRoundTrip() throws ProtocolException {
        EventInfo say = new EventInfo(EventKind.SAY, "Anna", "", "Cześć | hej");
        assertEquals(say, EventInfo.fromPayload(say.toPayload()));
        EventInfo enter = new EventInfo(EventKind.ENTER, "Bartek", "zachod", "");
        assertEquals(enter, EventInfo.fromPayload(enter.toPayload()));
    }

    @Test
    void unknownEventKindIsRejected() {
        assertThrows(ProtocolException.class, () -> EventInfo.fromPayload("kind=taniec\nplayer=A"));
    }

    @Test
    void directionParsing() {
        assertEquals(Direction.POLNOC, Direction.parse("polnoc").orElseThrow());
        assertEquals(Direction.POLNOC, Direction.parse("Północ").orElseThrow());
        assertEquals(Direction.ZACHOD, Direction.parse(" zachód ").orElseThrow());
        assertTrue(Direction.parse("gora").isEmpty());
        assertEquals(Direction.POLUDNIE, Direction.POLNOC.opposite());
        assertEquals(Direction.WSCHOD, Direction.ZACHOD.opposite());
    }

    @Test
    void nickValidation() {
        assertTrue(Protocol.isValidNick("Anna"));
        assertTrue(Protocol.isValidNick("Żółw_1-x"));
        assertFalse(Protocol.isValidNick(""));
        assertFalse(Protocol.isValidNick("z spacją"));
        assertFalse(Protocol.isValidNick("a,b"));
        assertFalse(Protocol.isValidNick("bardzo_dlugi_nick_xx"));
    }
}
