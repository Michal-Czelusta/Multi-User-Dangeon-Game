package mud.server;

import mud.common.Direction;
import mud.common.EventInfo;
import mud.common.EventKind;
import mud.common.Message;
import mud.common.MessageType;
import mud.common.Protocol;
import mud.common.RoomInfo;
import mud.common.WelcomeInfo;
import mud.server.world.Room;
import mud.server.world.World;

import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Logika gry niezależna od sieci. Każda metoda przyjmuje bieżący czas i zwraca listę
 * wiadomości do wysłania. Wszystkie metody publiczne są {@code synchronized}, więc wątek
 * odbiorczy i wątek sprzątający mogą z niej korzystać równolegle.
 */
public final class GameLogic {
    private final World world;
    private final ServerConfig config;
    private final Consumer<String> log;

    /** Sesje według adresu nadawcy (kolejność dołączenia). */
    private final Map<SocketAddress, Session> sessions = new LinkedHashMap<>();
    /** Sesje według nicku (małymi literami – nicki są unikalne bez względu na wielkość liter). */
    private final Map<String, Session> byNick = new LinkedHashMap<>();
    /**
     * Adresy graczy, którzy niedawno wysłali LEAVE: ostatni seq i wynik, żeby powtórzony
     * LEAVE dostał ponownie ACK. Wpisy wygasają po czasie {@link ServerConfig#inactivityTimeoutMs()}.
     */
    private final Map<SocketAddress, ClosedSession> recentlyClosed = new LinkedHashMap<>();

    private record ClosedSession(long lastSeq, List<Message> replies, long closedAt) {
    }

    public GameLogic(World world, ServerConfig config, Consumer<String> log) {
        this.world = world;
        this.config = config;
        this.log = log;
    }

    public GameLogic(World world) {
        this(world, ServerConfig.defaults(), s -> { });
    }

    // ------------------------------------------------------------------ wejście

    /** Obsługuje poprawnie zdekodowaną wiadomość od {@code from}. */
    public synchronized List<Outgoing> handle(SocketAddress from, Message msg, long now) {
        Out out = new Out(from);
        switch (msg.type()) {
            case ACK -> handleAck(from, msg, now);
            case ERR, PONG -> {
                // Typy wysyłane tylko przez serwer – ignorujemy (odpowiedź ERR na ERR mogłaby zapętlić ruch).
            }
            case WELCOME, ROOM, EVENT ->
                    out.reply(new Message(MessageType.ERR, msg.seq(),
                            "Typ " + msg.type() + " może wysyłać tylko serwer."));
            default -> handleCommand(from, msg, now, out);
        }
        return out.list;
    }

    /**
     * Praca okresowa (wątek sprzątający): usunięcie graczy milczących dłużej niż
     * {@link ServerConfig#inactivityTimeoutMs()} (z powiadomieniem lokacji) oraz ponowne
     * wysłanie niepotwierdzonych wiadomości stanu.
     */
    public synchronized List<Outgoing> tick(long now) {
        List<Outgoing> out = new ArrayList<>();
        List<Session> expired = new ArrayList<>();
        for (Session s : sessions.values()) {
            if (now - s.lastActivity > config.inactivityTimeoutMs()) {
                expired.add(s);
            }
        }
        for (Session s : expired) {
            remove(s);
            Out events = new Out(s.address);
            broadcast(s.roomId, s, EventInfo.of(EventKind.TIMEOUT, s.nick), now, events);
            out.addAll(events.list);
            log.accept(s.nick + " usunięty po " + (now - s.lastActivity) / 1000 + " s braku aktywności");
        }
        for (Session s : sessions.values()) {
            for (Message m : s.channel.due(now, config.retransmitTimeoutMs())) {
                out.add(new Outgoing(s.address, m));
            }
        }
        recentlyClosed.values().removeIf(c -> now - c.closedAt() > config.inactivityTimeoutMs());
        return out;
    }

    /** Odpowiedź na datagram, którego nie dało się zdekodować. */
    public synchronized List<Outgoing> handleMalformed(SocketAddress from, String reason) {
        return List.of(new Outgoing(from,
                new Message(MessageType.ERR, 0, "Nieprawidłowa wiadomość: " + reason)));
    }

