package mud.client;

import mud.common.EventInfo;
import mud.common.EventKind;
import mud.common.RoomInfo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MessageFormatterTest {

    @Test
    void formatsRoom() {
        String text = MessageFormatter.room(new RoomInfo(0, "brama", "Brama zamku", "Wysoka brama.",
                List.of("poludnie", "wschod"), List.of("Anna", "Bartek")));
        assertEquals("""
                == Brama zamku ==
                Wysoka brama.
                Wyjścia: południe, wschód
                Obecni: Anna, Bartek""", text);
    }

    @Test
    void formatsEmptyRoom() {
        String text = MessageFormatter.room(new RoomInfo(0, "x", "X", "opis", List.of(), List.of()));
        assertTrue(text.contains("Wyjścia: brak"));
        assertTrue(text.contains("Nikogo"));
    }

    @Test
    void formatsEvents() {
        assertEquals("Anna: Cześć | hej", MessageFormatter.event(new EventInfo(EventKind.SAY, "Anna", "", "Cześć | hej")));
        assertEquals("* Anna przychodzi z zachodu.", MessageFormatter.event(new EventInfo(EventKind.ENTER, "Anna", "zachod", "")));
        assertEquals("* Anna odchodzi na wschód.", MessageFormatter.event(new EventInfo(EventKind.EXIT, "Anna", "wschod", "")));
        assertEquals("* Anna dołącza do gry.", MessageFormatter.event(EventInfo.of(EventKind.JOIN, "Anna")));
        assertEquals("* Anna opuszcza grę.", MessageFormatter.event(EventInfo.of(EventKind.LEAVE, "Anna")));
        assertEquals("* Anna znika (brak aktywności).", MessageFormatter.event(EventInfo.of(EventKind.TIMEOUT, "Anna")));
    }
}
