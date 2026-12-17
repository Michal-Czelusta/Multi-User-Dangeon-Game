package mud.common;

/**
 * Typy wiadomości protokołu. Opis kierunków i wymagań ACK znajduje się w PROTOKOL.md.
 */
public enum MessageType {
    /** Klient -> serwer: dołączenie do gry, treść = nick. Wymaga ACK. */
    JOIN,
    /** Serwer -> klient: powitanie z opisem lokacji startowej (wiadomość stanu). */
    WELCOME,
    /** Klient -> serwer: opuszczenie gry. Wymaga ACK. */
    LEAVE,
    /** Klient -> serwer: ruch, treść = kierunek. Wymaga ACK. */
    MOVE,
    /** Klient -> serwer: prośba o opis lokacji. Odpowiedzią jest ROOM. */
    LOOK,
    /** Serwer -> klient: opis lokacji (wiadomość stanu). */
    ROOM,
    /** Klient -> serwer: wypowiedź na czacie lokacji. Wymaga ACK. */
    SAY,
    /** Serwer -> klient: powiadomienie o wejściu/wyjściu/ruchu/czacie (wiadomość stanu). */
    EVENT,
    /** Klient -> serwer: heartbeat. Odpowiedzią jest PONG. */
    PING,
    /** Serwer -> klient: odpowiedź na PING. */
    PONG,
    /** Potwierdzenie odbioru wiadomości o podanym seq (w obu kierunkach). */
    ACK,
    /** Serwer -> klient: błąd; seq wskazuje komendę, której dotyczy (0 = nieznana). */
    ERR;

    /** Czy komenda klienta wymaga potwierdzenia ACK. */
    public boolean requiresAck() {
        return this == JOIN || this == LEAVE || this == MOVE || this == SAY;
    }

    /** Czy to wiadomość stanu serwera (własna numeracja seq po stronie serwera). */
    public boolean isServerState() {
        return this == WELCOME || this == ROOM || this == EVENT;
    }

    /** Czy to komenda wysyłana przez klienta (numerowana seq klienta). */
    public boolean isClientCommand() {
        return this == JOIN || this == LEAVE || this == MOVE || this == LOOK || this == SAY || this == PING;
    }
}