    private void handleAck(SocketAddress from, Message msg, long now) {
        Session s = sessions.get(from);
        if (s != null) {
            s.lastActivity = now;
            s.channel.ack(msg.seq());
        }
    }

    private void handleCommand(SocketAddress from, Message msg, long now, Out out) {
        Session s = sessions.get(from);
        if (s == null) {
            ClosedSession closed = recentlyClosed.get(from);
            if (closed != null && msg.seq() <= closed.lastSeq) {
                // Powtórzony LEAVE (zginęło ACK) albo spóźniony duplikat sprzed wyjścia.
                if (msg.seq() == closed.lastSeq) {
                    closed.replies.forEach(out::reply);
                }
                return;
            }
            if (msg.type() == MessageType.JOIN) {
                recentlyClosed.remove(from);
                join(from, msg, now, out);
            } else {
                out.reply(err(msg, "Nie jesteś w grze. Najpierw dołącz (JOIN)."));
            }
            return;
        }
        s.lastActivity = now;
        if (msg.seq() == s.lastAppliedSeq) {
            // Duplikat (retransmisja klienta): nie wykonujemy ponownie, tylko powtarzamy wynik.
            s.lastReplies.forEach(out::reply);
            return;
        }
        if (msg.seq() < s.lastAppliedSeq) {
            // Spóźniony duplikat starszej komendy – klient już dawno dostał odpowiedź.
            return;
        }
        execute(s, msg, now, out);
        s.lastAppliedSeq = msg.seq();
        s.lastReplies = List.copyOf(out.replies);
        if (msg.type() == MessageType.LEAVE) {
            recentlyClosed.put(from, new ClosedSession(msg.seq(), s.lastReplies, now));
        }
    }

    private void execute(Session s, Message msg, long now, Out out) {
        switch (msg.type()) {
            case JOIN -> out.reply(err(msg, "Już jesteś w grze jako " + s.nick + "."));
            case LEAVE -> leave(s, msg, now, out);
            case LOOK -> out.state(s, MessageType.ROOM, roomInfo(s, msg.seq()).toPayload(), now);
            case MOVE -> move(s, msg, now, out);
            case SAY -> say(s, msg, now, out);
            case PING -> out.reply(new Message(MessageType.PONG, msg.seq()));
            default -> out.reply(err(msg, "Nieobsługiwany typ wiadomości: " + msg.type()));
        }
    }

    // ------------------------------------------------------------------ komendy

    private void join(SocketAddress from, Message msg, long now, Out out) {
        String nick = msg.payload().trim();
        if (!Protocol.isValidNick(nick)) {
            out.reply(err(msg, "Nieprawidłowy nick. Dozwolone: 1-16 liter, cyfr, '_' lub '-'."));
            return;
        }
        if (byNick.containsKey(key(nick))) {
            out.reply(err(msg, "Nick '" + nick + "' jest już zajęty. Wybierz inny."));
            return;
        }
        Room start = world.startRoom();
        Session s = new Session(from, nick, start.id(), now);
        s.lastAppliedSeq = msg.seq();
        sessions.put(from, s);
        byNick.put(key(nick), s);

        out.reply(new Message(MessageType.ACK, msg.seq()));
        s.lastReplies = List.copyOf(out.replies);
        out.state(s, MessageType.WELCOME, new WelcomeInfo(nick, roomInfo(s, 0)).toPayload(), now);
        broadcast(start.id(), s, EventInfo.of(EventKind.JOIN, nick), now, out);
        log.accept(nick + " dołącza do gry (" + from + ")");
    }

    private void leave(Session s, Message msg, long now, Out out) {
        out.reply(new Message(MessageType.ACK, msg.seq()));
        remove(s);
        broadcast(s.roomId, s, EventInfo.of(EventKind.LEAVE, s.nick), now, out);
        log.accept(s.nick + " opuszcza grę");
    }

