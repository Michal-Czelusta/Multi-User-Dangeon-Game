package mud.client;

import mud.common.Message;
import mud.common.MessageType;
import mud.common.PlainPacketSocket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Heartbeat klienta ze skróconymi czasami (PING co 200 ms, utrata po 1,5 s bez PONG).
 */
class HeartbeatTest {
    FakeServer server;
    ClientConnection client;
    final CountDownLatch lost = new CountDownLatch(1);

    void start() throws Exception {
        server = new FakeServer();
        client = new ClientConnection(new PlainPacketSocket(new DatagramSocket(0, InetAddress.getLoopbackAddress())),
                server.address(), new ClientConfig(100, 5, 200, 1500), new ClientListener() {
            @Override
            public void onConnectionLost() {
                lost.countDown();
            }
        });
        client.start();
        client.startHeartbeat();
    }

    @AfterEach
    void tearDown() {
        client.close();
        server.close();
    }

    @Test
    void pingsAreSentPeriodicallyAndPongKeepsConnectionAlive() throws Exception {
        start();
        long end = System.currentTimeMillis() + 3000;
        int pings = 0;
        while (System.currentTimeMillis() < end) {
            Message m = server.receive(500);
            if (m != null && m.type() == MessageType.PING) {
                pings++;
                server.send(new Message(MessageType.PONG, m.seq()));
            }
        }
        assertTrue(pings >= 10, "PING co ok. 200 ms, było: " + pings);
        assertFalse(client.isConnectionLost());
        assertEquals(1, lost.getCount());
    }

    @Test
    void missingPongReportsConnectionLost() throws Exception {
        start();
        long started = System.nanoTime();
        assertTrue(lost.await(5, TimeUnit.SECONDS), "brak zgłoszenia utraty połączenia");
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        assertTrue(elapsedMs >= 1400, "zgłoszono za wcześnie: " + elapsedMs + " ms");
        assertTrue(client.isConnectionLost());
    }
}
