package mud.client;

import mud.common.EventInfo;
import mud.common.EventKind;
import mud.common.Message;
import mud.common.MessageType;
import mud.common.PlainPacketSocket;
import mud.common.ProtocolException;
import mud.common.RoomInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Retransmisja i obsługa wiadomości stanu po stronie klienta, sprawdzane wobec
 * "ręcznego" serwera, który sam decyduje, na które datagramy odpowiada.
 */
class ClientConnectionTest {
    FakeServer server;
    ClientConnection client;
    final List<EventInfo> events = new CopyOnWriteArrayList<>();
    final List<RoomInfo> rooms = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        server = new FakeServer();
        ClientConfig config = new ClientConfig(200, 5, 60_000, 60_000);
        client = new ClientConnection(new PlainPacketSocket(new DatagramSocket(0, InetAddress.getLoopbackAddress())),
                server.address(), config, new ClientListener() {
            @Override
            public void onEvent(EventInfo event) {
                events.add(event);
            }

            @Override
            public void onRoom(RoomInfo room) {
                rooms.add(room);
            }
        });
        client.start();
    }

    @AfterEach
    void tearDown() {
        client.close();
        server.close();
    }

    @Test
    void commandIsRetransmittedWithSameSeqUntilAcked() throws Exception {
        CompletableFuture<Message> f = client.say("hej");
        Message first = server.receive(1000);
        Message second = server.receive(1000);
        Message third = server.receive(1000);
        assertEquals(new Message(MessageType.SAY, 1, "hej"), first);
        assertEquals(first, second, "retransmisja z tym samym seq");
        assertEquals(first, third);
        server.send(new Message(MessageType.ACK, 1));
        assertEquals(new Message(MessageType.ACK, 1), f.get(2, TimeUnit.SECONDS));
        assertNull(server.receive(500), "po ACK brak dalszych retransmisji");
    }

    @Test
    void givesUpAfterMaxAttempts() throws Exception {
        CompletableFuture<Message> f = client.move("wschod");
        int count = 0;
        while (server.receive(600) != null) {
            count++;
        }
        assertEquals(5, count, "dokładnie 5 prób");
        ExecutionException e = assertThrows(ExecutionException.class, () -> f.get(1, TimeUnit.SECONDS));
        assertInstanceOf(ServerNotRespondingException.class, e.getCause());
        assertTrue(e.getCause().getMessage().contains("serwer nie odpowiada"));
    }

    @Test
    void commandsAreSentOneAtATimeWithIncreasingSeq() throws Exception {
        CompletableFuture<Message> a = client.say("a");
        CompletableFuture<Message> b = client.say("b");
        Message m1 = server.receive(1000);
        assertEquals(1, m1.seq());
        server.send(new Message(MessageType.ACK, 1));
        Message m2;
        do {
            m2 = server.receive(1000);
        } while (m2 != null && m2.seq() == 1);
        assertNotNull(m2);
        assertEquals(new Message(MessageType.SAY, 2, "b"), m2);
        server.send(new Message(MessageType.ACK, 2));
        assertEquals(MessageType.ACK, a.get(2, TimeUnit.SECONDS).type());
        assertEquals(MessageType.ACK, b.get(2, TimeUnit.SECONDS).type());
    }

    @Test
    void errCompletesCommand() throws Exception {
        CompletableFuture<Message> f = client.move("polnoc");
        server.receive(1000);
        server.send(new Message(MessageType.ERR, 1, "Nie ma wyjścia na północ."));
        Message reply = f.get(2, TimeUnit.SECONDS);
        assertEquals(MessageType.ERR, reply.type());
    }

    @Test
    void lookCompletesOnRoomWithMatchingRe() throws Exception {
        CompletableFuture<Message> f = client.look();
        Message look = server.receive(1000);
        assertEquals(MessageType.LOOK, look.type());
        RoomInfo room = new RoomInfo(look.seq(), "brama", "Brama", "opis", List.of("wschod"), List.of());
        server.send(new Message(MessageType.ROOM, 1, room.toPayload()));
        assertEquals(MessageType.ROOM, f.get(2, TimeUnit.SECONDS).type());
        // Klient potwierdza wiadomość stanu.
        Message ack;
        do {
            ack = server.receive(1000);
        } while (ack != null && ack.type() == MessageType.LOOK);
        assertEquals(new Message(MessageType.ACK, 1), ack);
    }

    @Test
    void tooLongMessageIsRejectedBeforeSending() throws Exception {
        CompletableFuture<Message> f = client.say("ż".repeat(700));
        ExecutionException e = assertThrows(ExecutionException.class, () -> f.get(1, TimeUnit.SECONDS));
        assertInstanceOf(ProtocolException.class, e.getCause());
        assertNull(server.receive(300), "nic nie zostało wysłane");
    }

    @Test
    void stateMessagesAreAckedDeduplicatedAndOrdered() throws Exception {
        // Serwer musi znać adres klienta – klient wysyła PING.
        client.ping();
        server.receive(1000);

        EventInfo e1 = new EventInfo(EventKind.SAY, "Anna", "", "pierwsza");
        EventInfo e2 = new EventInfo(EventKind.SAY, "Anna", "", "druga");
        EventInfo e3 = new EventInfo(EventKind.SAY, "Anna", "", "trzecia");
        server.send(new Message(MessageType.EVENT, 1, e1.toPayload()));
        server.send(new Message(MessageType.EVENT, 3, e3.toPayload())); // luka
        server.send(new Message(MessageType.EVENT, 1, e1.toPayload())); // duplikat
        server.send(new Message(MessageType.EVENT, 2, e2.toPayload()));
        server.send(new Message(MessageType.EVENT, 2, e2.toPayload())); // duplikat

        List<Long> acks = new ArrayList<>();
        Message m;
        while ((m = server.receive(500)) != null) {
            if (m.type() == MessageType.ACK) {
                acks.add(m.seq());
            }
        }
        assertEquals(List.of(1L, 3L, 1L, 2L, 2L), acks, "każda wiadomość stanu jest potwierdzana, także duplikaty");
        assertEquals(List.of(e1, e2, e3), events, "zastosowane raz i w kolejności seq");
        assertEquals(2, client.rejectedStateMessages());
    }
}
