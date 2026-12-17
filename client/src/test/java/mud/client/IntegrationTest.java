package mud.client;

import mud.common.EventInfo;
import mud.common.EventKind;
import mud.common.Message;
import mud.common.MessageType;
import mud.common.PlainPacketSocket;
import mud.common.Protocol;
import mud.common.RoomInfo;
import mud.server.GameLogic;
import mud.server.ServerConfig;
import mud.server.UdpServer;
import mud.server.world.WorldLoader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Testy integracyjne: prawdziwy serwer UDP i kilku prawdziwych klientów na localhost.
 * Mapa domyślna 2x2: brama (start) -wschod-> dziedziniec, brama -poludnie-> kuznia.
 */
class IntegrationTest {
    GameLogic logic;
    UdpServer server;
    int port;
    final List<TestClient> clients = new ArrayList<>();

    @BeforeEach
    void startServer() throws Exception {
        ServerConfig config = ServerConfig.defaults();
        logic = new GameLogic(WorldLoader.loadDefault(), config, s -> { });
        server = new UdpServer(logic, new PlainPacketSocket(new DatagramSocket(0, InetAddress.getLoopbackAddress())),
                config, s -> { });
        server.start();
        port = server.port();
    }

    @AfterEach
    void stop() {
        clients.forEach(TestClient::close);
        server.close();
    }

    TestClient client(String nick, ClientConfig config, int drop, int dup) throws Exception {
        TestClient c = new TestClient(nick, port, config, drop, dup);
        clients.add(c);
        return c;
    }

    TestClient client(String nick) throws Exception {
        return client(nick, ClientConfig.defaults(), 0, 0);
    }

    static boolean is(EventInfo e, EventKind kind, String player) {
        return e.kind() == kind && e.player().equals(player);
    }

    // ------------------------------------------------------------------ bez strat

    @Test
    void threeClientsMoveAndChat() throws Exception {
        TestClient anna = client("Anna");
        TestClient bartek = client("Bartek");
        TestClient celina = client("Celina");
        assertEquals(MessageType.ACK, anna.join().type());
        assertEquals(MessageType.ACK, bartek.join().type());
        assertEquals(MessageType.ACK, celina.join().type());
        anna.awaitWelcome(2000);
        anna.awaitEvent(e -> is(e, EventKind.JOIN, "Celina"), 2000);

        Message look = anna.connection.look().get(2, TimeUnit.SECONDS);
        RoomInfo room = RoomInfo.fromPayload(look.payload());
        assertEquals("brama", room.id());
        assertEquals(List.of("Bartek", "Celina"), room.players());

        // Celina idzie na dziedziniec, potem Anna – ruch Anny widać w obu lokacjach.
        assertEquals(MessageType.ACK, celina.connection.move("wschod").get(2, TimeUnit.SECONDS).type());
        assertEquals(MessageType.ACK, anna.connection.move("wschod").get(2, TimeUnit.SECONDS).type());
        EventInfo exit = bartek.awaitEvent(e -> is(e, EventKind.EXIT, "Anna"), 2000);
        assertEquals("wschod", exit.direction());
        EventInfo enter = celina.awaitEvent(e -> is(e, EventKind.ENTER, "Anna"), 2000);
        assertEquals("zachod", enter.direction());

        // SAY dociera tylko do tej samej lokacji.
        assertEquals(MessageType.ACK, anna.connection.say("Cześć | Celina").get(2, TimeUnit.SECONDS).type());
        celina.awaitEvent(e -> e.kind() == EventKind.SAY && e.text().equals("Cześć | Celina"), 2000);
        Thread.sleep(300);
        assertTrue(bartek.events.stream().noneMatch(e -> e.kind() == EventKind.SAY), "Bartek jest w innej lokacji");
        assertTrue(anna.events.stream().noneMatch(e -> e.kind() == EventKind.SAY), "nadawca nie dostaje EVENT");

        // LEAVE – pozostali w lokacji dostają powiadomienie.
        assertEquals(MessageType.ACK, anna.connection.leave().get(2, TimeUnit.SECONDS).type());
        celina.awaitEvent(e -> is(e, EventKind.LEAVE, "Anna"), 2000);
        assertEquals(List.of("Bartek", "Celina"), logic.nicks());
    }

