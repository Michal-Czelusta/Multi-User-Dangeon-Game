package mud.client;

/**
 * Komenda nie doczekała się odpowiedzi mimo wszystkich prób retransmisji.
 */
public class ServerNotRespondingException extends Exception {
    public ServerNotRespondingException(String message) {
        super(message);
    }
}
