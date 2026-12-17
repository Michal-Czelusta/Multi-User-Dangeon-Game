package mud.common;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.SocketAddress;
import java.net.SocketException;

/**
 * Gniazdo datagramowe używane przez serwer i klienta. Pozwala podmienić zwykły
 * {@link java.net.DatagramSocket} na {@link LossySocket} symulujący straty i duplikaty.
 */
public interface PacketSocket extends AutoCloseable {

    void send(DatagramPacket packet) throws IOException;

    /** Blokujący odbiór; respektuje {@link #setSoTimeout(int)}. */
    void receive(DatagramPacket packet) throws IOException;

    void setSoTimeout(int timeoutMs) throws SocketException;

    SocketAddress getLocalSocketAddress();

    int getLocalPort();

    boolean isClosed();

    @Override
    void close();
}
