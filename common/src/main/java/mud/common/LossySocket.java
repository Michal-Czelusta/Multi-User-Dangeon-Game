package mud.common;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.SocketAddress;
import java.net.SocketException;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Cienka warstwa nad gniazdem UDP symulująca zawodną sieć. Działa w <b>obu kierunkach</b>:
 * <ul>
 *   <li>wysyłanie: z prawdopodobieństwem {@code drop}% datagram nie jest wysyłany,
 *       a z prawdopodobieństwem {@code dup}% jest wysyłany dwa razy;</li>
 *   <li>odbiór: z prawdopodobieństwem {@code drop}% odebrany datagram jest wyrzucany,
 *       a z prawdopodobieństwem {@code dup}% kolejne wywołanie {@link #receive} zwróci go ponownie.</li>
 * </ul>
 */
public final class LossySocket implements PacketSocket {
    private final PacketSocket delegate;
    private final int dropPercent;
    private final int dupPercent;
    private final Random random;
    private final Object receiveLock = new Object();

    /** Datagram odebrany do zduplikowania przy następnym {@link #receive}. */
    private byte[] pendingData;
    private SocketAddress pendingAddress;

    private final AtomicLong droppedOutgoing = new AtomicLong();
    private final AtomicLong duplicatedOutgoing = new AtomicLong();
    private final AtomicLong droppedIncoming = new AtomicLong();
    private final AtomicLong duplicatedIncoming = new AtomicLong();

    public LossySocket(PacketSocket delegate, int dropPercent, int dupPercent) {
        this(delegate, dropPercent, dupPercent, new Random());
    }

    public LossySocket(PacketSocket delegate, int dropPercent, int dupPercent, Random random) {
        if (dropPercent < 0 || dropPercent > 100 || dupPercent < 0 || dupPercent > 100) {
            throw new IllegalArgumentException("procent strat/duplikatów musi być w zakresie 0..100");
        }
        this.delegate = delegate;
        this.dropPercent = dropPercent;
        this.dupPercent = dupPercent;
        this.random = random;
    }

    private boolean roll(int percent) {
        return percent > 0 && random.nextInt(100) < percent;
    }

    @Override
    public void send(DatagramPacket packet) throws IOException {
        if (roll(dropPercent)) {
            droppedOutgoing.incrementAndGet();
            return;
        }
        delegate.send(packet);
        if (roll(dupPercent)) {
            duplicatedOutgoing.incrementAndGet();
            delegate.send(packet);
        }
    }

    @Override
    public void receive(DatagramPacket packet) throws IOException {
        synchronized (receiveLock) {
            if (pendingData != null) {
                fill(packet, pendingData, pendingAddress);
                pendingData = null;
                pendingAddress = null;
                return;
            }
            while (true) {
                delegate.receive(packet);
                if (roll(dropPercent)) {
                    droppedIncoming.incrementAndGet();
                    continue;
                }
                if (roll(dupPercent)) {
                    duplicatedIncoming.incrementAndGet();
                    pendingData = Arrays.copyOfRange(packet.getData(), packet.getOffset(),
                            packet.getOffset() + packet.getLength());
                    pendingAddress = packet.getSocketAddress();
                }
                return;
            }
        }
    }

    private static void fill(DatagramPacket packet, byte[] data, SocketAddress address) {
        byte[] buffer = packet.getData();
        int length = Math.min(data.length, buffer.length - packet.getOffset());
        System.arraycopy(data, 0, buffer, packet.getOffset(), length);
        packet.setData(buffer, packet.getOffset(), length);
        packet.setSocketAddress(address);
    }

    public long droppedOutgoing() {
        return droppedOutgoing.get();
    }

    public long duplicatedOutgoing() {
        return duplicatedOutgoing.get();
    }

    public long droppedIncoming() {
        return droppedIncoming.get();
    }

    public long duplicatedIncoming() {
        return duplicatedIncoming.get();
    }

    @Override
    public void setSoTimeout(int timeoutMs) throws SocketException {
        delegate.setSoTimeout(timeoutMs);
    }

    @Override
    public SocketAddress getLocalSocketAddress() {
        return delegate.getLocalSocketAddress();
    }

    @Override
    public int getLocalPort() {
        return delegate.getLocalPort();
    }

    @Override
    public boolean isClosed() {
        return delegate.isClosed();
    }

    @Override
    public void close() {
        delegate.close();
    }
}
