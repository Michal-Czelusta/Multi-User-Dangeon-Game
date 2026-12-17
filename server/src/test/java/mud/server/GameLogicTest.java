package mud.server;

import mud.common.EventInfo;
import mud.common.EventKind;
import mud.common.Message;
import mud.common.MessageType;
import mud.common.ProtocolException;
import mud.common.RoomInfo;
import mud.common.WelcomeInfo;
import mud.server.world.WorldLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Testy logiki serwera bez sieci. Mapa domyślna (2x2):
 * brama (wschod -> dziedziniec, poludnie -> kuznia), dziedziniec, kuznia, wieza.
 */
class GameLogicTest {
    static final SocketAddress ANNA = new InetSocketAddress("127.0.0.1", 10001);
    static final SocketAddress BARTEK = new InetSocketAddress("127.0.0.1", 10002);
    static final SocketAddress CELINA = new InetSocketAddress("127.0.0.1", 10003);

    GameLogic logic;
    long now = 1_000_000;

    @BeforeEach
    void setUp() throws Exception {
        logic = new GameLogic(WorldLoader.loadDefault());
    }

    List<Outgoing> send(SocketAddress from, MessageType type, long seq, String payload) {
        return logic.handle(from, new Message(type, seq, payload), now);
    }

    static List<Message> to(List<Outgoing> out, SocketAddress address) {
        return out.stream().filter(o -> o.to().equals(address)).map(Outgoing::message).toList();
    }

    static List<Message> ofType(List<Message> messages, MessageType type) {
        return messages.stream().filter(m -> m.type() == type).toList();
    }

    static EventInfo event(Message m) throws ProtocolException {
        assertEquals(MessageType.EVENT, m.type());
        return EventInfo.fromPayload(m.payload());
    }

    void joinAll() {
        send(ANNA, MessageType.JOIN, 1, "Anna");
        send(BARTEK, MessageType.JOIN, 1, "Bartek");
        send(CELINA, MessageType.JOIN, 1, "Celina");
    }

    // ------------------------------------------------------------------ JOIN

    @Test
    void joinSendsAckWelcomeAndEventToOthers() throws Exception {
        send(ANNA, MessageType.JOIN, 1, "Anna");
        List<Outgoing> out = send(BARTEK, MessageType.JOIN, 1, "Bartek");

        List<Message> toBartek = to(out, BARTEK);
        assertEquals(new Message(MessageType.ACK, 1), toBartek.get(0));
        Message welcome = toBartek.get(1);
        assertEquals(MessageType.WELCOME, welcome.type());
        assertEquals(1, welcome.seq(), "pierwsza wiadomość stanu dla gracza ma seq 1");
        WelcomeInfo info = WelcomeInfo.fromPayload(welcome.payload());
        assertEquals("Bartek", info.nick());
        assertEquals("brama", info.room().id());
        assertEquals(List.of("Anna"), info.room().players());
        assertEquals(List.of("poludnie", "wschod"), info.room().exits());

        List<Message> toAnna = to(out, ANNA);
        assertEquals(1, toAnna.size());
        assertEquals(new EventInfo(EventKind.JOIN, "Bartek", "", ""), event(toAnna.get(0)));
        assertEquals(2, toAnna.get(0).seq(), "Anna dostała wcześniej WELCOME z seq 1");
    }

    @Test
    void duplicateNickIsRejectedWithReadableError() {
        send(ANNA, MessageType.JOIN, 1, "Anna");
        List<Outgoing> out = send(BARTEK, MessageType.JOIN, 1, "anna");
        assertEquals(1, out.size());
        Message err = out.get(0).message();
        assertEquals(MessageType.ERR, err.type());
        assertEquals(1, err.seq());
        assertTrue(err.payload().contains("zajęty"), err.payload());
        assertEquals(1, logic.playerCount());
    }

