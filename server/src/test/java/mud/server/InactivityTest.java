package mud.server;

import mud.common.EventInfo;
import mud.common.EventKind;
import mud.common.Message;
import mud.common.MessageType;
import mud.server.world.WorldLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.List;

import static mud.server.GameLogicTest.event;
import static mud.server.GameLogicTest.ofType;
import static mud.server.GameLogicTest.to;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Usuwanie graczy po 15 s ciszy – czas podawany jawnie, więc test nie czeka naprawdę.
 */
class InactivityTest {
    static final SocketAddress ANNA = new InetSocketAddress("127.0.0.1", 30001);
    static final SocketAddress BARTEK = new InetSocketAddress("127.0.0.1", 30002);

    GameLogic logic;
    final long t0 = 1_000_000;

    @BeforeEach
    void setUp() throws Exception {
        logic = new GameLogic(WorldLoader.loadDefault());
        logic.handle(ANNA, new Message(MessageType.JOIN, 1, "Anna"), t0);
        logic.handle(BARTEK, new Message(MessageType.JOIN, 1, "Bartek"), t0);
    }

    @Test
    void silentPlayerIsRemovedAfter15sAndRoomIsNotified() throws Exception {
        // Bartek regularnie wysyła PING, Anna milczy.
        for (long t = t0 + 5_000; t <= t0 + 15_000; t += 5_000) {
            logic.handle(BARTEK, new Message(MessageType.PING, t / 1000, ""), t);
        }
        logic.tick(t0 + 15_000);
        assertEquals(2, logic.playerCount(), "dokładnie 15 s to jeszcze nie przekroczenie limitu");

        List<Outgoing> out = logic.tick(t0 + 15_001);
        assertEquals(List.of("Bartek"), logic.nicks());
        List<Message> events = ofType(to(out, BARTEK), MessageType.EVENT);
        assertEquals(1, events.size());
        assertEquals(EventInfo.of(EventKind.TIMEOUT, "Anna"), event(events.get(0)));
        assertTrue(to(out, ANNA).isEmpty(), "do usuniętego gracza nic nie wysyłamy");
    }

    @Test
    void ackAlsoCountsAsActivity() {
        logic.handle(ANNA, new Message(MessageType.ACK, 1, ""), t0 + 10_000);
        logic.handle(BARTEK, new Message(MessageType.PING, 2, ""), t0 + 10_000);
        logic.tick(t0 + 20_000);
        assertEquals(2, logic.playerCount());
        logic.tick(t0 + 25_001);
        assertEquals(0, logic.playerCount());
    }

    @Test
    void removedPlayerMustJoinAgainAndNickIsFree() {
        logic.tick(t0 + 16_000);
        assertEquals(0, logic.playerCount());
        Message reply = logic.handle(ANNA, new Message(MessageType.SAY, 2, "halo?"), t0 + 16_100).get(0).message();
        assertEquals(MessageType.ERR, reply.type());
        assertEquals(MessageType.ACK, logic.handle(new InetSocketAddress("127.0.0.1", 30003),
                new Message(MessageType.JOIN, 1, "Anna"), t0 + 16_200).get(0).message().type());
    }

    @Test
    void pendingStateMessagesStopAfterRemoval() {
        logic.tick(t0 + 16_000);
        assertTrue(logic.tick(t0 + 17_000).isEmpty(), "brak retransmisji do usuniętych graczy");
    }
}
