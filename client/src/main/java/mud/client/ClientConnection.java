package mud.client;

import mud.common.EventInfo;
import mud.common.Message;
import mud.common.MessageType;
import mud.common.PacketSocket;
import mud.common.Protocol;
import mud.common.ProtocolException;
import mud.common.RoomInfo;
import mud.common.WelcomeInfo;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.SocketAddress;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Połączenie klienta z serwerem nad UDP z własną niezawodnością:
 * <ul>
 *   <li>wątek nadawczy wysyła komendy po kolei (stop-and-wait) z rosnącym seq,
 *       retransmituje co {@code retransmitTimeoutMs}, maksymalnie {@code maxAttempts} prób;</li>
 *   <li>wątek odbiorczy kończy oczekujące komendy (ACK/ERR/PONG/ROOM z re=seq),
 *       potwierdza wiadomości stanu i przekazuje je w kolejności seq do {@link ClientListener}.</li>
 * </ul>
 * Komendy zwracają {@link CompletableFuture} z wiadomością kończącą (ACK, ERR, ROOM, PONG)
 * albo kończą się wyjątkiem {@link ServerNotRespondingException} / {@link ProtocolException}.
 */
public final class ClientConnection implements AutoCloseable {
    private final PacketSocket socket;
    private final SocketAddress server;
    private final ClientConfig config;
    private final ClientListener listener;

    private final BlockingQueue<Request> queue = new LinkedBlockingQueue<>();
    private final StateSequencer sequencer = new StateSequencer();
    private volatile InFlight inFlight;
    private volatile boolean running;
    private long nextSeq = 1; // tylko wątek nadawczy
    private Thread sender;
    private Thread receiver;
    private Thread heartbeat;
    /** Czas (System.nanoTime) ostatniego PONG albo startu połączenia. */
    private volatile long lastPongNanos;
    private volatile boolean pingPending;
    private volatile boolean connectionLost;

    private record Request(MessageType type, String payload, CompletableFuture<Message> future) {
    }

    private record InFlight(MessageType type, long seq, CompletableFuture<Message> future) {
    }

    public ClientConnection(PacketSocket socket, SocketAddress server, ClientConfig config, ClientListener listener) {
        this.socket = socket;
        this.server = server;
        this.config = config;
        this.listener = listener;
    }

    public void start() {
        running = true;
        receiver = Thread.ofVirtual().name("klient-odbior").start(this::receiveLoop);
        sender = Thread.ofVirtual().name("klient-nadawanie").start(this::sendLoop);
    }

    /**
     * Uruchamia heartbeat: PING co {@code pingIntervalMs}; jeśli przez {@code pongTimeoutMs}
     * nie przyjdzie żaden PONG, wywołuje {@link ClientListener#onConnectionLost()} (jeden raz).
     */
    public void startHeartbeat() {
        lastPongNanos = System.nanoTime();
        heartbeat = Thread.ofVirtual().name("klient-heartbeat").start(this::heartbeatLoop);
    }

    private void heartbeatLoop() {
        long lastPingNanos = System.nanoTime();
        try {
            while (running) {
                Thread.sleep(Math.min(100, config.pingIntervalMs()));
                long now = System.nanoTime();
                if (millisSince(lastPongNanos, now) > config.pongTimeoutMs()) {
                    if (!connectionLost) {
                        connectionLost = true;
                        listener.onConnectionLost();
                    }
                    return;
                }
                if (millisSince(lastPingNanos, now) >= config.pingIntervalMs() && !pingPending) {
                    lastPingNanos = now;
                    pingPending = true;
                    ping().whenComplete((r, e) -> pingPending = false);
                }
            }
        } catch (InterruptedException e) {
            // zamknięcie połączenia
        }
    }

    private static long millisSince(long startNanos, long nowNanos) {
        return TimeUnit.NANOSECONDS.toMillis(nowNanos - startNanos);
    }

    /** Czy heartbeat uznał połączenie za utracone. */
    public boolean isConnectionLost() {
        return connectionLost;
    }

    // ------------------------------------------------------------------ komendy

    public CompletableFuture<Message> join(String nick) {
        return submit(MessageType.JOIN, nick);
    }

    public CompletableFuture<Message> leave() {
        return submit(MessageType.LEAVE, "");
    }

    public CompletableFuture<Message> move(String direction) {
        return submit(MessageType.MOVE, direction);
    }

    public CompletableFuture<Message> look() {
        return submit(MessageType.LOOK, "");
    }

    public CompletableFuture<Message> say(String text) {
        return submit(MessageType.SAY, text);
    }

    public CompletableFuture<Message> ping() {
        return submit(MessageType.PING, "");
    }

    /**
     * Dodaje komendę do kolejki nadawczej. Za długa wiadomość jest odrzucana od razu,
     * zanim cokolwiek trafi do sieci.
     */
    public CompletableFuture<Message> submit(MessageType type, String payload) {
        if (!type.isClientCommand()) {
            throw new IllegalArgumentException("to nie jest komenda klienta: " + type);
        }
        CompletableFuture<Message> future = new CompletableFuture<>();
        try {
            // Sprawdzenie limitu z najdłuższym realnym seq, zanim komenda trafi do kolejki.
            new Message(type, 999_999_999L, payload).encode();
        } catch (ProtocolException e) {
            future.completeExceptionally(e);
            return future;
        }
        if (!running) {
            future.completeExceptionally(new IllegalStateException("połączenie zamknięte"));
            return future;
        }
        queue.add(new Request(type, payload, future));
        return future;
    }

    // ------------------------------------------------------------------ nadawanie

    private void sendLoop() {
        try {
            while (running) {
                Request r = queue.take();
                execute(r);
            }
        } catch (InterruptedException e) {
            // zamknięcie połączenia
        }
        failPending();
    }

