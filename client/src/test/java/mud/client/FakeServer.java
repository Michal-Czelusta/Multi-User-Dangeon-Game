package mud.client;

import mud.common.Message;
import mud.common.Protocol;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.SocketTimeoutException;

/**
 * "Ręczny" serwer na surowym gnieździe do testów klienta.
 */
final class FakeServer implements AutoCloseable {
    final DatagramSocket socket;
    SocketAddress lastClient;

    FakeServer() throws Exception {
        socket = new DatagramSocket(0, InetAddress.getLoopbackAddress());
        socket.setSoTimeout(3000);
    }

    InetSocketAddress address() {
        return new InetSocketAddress(InetAddress.getLoopbackAddress(), socket.getLocalPort());
    }

    /** Odbiera wiadomość albo zwraca null po timeoucie. */
    Message receive(int timeoutMs) throws Exception {
        socket.setSoTimeout(timeoutMs);
        byte[] buf = new byte[Protocol.RECEIVE_BUFFER_BYTES];
        DatagramPacket p = new DatagramPacket(buf, buf.length);
        try {
            socket.receive(p);
        } catch (SocketTimeoutException e) {
            return null;
        }
        lastClient = p.getSocketAddress();
        return Message.decode(p.getData(), p.getOffset(), p.getLength());
    }

    void send(Message m) throws Exception {
        byte[] d = m.encode();
        socket.send(new DatagramPacket(d, d.length, lastClient));
    }

    @Override
    public void close() {
        socket.close();
    }
}