    private void move(Session s, Message msg, long now, Out out) {
        Optional<Direction> dir = Direction.parse(msg.payload());
        if (dir.isEmpty()) {
            out.reply(err(msg, "Nieznany kierunek '" + msg.payload().trim()
                    + "'. Dostępne: polnoc, poludnie, wschod, zachod."));
            return;
        }
        Room current = room(s);
        Optional<String> target = current.exit(dir.get());
        if (target.isEmpty()) {
            out.reply(err(msg, "Nie ma wyjścia na " + dir.get().displayName() + "."));
            return;
        }
        out.reply(new Message(MessageType.ACK, msg.seq()));
        String oldRoom = s.roomId;
        broadcast(oldRoom, s, new EventInfo(EventKind.EXIT, s.nick, dir.get().wireName(), ""), now, out);
        s.roomId = target.get();
        broadcast(s.roomId, s, new EventInfo(EventKind.ENTER, s.nick, dir.get().opposite().wireName(), ""),
                now, out);
        out.state(s, MessageType.ROOM, roomInfo(s, msg.seq()).toPayload(), now);
    }

    private void say(Session s, Message msg, long now, Out out) {
        String text = msg.payload().strip();
        if (text.isEmpty()) {
            out.reply(err(msg, "Pusta wiadomość."));
            return;
        }
        if (text.getBytes(StandardCharsets.UTF_8).length > Protocol.MAX_SAY_BYTES) {
            out.reply(err(msg, "Wiadomość za długa (limit " + Protocol.MAX_SAY_BYTES + " B)."));
            return;
        }
        out.reply(new Message(MessageType.ACK, msg.seq()));
        broadcast(s.roomId, s, new EventInfo(EventKind.SAY, s.nick, "", text), now, out);
    }

    // ------------------------------------------------------------------ pomocnicze

    /** Wysyła EVENT do każdego gracza w lokacji poza {@code except} – każdemu osobny datagram. */
    private void broadcast(String roomId, Session except, EventInfo event, long now, Out out) {
        String payload = event.toPayload();
        for (Session other : sessions.values()) {
            if (other != except && other.roomId.equals(roomId)) {
                out.state(other, MessageType.EVENT, payload, now);
            }
        }
    }

    private RoomInfo roomInfo(Session s, long re) {
        Room room = room(s);
        List<String> players = new ArrayList<>();
        for (Session other : sessions.values()) {
            if (other != s && other.roomId.equals(room.id())) {
                players.add(other.nick);
            }
        }
        return new RoomInfo(re, room.id(), room.name(), room.description(), room.exitNames(), players);
    }

    private Room room(Session s) {
        return world.room(s.roomId).orElseThrow();
    }

    private void remove(Session s) {
        sessions.remove(s.address);
        byNick.remove(key(s.nick));
    }

    private static String key(String nick) {
        return nick.toLowerCase(Locale.ROOT);
    }

    private static Message err(Message cause, String text) {
        return new Message(MessageType.ERR, cause.seq(), text);
    }

    // ------------------------------------------------------------------ zapytania (testy, logi)

    public synchronized int playerCount() {
        return sessions.size();
    }

    public synchronized Optional<String> roomOf(String nick) {
        Session s = byNick.get(key(nick));
        return s == null ? Optional.empty() : Optional.of(s.roomId);
    }

    public synchronized List<String> nicks() {
        List<String> result = new ArrayList<>();
        for (Session s : sessions.values()) {
            result.add(s.nick);
        }
        return Collections.unmodifiableList(result);
    }

    /** Zbieracz wyników jednej operacji. */
    private static final class Out {
        final SocketAddress requester;
        final List<Outgoing> list = new ArrayList<>();
        /** Odpowiedzi natychmiastowe do nadawcy (zapamiętywane do deduplikacji). */
        final List<Message> replies = new ArrayList<>();

        Out(SocketAddress requester) {
            this.requester = requester;
        }

        void reply(Message m) {
            replies.add(m);
            list.add(new Outgoing(requester, m));
        }

        void state(Session target, MessageType type, String payload, long now) {
            list.add(new Outgoing(target.address, target.channel.send(type, payload, now)));
        }
    }
}
