package mud.common;

/**
 * Stałe protokołu wspólne dla serwera i klienta.
 */
public final class Protocol {
    /** Maksymalny rozmiar zakodowanej wiadomości (cały datagram) w bajtach. */
    public static final int MAX_DATAGRAM_BYTES = 1200;
    /**
     * Rozmiar bufora odbiorczego. Większy niż limit, żeby wykryć (i odrzucić z ERR)
     * datagramy przekraczające 1200 B zamiast po cichu je obcinać.
     */
    public static final int RECEIVE_BUFFER_BYTES = 2048;
    /** Timeout retransmisji. */
    public static final long RETRANSMIT_TIMEOUT_MS = 500;
    /** Maksymalna liczba prób wysłania komendy przez klienta (pierwsze wysłanie + retransmisje). */
    public static final int MAX_ATTEMPTS = 5;
    /** Co ile klient wysyła PING. */
    public static final long PING_INTERVAL_MS = 5_000;
    /** Po jakim czasie ciszy serwer usuwa gracza, a klient uznaje połączenie za utracone. */
    public static final long INACTIVITY_TIMEOUT_MS = 15_000;
    /** Domyślny port serwera. */
    public static final int DEFAULT_PORT = 4000;
    /**
     * Maksymalna długość wypowiedzi SAY w bajtach UTF-8. Mniejsza niż limit datagramu,
     * bo serwer opakowuje tekst w EVENT z dodatkowymi polami.
     */
    public static final int MAX_SAY_BYTES = 1000;
    /** Dozwolony nick: 1-16 liter (także polskich), cyfr, '_' lub '-'. */
    public static final java.util.regex.Pattern NICK_PATTERN =
            java.util.regex.Pattern.compile("[\\p{L}\\p{N}_-]{1,16}");

    private Protocol() {
    }

    public static boolean isValidNick(String nick) {
        return nick != null && NICK_PATTERN.matcher(nick).matches();
    }
}
