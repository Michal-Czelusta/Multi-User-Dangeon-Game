package mud.server;

import mud.common.Message;
import mud.common.MessageType;
import mud.common.PlainPacketSocket;
import mud.common.Protocol;
import mud.server.world.WorldLoader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Test warstwy sieciowej serwera na localhost, z "ręcznym" klientem na surowym gnieździe.
 */
class UdpServerTest {
    UdpServer server;
    DatagramSocket client;
    InetSocketAddress serverAddress;

    @BeforeEach
    void setUp() throws Exception {
        ServerConfig config = ServerConfig.defaults();
        server = new UdpServer(new GameLogic(WorldLoader.loadDefault(), config, s -> { }),
                new PlainPacketSocket(new DatagramSocket(0, InetAddress.getLoopbackAddress())), config, s -> { });
        server.start();
        serverAddress = new InetSocketAddress(InetAddress.getLoopbackAddress(), server.port());
        client = new DatagramSocket(0, InetAddress.getLoopbackAddress());
        client.setSoTimeout(2000);
    }

    @AfterEach
    void tearDown() {
        client.close();
        server.close();
    }

    void sendRaw(byte[] data) throws Exception {
        client.send(new DatagramPacket(data, data.length, serverAddress));
    }

    Message receive() throws Exception {
        byte[] buf = new byte[Protocol.RECEIVE_BUFFER_BYTES];
        DatagramPacket p = new DatagramPacket(buf, buf.length);
        client.receive(p);
        return Message.decode(p.getData(), p.getOffset(), p.getLength());
    }

    @Test
    void garbageGetsErrAndServerKeepsWorking() throws Exception {
        sendRaw("śmieci bez separatora".getBytes(StandardCharsets.UTF_8));
        assertEquals(MessageType.ERR, receive().type());

        sendRaw(new byte[]{(byte) 0xFF, (byte) 0xFE, '|', '1', '|'});
        assertEquals(MessageType.ERR, receive().type());

        sendRaw(("SAY|1|" + "x".repeat(1500)).getBytes(StandardCharsets.UTF_8));
        Message tooLong = receive();
        assertEquals(MessageType.ERR, tooLong.type());
        assertTrue(tooLong.payload().contains("za długi"), tooLong.payload());

        sendRaw(new byte[0]);
        assertEquals(MessageType.ERR, receive().type());

        // Serwer nadal działa: poprawny JOIN.
        sendRaw(new Message(MessageType.JOIN, 1, "Anna").encode());
        assertEquals(new Message(MessageType.ACK, 1), receive());
        assertEquals(MessageType.WELCOME, receive().type());
    }
}