    @Test
    void invalidNickIsRejected() {
        List<Outgoing> out = send(ANNA, MessageType.JOIN, 1, "zły nick!");
        assertEquals(MessageType.ERR, out.get(0).message().type());
        assertEquals(0, logic.playerCount());
    }

    @Test
    void commandWithoutJoinGetsError() {
        List<Outgoing> out = send(ANNA, MessageType.LOOK, 1, "");
        assertEquals(MessageType.ERR, out.get(0).message().type());
        assertEquals(1, out.get(0).message().seq());
    }

    @Test
    void secondJoinFromSameAddressIsRejected() {
        send(ANNA, MessageType.JOIN, 1, "Anna");
        List<Outgoing> out = send(ANNA, MessageType.JOIN, 2, "Inny");
        assertEquals(MessageType.ERR, out.get(0).message().type());
        assertEquals(1, logic.playerCount());
    }

    // ------------------------------------------------------------------ LOOK

    @Test
    void lookReturnsRoomWithExitsAndPlayers() throws Exception {
        joinAll();
        List<Outgoing> out = send(ANNA, MessageType.LOOK, 2, "");
        assertEquals(1, out.size());
        Message room = out.get(0).message();
        assertEquals(MessageType.ROOM, room.type());
        RoomInfo info = RoomInfo.fromPayload(room.payload());
        assertEquals(2, info.re(), "ROOM wskazuje seq komendy LOOK");
        assertEquals("Brama zamku", info.name());
        assertFalse(info.description().isEmpty());
        assertEquals(List.of("poludnie", "wschod"), info.exits());
        assertEquals(List.of("Bartek", "Celina"), info.players());
    }

    // ------------------------------------------------------------------ MOVE

    @Test
    void moveNotifiesBothRoomsAndSendsRoomToMover() throws Exception {
        joinAll();
        send(CELINA, MessageType.MOVE, 2, "wschod"); // Celina czeka na dziedzińcu

        List<Outgoing> out = send(ANNA, MessageType.MOVE, 2, "wschod");

        List<Message> toAnna = to(out, ANNA);
        assertEquals(new Message(MessageType.ACK, 2), toAnna.get(0));
        RoomInfo room = RoomInfo.fromPayload(toAnna.get(1).payload());
        assertEquals("dziedziniec", room.id());
        assertEquals(2, room.re());
        assertEquals(List.of("Celina"), room.players());

        List<Message> toBartek = to(out, BARTEK);
        assertEquals(new EventInfo(EventKind.EXIT, "Anna", "wschod", ""), event(toBartek.get(0)));

        List<Message> toCelina = to(out, CELINA);
        assertEquals(new EventInfo(EventKind.ENTER, "Anna", "zachod", ""), event(toCelina.get(0)));

        assertEquals("dziedziniec", logic.roomOf("Anna").orElseThrow());
    }

    @Test
    void moveWithPolishDirectionWorks() {
        send(ANNA, MessageType.JOIN, 1, "Anna");
        send(ANNA, MessageType.MOVE, 2, "południe");
        assertEquals("kuznia", logic.roomOf("Anna").orElseThrow());
    }

    @Test
    void moveToMissingExitKeepsPlayerAndReturnsError() {
        joinAll();
        List<Outgoing> out = send(ANNA, MessageType.MOVE, 2, "polnoc");
        assertEquals(1, out.size(), "nikt poza graczem nie dostaje wiadomości");
        Message err = out.get(0).message();
        assertEquals(MessageType.ERR, err.type());
        assertEquals(2, err.seq());
        assertTrue(err.payload().contains("północ"), err.payload());
        assertEquals("brama", logic.roomOf("Anna").orElseThrow());
    }

    @Test
    void moveWithUnknownDirectionReturnsError() {
        send(ANNA, MessageType.JOIN, 1, "Anna");
        Message err = send(ANNA, MessageType.MOVE, 2, "w gore").get(0).message();
        assertEquals(MessageType.ERR, err.type());
        assertEquals("brama", logic.roomOf("Anna").orElseThrow());
    }

    // ------------------------------------------------------------------ SAY

