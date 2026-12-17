package mud.server;

import mud.common.Message;
import mud.common.MessageType;
import mud.server.world.WorldLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.List;

import static mud.server.GameLogicTest.ofType;
import static mud.server.GameLogicTest.to;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Deduplikacja komend i retransmisja wiadomości stanu po stronie serwera (bez sieci).
 */
class ReliabilityTest {
    static final SocketAddress ANNA = new InetSocketAddress("127.0.0.1", 20001);
    static final SocketAddress BARTEK = new InetSocketAddress("127.0.0.1", 20002);

    GameLogic logic;
    long now = 5_000_000;

    @BeforeEach
    void setUp() throws Exception {
        logic = new GameLogic(WorldLoader.loadDefault());
    }

    List<Outgoing> send(SocketAddress from, MessageType type, long seq, String payload) {
        return logic.handle(from, new Message(type, seq, payload), now);
    }

    void ackAll(SocketAddress who, List<Outgoing> out) {
        for (Message m : to(out, who)) {
            if (m.type().isServerState()) {
                send(who, MessageType.ACK, m.seq(), "");
            }
        }
    }

    @Test
    void repeatedSayIsNotExecutedTwiceButAckIsResent() {
        ackAll(ANNA, send(ANNA, MessageType.JOIN, 1, "Anna"));
        ackAll(ANNA, send(BARTEK, MessageType.JOIN, 1, "Bartek"));

        List<Outgoing> first = send(ANNA, MessageType.SAY, 2, "raz");
        assertEquals(1, ofType(to(first, BARTEK), MessageType.EVENT).size());

        // Retransmisja tego samego SAY (np. zginęło ACK).
        List<Outgoing> again = send(ANNA, MessageType.SAY, 2, "raz");
        assertEquals(List.of(new Outgoing(ANNA, new Message(MessageType.ACK, 2))), again,
                "tylko ponowne ACK, bez drugiego EVENT dla Bartka");

        List<Outgoing> third = send(ANNA, MessageType.SAY, 2, "raz");
        assertEquals(again, third);
    }

    @Test
    void repeatedErrorIsResentWithoutReexecution() {
        send(ANNA, MessageType.JOIN, 1, "Anna");
        Message err = send(ANNA, MessageType.MOVE, 2, "polnoc").get(0).message();
        assertEquals(MessageType.ERR, err.type());
        assertEquals(List.of(new Outgoing(ANNA, err)), send(ANNA, MessageType.MOVE, 2, "polnoc"));
    }

    @Test
    void repeatedMoveDoesNotMoveTwice() {
        send(ANNA, MessageType.JOIN, 1, "Anna");
        send(ANNA, MessageType.MOVE, 2, "wschod");
        assertEquals("dziedziniec", logic.roomOf("Anna").orElseThrow());
        List<Outgoing> again = send(ANNA, MessageType.MOVE, 2, "wschod");
        assertEquals(List.of(new Outgoing(ANNA, new Message(MessageType.ACK, 2))), again);
        assertEquals("dziedziniec", logic.roomOf("Anna").orElseThrow());
    }

    @Test
    void olderSeqIsIgnored() {
        send(ANNA, MessageType.JOIN, 1, "Anna");
        send(ANNA, MessageType.SAY, 2, "a");
        send(ANNA, MessageType.SAY, 3, "b");
        assertTrue(send(ANNA, MessageType.SAY, 2, "a").isEmpty());
    }

    @Test
    void repeatedJoinResendsAckWithoutSecondWelcome() {
        send(BARTEK, MessageType.JOIN, 1, "Bartek");
        send(ANNA, MessageType.JOIN, 1, "Anna");
        List<Outgoing> again = send(ANNA, MessageType.JOIN, 1, "Anna");
        assertEquals(List.of(new Outgoing(ANNA, new Message(MessageType.ACK, 1))), again,
                "bez drugiego WELCOME i bez drugiego EVENT join dla Bartka");
        assertEquals(2, logic.playerCount());
    }

    @Test
    void repeatedLeaveGetsAckAgain() {
        send(ANNA, MessageType.JOIN, 1, "Anna");
        send(ANNA, MessageType.LEAVE, 2, "");
        assertEquals(0, logic.playerCount());
        assertEquals(List.of(new Outgoing(ANNA, new Message(MessageType.ACK, 2))),
                send(ANNA, MessageType.LEAVE, 2, ""));
    }

    @Test
    void canRejoinAfterLeaveFromSameAddress() {
        send(ANNA, MessageType.JOIN, 1, "Anna");
        send(ANNA, MessageType.LEAVE, 2, "");
        assertEquals(MessageType.ACK, send(ANNA, MessageType.JOIN, 3, "Anna").get(0).message().type());
        assertEquals(1, logic.playerCount());
    }

    @Test
    void unackedStateMessagesAreRetransmittedUntilAcked() {
        List<Outgoing> join = send(ANNA, MessageType.JOIN, 1, "Anna");
        Message welcome = to(join, ANNA).get(1);
        assertEquals(MessageType.WELCOME, welcome.type());

        assertTrue(logic.tick(now + 100).isEmpty(), "przed upływem 500 ms bez retransmisji");
        assertEquals(List.of(new Outgoing(ANNA, welcome)), logic.tick(now + 500));
        assertTrue(logic.tick(now + 700).isEmpty());
        assertEquals(List.of(new Outgoing(ANNA, welcome)), logic.tick(now + 1000),
                "kolejna retransmisja z tym samym seq");

        send(ANNA, MessageType.ACK, welcome.seq(), "");
        assertTrue(logic.tick(now + 5000).isEmpty(), "po ACK nie ma retransmisji");
    }

    @Test
    void eventsForOtherPlayersAreRetransmittedIndependently() {
        ackAll(ANNA, send(ANNA, MessageType.JOIN, 1, "Anna"));
        List<Outgoing> bartekJoin = send(BARTEK, MessageType.JOIN, 1, "Bartek");
        ackAll(BARTEK, bartekJoin);
        Message joinEvent = to(bartekJoin, ANNA).get(0);
        Message sayEvent = to(send(BARTEK, MessageType.SAY, 2, "hej"), ANNA).get(0);
        send(ANNA, MessageType.ACK, sayEvent.seq(), ""); // potwierdzony tylko późniejszy EVENT

        assertEquals(List.of(new Outgoing(ANNA, joinEvent)), logic.tick(now + 500));
    }
}