    @Test
    void duplicateNickIsRejected() throws Exception {
        assertEquals(MessageType.ACK, client("Anna").join().type());
        Message reply = client("anna").join();
        assertEquals(MessageType.ERR, reply.type());
        assertTrue(reply.payload().contains("zajęty"), reply.payload());
        assertEquals(1, logic.playerCount());
    }

    @Test
    void wrongDirectionKeepsPlayerInPlace() throws Exception {
        TestClient anna = client("Anna");
        anna.join();
        Message reply = anna.connection.move("polnoc").get(2, TimeUnit.SECONDS);
        assertEquals(MessageType.ERR, reply.type());
        assertTrue(reply.payload().contains("Nie ma wyjścia"), reply.payload());
        Message unknown = anna.connection.move("do gory").get(2, TimeUnit.SECONDS);
        assertEquals(MessageType.ERR, unknown.type());
        RoomInfo room = RoomInfo.fromPayload(anna.connection.look().get(2, TimeUnit.SECONDS).payload());
        assertEquals("brama", room.id());
    }

    @Test
    void repeatedSayAppearsOnlyOnce() throws Exception {
        TestClient bartek = client("Bartek");
        bartek.join();

        // "Ręczny" klient wysyła ten sam SAY trzy razy (symulacja retransmisji po zgubionym ACK).
        try (DatagramSocket raw = new DatagramSocket(0, InetAddress.getLoopbackAddress())) {
            raw.setSoTimeout(2000);
            InetSocketAddress srv = new InetSocketAddress(InetAddress.getLoopbackAddress(), port);
            sendRaw(raw, srv, new Message(MessageType.JOIN, 1, "Anna"));
            for (int i = 0; i < 3; i++) {
                sendRaw(raw, srv, new Message(MessageType.SAY, 2, "tylko raz"));
            }
            int acks = 0;
            long end = System.currentTimeMillis() + 1500;
            while (System.currentTimeMillis() < end) {
                Message m = receiveRaw(raw);
                if (m == null) {
                    break;
                }
                if (m.type() == MessageType.ACK && m.seq() == 2) {
                    acks++;
                }
                if (m.type().isServerState()) {
                    sendRaw(raw, srv, new Message(MessageType.ACK, m.seq()));
                }
            }
            assertEquals(3, acks, "każda retransmisja dostaje ACK");
        }
        bartek.awaitEvent(e -> e.kind() == EventKind.SAY, 2000);
        Thread.sleep(1000); // czas na ewentualne (błędne) kolejne kopie
        assertEquals(1, bartek.events.stream().filter(e -> e.kind() == EventKind.SAY).count());
    }

    // ------------------------------------------------------------------ zawodna sieć