    private void execute(Request r) throws InterruptedException {
        long seq = nextSeq++;
        Message message = new Message(r.type(), seq, r.payload());
        byte[] data;
        try {
            data = message.encode();
        } catch (ProtocolException e) {
            r.future().completeExceptionally(e);
            return;
        }
        inFlight = new InFlight(r.type(), seq, r.future());
        try {
            for (int attempt = 1; attempt <= config.maxAttempts() && running; attempt++) {
                try {
                    socket.send(new DatagramPacket(data, data.length, server));
                } catch (IOException e) {
                    if (socket.isClosed()) {
                        break;
                    }
                }
                try {
                    r.future().get(config.retransmitTimeoutMs(), TimeUnit.MILLISECONDS);
                    return;
                } catch (TimeoutException e) {
                    // brak odpowiedzi – kolejna próba
                } catch (ExecutionException e) {
                    return;
                }
            }
            r.future().completeExceptionally(new ServerNotRespondingException(
                    "serwer nie odpowiada (" + r.type() + ", " + config.maxAttempts() + " prób)"));
        } finally {
            inFlight = null;
        }
    }

    private void failPending() {
        Request r;
        while ((r = queue.poll()) != null) {
            r.future().completeExceptionally(new IllegalStateException("połączenie zamknięte"));
        }
    }

    // ------------------------------------------------------------------ odbiór

    private void receiveLoop() {
        byte[] buffer = new byte[Protocol.RECEIVE_BUFFER_BYTES];
        while (running) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
            } catch (IOException e) {
                if (socket.isClosed()) {
                    return;
                }
                continue;
            }
            Message m;
            try {
                m = Message.decode(packet.getData(), packet.getOffset(), packet.getLength());
            } catch (ProtocolException e) {
                continue; // uszkodzony datagram od serwera – ignorujemy
            }
            try {
                dispatch(m);
            } catch (RuntimeException e) {
                listener.onServerError("Błąd obsługi wiadomości: " + e);
            }
        }
    }

    private void dispatch(Message m) {
        switch (m.type()) {
            case ACK, PONG, ERR -> handleReply(m);
            case WELCOME, ROOM, EVENT -> handleState(m);
            default -> {
                // komendy klienta od serwera nie mają sensu – ignorujemy
            }
        }
    }

    private void handleReply(Message m) {
        if (m.type() == MessageType.PONG) {
            lastPongNanos = System.nanoTime(); // każdy PONG dowodzi, że serwer żyje
        }
        InFlight f = inFlight;
        if (f != null && f.seq() == m.seq() && completes(f.type(), m.type())) {
            f.future().complete(m);
            return;
        }
        if (m.type() == MessageType.ERR && m.seq() == 0) {
            listener.onServerError(m.payload());
        }
        // pozostałe: spóźnione duplikaty odpowiedzi na wcześniejsze komendy
    }

    private static boolean completes(MessageType command, MessageType reply) {
        return switch (reply) {
            case ERR -> true;
            case ACK -> command.requiresAck();
            case PONG -> command == MessageType.PING;
            default -> false;
        };
    }

    private void handleState(Message m) {
        synchronized (sequencer) {
            if (sequencer.isTooFarAhead(m.seq())) {
                return; // poza buforem: bez ACK, serwer powtórzy ją później
            }
        }
        // ACK wysyłamy zawsze, także dla duplikatów – poprzednie ACK mogło zginąć.
        sendAck(m.seq());
        RoomInfo roomForLook = null;
        if (m.type() == MessageType.ROOM) {
            roomForLook = parseRoom(m);
            InFlight f = inFlight;
            if (roomForLook != null && f != null && f.type() == MessageType.LOOK && roomForLook.re() == f.seq()) {
                f.future().complete(m);
            }
        }
        List<Message> ready;
        synchronized (sequencer) {
            ready = sequencer.offer(m);
        }
        for (Message r : ready) {
            deliver(r);
        }
    }

    private void deliver(Message m) {
        try {
            switch (m.type()) {
                case WELCOME -> listener.onWelcome(WelcomeInfo.fromPayload(m.payload()));
                case ROOM -> listener.onRoom(RoomInfo.fromPayload(m.payload()));
                case EVENT -> listener.onEvent(EventInfo.fromPayload(m.payload()));
                default -> {
                }
            }
        } catch (ProtocolException e) {
            listener.onServerError("Uszkodzona wiadomość " + m.type() + ": " + e.getMessage());
        }
    }

    private static RoomInfo parseRoom(Message m) {
        try {
            return RoomInfo.fromPayload(m.payload());
        } catch (ProtocolException e) {
            return null;
        }
    }

    private void sendAck(long seq) {
        try {
            byte[] data = new Message(MessageType.ACK, seq).encode();
            socket.send(new DatagramPacket(data, data.length, server));
        } catch (ProtocolException | IOException e) {
            // ACK zginie – serwer i tak powtórzy wiadomość stanu
        }
    }

    // ------------------------------------------------------------------ stan

    /** Liczba odrzuconych (przestarzałych lub zduplikowanych) wiadomości stanu. */
    public long rejectedStateMessages() {
        synchronized (sequencer) {
            return sequencer.rejected();
        }
    }

    public boolean isRunning() {
        return running;
    }

    @Override
    public void close() {
        running = false;
        socket.close();
        if (sender != null) {
            sender.interrupt();
        }
        if (heartbeat != null) {
            heartbeat.interrupt();
        }
        InFlight f = inFlight;
        if (f != null) {
            f.future().completeExceptionally(new IllegalStateException("połączenie zamknięte"));
        }
        failPending();
    }
}
