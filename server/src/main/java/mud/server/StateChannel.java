package mud.server;

import mud.common.Message;
import mud.common.MessageType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Niezawodny kanał wiadomości stanu (WELCOME/ROOM/EVENT) do jednego klienta.
 * Nadaje kolejne numery seq od 1 i pamięta wiadomości do czasu otrzymania ACK.
 * Nie jest bezpieczny wątkowo – chroni go blokada {@link GameLogic}.
 */
final class StateChannel {
    private long nextSeq = 1;
    private final Map<Long, Pending> unacked = new LinkedHashMap<>();

    private static final class Pending {
        final Message message;
        long lastSentAt;

        Pending(Message message, long lastSentAt) {
            this.message = message;
            this.lastSentAt = lastSentAt;
        }
    }

    /** Tworzy wiadomość stanu z kolejnym seq i zapamiętuje ją do potwierdzenia. */
    Message send(MessageType type, String payload, long now) {
        Message m = new Message(type, nextSeq++, payload);
        unacked.put(m.seq(), new Pending(m, now));
        return m;
    }

    /** Potwierdzenie ACK od klienta. Zwraca true, jeśli wiadomość czekała na ACK. */
    boolean ack(long seq) {
        return unacked.remove(seq) != null;
    }

    /** Wiadomości, które czekają na ACK dłużej niż timeout – do ponownego wysłania. */
    List<Message> due(long now, long timeoutMs) {
        List<Message> result = new ArrayList<>();
        for (Pending p : unacked.values()) {
            if (now - p.lastSentAt >= timeoutMs) {
                p.lastSentAt = now;
                result.add(p.message);
            }
        }
        return result;
    }

    int unackedCount() {
        return unacked.size();
    }
}