    @Test
    void sayReachesOnlyPlayersInSameRoomEachInSeparateDatagram() throws Exception {
        joinAll();
        send(CELINA, MessageType.MOVE, 2, "wschod");

        List<Outgoing> out = send(ANNA, MessageType.SAY, 2, "Cześć | hej");

        assertEquals(List.of(new Message(MessageType.ACK, 2)), to(out, ANNA),
                "nadawca dostaje tylko ACK, bez własnej linii");
        List<Message> toBartek = to(out, BARTEK);
        assertEquals(1, toBartek.size());
        assertEquals(new EventInfo(EventKind.SAY, "Anna", "", "Cześć | hej"), event(toBartek.get(0)));
        assertTrue(to(out, CELINA).isEmpty(), "gracz w innej lokacji nie słyszy");
    }

    @Test
    void sayToManyPlayersProducesOneDatagramPerRecipient() {
        joinAll();
        List<Outgoing> out = send(ANNA, MessageType.SAY, 2, "hej");
        assertEquals(1, to(out, BARTEK).size());
        assertEquals(1, to(out, CELINA).size());
        assertEquals(3, out.size());
    }

    @Test
    void emptyOrTooLongSayIsRejected() {
        send(ANNA, MessageType.JOIN, 1, "Anna");
        assertEquals(MessageType.ERR, send(ANNA, MessageType.SAY, 2, "   ").get(0).message().type());
        assertEquals(MessageType.ERR, send(ANNA, MessageType.SAY, 3, "x".repeat(1001)).get(0).message().type());
    }

    // ------------------------------------------------------------------ LEAVE, PING, inne

    @Test
    void leaveRemovesPlayerAndNotifiesRoom() throws Exception {
        joinAll();
        List<Outgoing> out = send(ANNA, MessageType.LEAVE, 2, "");
        assertEquals(List.of(new Message(MessageType.ACK, 2)), to(out, ANNA));
        assertEquals(new EventInfo(EventKind.LEAVE, "Anna", "", ""), event(to(out, BARTEK).get(0)));
        assertEquals(new EventInfo(EventKind.LEAVE, "Anna", "", ""), event(to(out, CELINA).get(0)));
        assertEquals(List.of("Bartek", "Celina"), logic.nicks());
        // Nick jest znowu wolny.
        assertEquals(MessageType.ACK, send(new InetSocketAddress("127.0.0.1", 10009),
                MessageType.JOIN, 1, "Anna").get(0).message().type());
    }

    @Test
    void pingGetsPongWithSameSeq() {
        send(ANNA, MessageType.JOIN, 1, "Anna");
        assertEquals(List.of(new Outgoing(ANNA, new Message(MessageType.PONG, 2))),
                send(ANNA, MessageType.PING, 2, ""));
    }

    @Test
    void serverOnlyTypesFromClientAreRejectedOrIgnored() {
        send(ANNA, MessageType.JOIN, 1, "Anna");
        assertEquals(MessageType.ERR, send(ANNA, MessageType.ROOM, 5, "").get(0).message().type());
        assertTrue(send(ANNA, MessageType.ERR, 5, "x").isEmpty(), "ERR od klienta jest ignorowany");
        assertTrue(send(ANNA, MessageType.PONG, 5, "").isEmpty());
    }

    @Test
    void malformedDatagramGetsErrWithSeqZero() {
        List<Outgoing> out = logic.handleMalformed(ANNA, "nieznany typ wiadomości: XYZ");
        assertEquals(1, out.size());
        assertEquals(MessageType.ERR, out.get(0).message().type());
        assertEquals(0, out.get(0).message().seq());
    }

    @Test
    void stateSeqIsIncreasingPerClient() {
        joinAll();
        // Anna: WELCOME(1), EVENT join Bartek(2), EVENT join Celina(3), ROOM(4)
        Message room = send(ANNA, MessageType.LOOK, 2, "").get(0).message();
        assertEquals(4, room.seq());
    }
}
