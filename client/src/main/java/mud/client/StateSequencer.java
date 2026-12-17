package mud.client;

import mud.common.Message;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Porządkuje wiadomości stanu serwera (WELCOME/ROOM/EVENT) według ich seq.
 * <ul>
 *   <li>seq &lt;= ostatnio zastosowany: wiadomość przestarzała lub duplikat – odrzucona
 *       (świat się nie cofa);</li>
 *   <li>seq = ostatni + 1: stosowana od razu, razem z buforowanymi następnikami;</li>
 *   <li>seq większy (luka): buforowana do czasu nadejścia brakujących wiadomości.</li>
 * </ul>
 * Nie jest bezpieczna wątkowo – używa jej tylko wątek odbiorczy.
 */
public final class StateSequencer {
    /** Limit bufora – chroni przed zalaniem pamięci przez wiadomości z bardzo dalekiej przyszłości. */
    static final int MAX_BUFFERED = 1024;

    private long lastApplied;
    private final TreeMap<Long, Message> buffer = new TreeMap<>();
    private long rejected;

    /** Przyjmuje wiadomość i zwraca listę wiadomości gotowych do zastosowania (w kolejności). */
    public List<Message> offer(Message m) {
        if (m.seq() <= lastApplied || buffer.containsKey(m.seq())) {
            rejected++;
            return List.of();
        }
        if (m.seq() - lastApplied > MAX_BUFFERED) {
            rejected++;
            return List.of();
        }
        buffer.put(m.seq(), m);
        List<Message> ready = new ArrayList<>();
        while (!buffer.isEmpty() && buffer.firstKey() == lastApplied + 1) {
            ready.add(buffer.pollFirstEntry().getValue());
            lastApplied++;
        }
        return ready;
    }

    /** Czy wiadomość wykracza poza bufor (nie wolno jej potwierdzać – serwer ją powtórzy). */
    public boolean isTooFarAhead(long seq) {
        return seq - lastApplied > MAX_BUFFERED;
    }

    public long lastApplied() {
        return lastApplied;
    }

    /** Liczba odrzuconych wiadomości (przestarzałe i duplikaty). */
    public long rejected() {
        return rejected;
    }

    public int buffered() {
        return buffer.size();
    }
}
