package mud.server;

import mud.common.Message;

import java.net.SocketAddress;
import java.util.List;

/**
 * Stan jednego gracza po stronie serwera. Sesję identyfikuje adres nadawcy.
 * Dostęp tylko pod blokadą {@link GameLogic}.
 */
final class Session {
    final SocketAddress address;
    final String nick;
    String roomId;
    long lastActivity;
    /** Ostatnio zastosowany seq komendy klienta. */
    long lastAppliedSeq;
    /** Odpowiedzi natychmiastowe (ACK/ERR/PONG) na ostatnią komendę – do ponownego wysłania. */
    List<Message> lastReplies = List.of();
    final StateChannel channel = new StateChannel();

    Session(SocketAddress address, String nick, String roomId, long now) {
        this.address = address;
        this.nick = nick;
        this.roomId = roomId;
        this.lastActivity = now;
    }
}
