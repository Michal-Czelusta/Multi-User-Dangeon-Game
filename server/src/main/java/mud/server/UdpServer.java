package mud.server;

import mud.common.Message;
import mud.common.PacketSocket;
import mud.common.Protocol;
import mud.common.ProtocolException;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.SocketAddress;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Warstwa sieciowa serwera: wątek odbiorczy dekoduje datagramy i przekazuje je do
 * {@link GameLogic}, a wątek sprzątający cyklicznie wywołuje {@link GameLogic#tick(long)}
 * (retransmisje wiadomości stanu, usuwanie nieaktywnych graczy).
 */
public final class UdpServer implements AutoCloseable {
    private final GameLogic logic;
    private final PacketSocket socket;
    private final ServerConfig config;
    private final Consumer<String> log;
    private final ScheduledExecutorService ticker;
    private final Thread receiver;
    private volatile boolean running;

    public UdpServer(GameLogic logic, PacketSocket socket, ServerConfig config, Consumer<String> log) {
        this.logic = logic;
        this.socket = socket;
        this.config = config;
        this.log = log;
        this.ticker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "serwer-sprzatanie");
            t.setDaemon(true);
            return t;
        });
        this.receiver = new Thread(this::receiveLoop, "serwer-odbior");
        this.receiver.setDaemon(true);
    }

    public void start() {
        running = true;
        receiver.start();
        ticker.scheduleAtFixedRate(this::tick, config.tickIntervalMs(), config.tickIntervalMs(),
                TimeUnit.MILLISECONDS);
    }

    public int port() {
        return socket.getLocalPort();
    }

    private void receiveLoop() {
        byte[] buffer = new byte[Protocol.RECEIVE_BUFFER_BYTES];
        while (running) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
            } catch (IOException e) {
                if (running && !socket.isClosed()) {
                    log.accept("Błąd odbioru: " + e.getMessage());
                }
                continue;
            }
            SocketAddress from = packet.getSocketAddress();
            try {
                List<Outgoing> out;
                try {
                    Message msg = Message.decode(packet.getData(), packet.getOffset(), packet.getLength());
                    out = logic.handle(from, msg, System.currentTimeMillis());
                } catch (ProtocolException e) {
                    out = logic.handleMalformed(from, e.getMessage());
                }
                send(out);
            } catch (RuntimeException e) {
                // Żaden datagram nie może zatrzymać serwera.
                log.accept("Nieoczekiwany błąd obsługi datagramu od " + from + ": " + e);
            }
        }
    }

    private void tick() {
        try {
            send(logic.tick(System.currentTimeMillis()));
        } catch (RuntimeException e) {
            log.accept("Błąd wątku sprzątającego: " + e);
        }
    }

    private void send(List<Outgoing> messages) {
        for (Outgoing o : messages) {
            try {
                byte[] data = o.message().encode();
                socket.send(new DatagramPacket(data, data.length, o.to()));
            } catch (ProtocolException e) {
                log.accept("Nie wysłano wiadomości do " + o.to() + ": " + e.getMessage());
            } catch (IOException e) {
                if (!socket.isClosed()) {
                    log.accept("Błąd wysyłania do " + o.to() + ": " + e.getMessage());
                }
            }
        }
    }

    @Override
    public void close() {
        running = false;
        ticker.shutdownNow();
        socket.close();
        try {
            receiver.join(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