    /**
     * 30% strat i 20% duplikatów na każdym kliencie (w obu kierunkach). Przy stratach po obu
     * stronach jedna próba udaje się z p = 0,7 * 0,7 = 0,49, więc 5 prób zawodzi w ~3,5%
     * przypadków. Ten test sprawdza poprawność dostarczania (raz, w kolejności), dlatego
     * daje komendom 10 prób (zawodzi w ~0,1%); sam limit 5 prób sprawdza ClientConnectionTest.
     */
    @Test
    void lossyNetworkDeliversEverythingExactlyOnceInOrder() throws Exception {
        ClientConfig config = ClientConfig.defaults().withMaxAttempts(10);
        TestClient anna = client("Anna", config, 30, 20);
        TestClient bartek = client("Bartek", config, 30, 20);
        TestClient celina = client("Celina", config, 30, 20);
        assertEquals(MessageType.ACK, anna.join().type());
        assertEquals(MessageType.ACK, bartek.join().type());
        assertEquals(MessageType.ACK, celina.join().type());
        anna.awaitWelcome(10_000);
        bartek.awaitWelcome(10_000);
        celina.awaitWelcome(10_000);

        int n = 15;
        for (int i = 1; i <= n; i++) {
            Message r = anna.connection.say("wiadomość nr " + i + " | zażółć").get(30, TimeUnit.SECONDS);
            assertEquals(MessageType.ACK, r.type());
        }
        for (TestClient listener : List.of(bartek, celina)) {
            listener.awaitCount(e -> e.kind() == EventKind.SAY, n, 20_000);
            Thread.sleep(1500); // czas na ewentualne duplikaty
            List<String> texts = listener.events.stream()
                    .filter(e -> e.kind() == EventKind.SAY).map(EventInfo::text).toList();
            List<String> expected = new ArrayList<>();
            for (int i = 1; i <= n; i++) {
                expected.add("wiadomość nr " + i + " | zażółć");
            }
            assertEquals(expected, texts, listener.nick + ": każda wypowiedź dokładnie raz, w kolejności");
        }

        // Ruch widoczny w obu lokacjach także przy stratach.
        assertEquals(MessageType.ACK, celina.connection.move("wschod").get(30, TimeUnit.SECONDS).type());
        assertEquals(MessageType.ACK, anna.connection.move("wschod").get(30, TimeUnit.SECONDS).type());
        bartek.awaitEvent(e -> is(e, EventKind.EXIT, "Anna"), 20_000);
        celina.awaitEvent(e -> is(e, EventKind.ENTER, "Anna"), 20_000);
        assertEquals("dziedziniec", logic.roomOf("Anna").orElseThrow());
        assertEquals(3, logic.playerCount());

        long lossEvents = clients.stream().mapToLong(c -> c.lossy.droppedIncoming() + c.lossy.droppedOutgoing()
                + c.lossy.duplicatedIncoming() + c.lossy.duplicatedOutgoing()).sum();
        assertTrue(lossEvents > 20, "symulacja strat faktycznie działała: " + lossEvents);
    }

    // ------------------------------------------------------------------ timeout

    @Test
    void silentPlayerDisappearsAfter15Seconds() throws Exception {
        TestClient observer = client("Obserwator");
        observer.join();
        observer.connection.startHeartbeat(); // obserwator wysyła PING, więc pozostaje w grze

        long lastGhostActivity;
        try (DatagramSocket raw = new DatagramSocket(0, InetAddress.getLoopbackAddress())) {
            raw.setSoTimeout(1000);
            InetSocketAddress srv = new InetSocketAddress(InetAddress.getLoopbackAddress(), port);
            sendRaw(raw, srv, new Message(MessageType.JOIN, 1, "Duch"));
            Message ack = receiveRaw(raw);
            assertEquals(new Message(MessageType.ACK, 1), ack);
            lastGhostActivity = System.currentTimeMillis();
            // Duch milknie (nie wysyła nawet ACK ani PING).
        }
        observer.awaitEvent(e -> is(e, EventKind.JOIN, "Duch"), 2000);
        assertEquals(2, logic.playerCount());

        observer.awaitEvent(e -> is(e, EventKind.TIMEOUT, "Duch"), 20_000);
        long elapsed = System.currentTimeMillis() - lastGhostActivity;
        assertTrue(elapsed >= Protocol.INACTIVITY_TIMEOUT_MS - 100, "usunięty za wcześnie: " + elapsed + " ms");
        assertEquals(List.of("Obserwator"), logic.nicks(), "obserwator z heartbeatem pozostaje w grze");
        assertFalse(observer.connection.isConnectionLost());
    }

    // ------------------------------------------------------------------ pomocnicze

    static void sendRaw(DatagramSocket s, InetSocketAddress to, Message m) throws Exception {
        byte[] d = m.encode();
        s.send(new DatagramPacket(d, d.length, to));
    }

    static Message receiveRaw(DatagramSocket s) throws Exception {
        byte[] buf = new byte[Protocol.RECEIVE_BUFFER_BYTES];
        DatagramPacket p = new DatagramPacket(buf, buf.length);
        try {
            s.receive(p);
        } catch (java.net.SocketTimeoutException e) {
            return null;
        }
        return Message.decode(p.getData(), p.getOffset(), p.getLength());
    }
}
