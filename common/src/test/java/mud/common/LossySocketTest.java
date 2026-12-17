package mud.common;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.SocketException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class LossySocketTest {
    static final SocketAddress PEER = new InetSocketAddress("127.0.0.1", 9999);

    /** Gniazdo w pamięci: zapisuje wysłane dane, oddaje dane z kolejki "przychodzącej". */
    static final class FakeSocket implements PacketSocket {
        final List<byte[]> sent = new ArrayList<>();
        final Deque<byte[]> incoming = new ArrayDeque<>();
        boolean closed;

        @Override
        public void send(DatagramPacket p) {
            sent.add(Arrays.copyOfRange(p.getData(), p.getOffset(), p.getOffset() + p.getLength()));
        }

        @Override
        public void receive(DatagramPacket p) throws IOException {
            byte[] data = incoming.poll();
            if (data == null) {
                throw new java.net.SocketTimeoutException("brak danych");
            }
            System.arraycopy(data, 0, p.getData(), p.getOffset(), data.length);
            p.setLength(data.length);
            p.setSocketAddress(PEER);
        }

        @Override
        public void setSoTimeout(int timeoutMs) throws SocketException {
        }

        @Override
        public SocketAddress getLocalSocketAddress() {
            return null;
        }

        @Override
        public int getLocalPort() {
            return 0;
        }

        @Override
        public boolean isClosed() {
            return closed;
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    static DatagramPacket packet(String text) {
        byte[] d = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return new DatagramPacket(d, d.length, PEER);
    }

    static String receive(PacketSocket s) throws IOException {
        byte[] buf = new byte[100];
        DatagramPacket p = new DatagramPacket(buf, buf.length);
        s.receive(p);
        return new String(p.getData(), p.getOffset(), p.getLength(), java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test
    void zeroPercentIsTransparent() throws IOException {
        FakeSocket fake = new FakeSocket();
        LossySocket lossy = new LossySocket(fake, 0, 0, new Random(1));
        for (int i = 0; i < 100; i++) {
            lossy.send(packet("m" + i));
            fake.incoming.add(("r" + i).getBytes());
        }
        assertEquals(100, fake.sent.size());
        for (int i = 0; i < 100; i++) {
            assertEquals("r" + i, receive(lossy));
        }
    }

    @Test
    void dropAllOutgoing() throws IOException {
        FakeSocket fake = new FakeSocket();
        LossySocket lossy = new LossySocket(fake, 100, 0, new Random(1));
        lossy.send(packet("x"));
        assertTrue(fake.sent.isEmpty());
        assertEquals(1, lossy.droppedOutgoing());
    }

    @Test
    void duplicateAllOutgoing() throws IOException {
        FakeSocket fake = new FakeSocket();
        LossySocket lossy = new LossySocket(fake, 0, 100, new Random(1));
        lossy.send(packet("x"));
        assertEquals(2, fake.sent.size());
        assertEquals(1, lossy.duplicatedOutgoing());
    }

    @Test
    void duplicateIncomingReturnsSameDatagramTwice() throws IOException {
        FakeSocket fake = new FakeSocket();
        LossySocket lossy = new LossySocket(fake, 0, 100, new Random(1));
        fake.incoming.add("pierwszy".getBytes());
        assertEquals("pierwszy", receive(lossy));
        assertEquals("pierwszy", receive(lossy), "duplikat zwrócony przy kolejnym odbiorze");
        assertEquals(1, lossy.duplicatedIncoming());
    }

    @Test
    void dropIncomingSkipsDatagrams() {
        FakeSocket fake = new FakeSocket();
        LossySocket lossy = new LossySocket(fake, 100, 0, new Random(1));
        fake.incoming.add("a".getBytes());
        fake.incoming.add("b".getBytes());
        assertThrows(java.net.SocketTimeoutException.class, () -> receive(lossy));
        assertEquals(2, lossy.droppedIncoming());
    }

    @Test
    void ratesAreRoughlyAsConfiguredInBothDirections() throws IOException {
        FakeSocket fake = new FakeSocket();
        LossySocket lossy = new LossySocket(fake, 30, 20, new Random(42));
        int n = 10_000;
        for (int i = 0; i < n; i++) {
            lossy.send(packet("x"));
        }
        double dropRate = lossy.droppedOutgoing() / (double) n;
        double dupRate = lossy.duplicatedOutgoing() / (double) (n - lossy.droppedOutgoing());
        assertEquals(0.30, dropRate, 0.03);
        assertEquals(0.20, dupRate, 0.03);

        for (int i = 0; i < n; i++) {
            fake.incoming.add("y".getBytes());
        }
        int received = 0;
        while (true) {
            try {
                receive(lossy);
                received++;
            } catch (java.net.SocketTimeoutException e) {
                break;
            }
        }
        assertEquals(0.30, lossy.droppedIncoming() / (double) n, 0.03);
        assertEquals(n - lossy.droppedIncoming() + lossy.duplicatedIncoming(), received);
    }

    @Test
    void invalidPercentIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new LossySocket(new FakeSocket(), 101, 0));
        assertThrows(IllegalArgumentException.class, () -> new LossySocket(new FakeSocket(), 0, -1));
    }
}
