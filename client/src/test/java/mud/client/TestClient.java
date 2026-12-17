package mud.client;

import mud.common.EventInfo;
import mud.common.LossySocket;
import mud.common.Message;
import mud.common.PacketSocket;
import mud.common.PlainPacketSocket;
import mud.common.RoomInfo;
import mud.common.WelcomeInfo;

import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * Klient do testów integracyjnych: prawdziwy {@link ClientConnection} (opcjonalnie nad
 * {@link LossySocket}) zapisujący wszystkie otrzymane zdarzenia.
 */
final class TestClient implements ClientListener, AutoCloseable {
    final String nick;
    final ClientConnection connection;
    final LossySocket lossy;
    final List<EventInfo> events = new CopyOnWriteArrayList<>();
    final List<RoomInfo> rooms = new CopyOnWriteArrayList<>();
    volatile WelcomeInfo welcome;

    TestClient(String nick, int serverPort, ClientConfig config, int drop, int dup) throws Exception {
        this.nick = nick;
        PacketSocket socket = new PlainPacketSocket(new DatagramSocket(0, InetAddress.getLoopbackAddress()));
        this.lossy = drop > 0 || dup > 0 ? new LossySocket(socket, drop, dup) : null;
        this.connection = new ClientConnection(lossy != null ? lossy : socket,
                new InetSocketAddress(InetAddress.getLoopbackAddress(), serverPort), config, this);
        connection.start();
    }

    Message join() throws Exception {
        return connection.join(nick).get(30, TimeUnit.SECONDS);
    }

    @Override
    public void onWelcome(WelcomeInfo w) {
        welcome = w;
    }

    @Override
    public void onRoom(RoomInfo room) {
        rooms.add(room);
    }

    @Override
    public void onEvent(EventInfo event) {
        events.add(event);
    }

    /** Czeka, aż wśród zdarzeń pojawi się pasujące. */
    EventInfo awaitEvent(Predicate<EventInfo> p, long timeoutMs) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            for (EventInfo e : events) {
                if (p.test(e)) {
                    return e;
                }
            }
            Thread.sleep(20);
        }
        throw new AssertionError(nick + ": nie doczekano się zdarzenia; otrzymane: " + events);
    }

    /** Czeka, aż liczba pasujących zdarzeń osiągnie {@code count}. */
    void awaitCount(Predicate<EventInfo> p, int count, long timeoutMs) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            if (events.stream().filter(p).count() >= count) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError(nick + ": oczekiwano " + count + " zdarzeń, otrzymane: " + events);
    }

    void awaitWelcome(long timeoutMs) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (welcome == null && System.currentTimeMillis() < end) {
            Thread.sleep(20);
        }
        if (welcome == null) {
            throw new AssertionError(nick + ": brak WELCOME");
        }
    }

    @Override
    public void close() {
        connection.close();
    }
}
