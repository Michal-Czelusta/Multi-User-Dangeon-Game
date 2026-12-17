package mud.common;

/**
 * Błąd kodowania lub dekodowania wiadomości (np. za długa, zły format, zły UTF-8).
 */
public class ProtocolException extends Exception {
    public ProtocolException(String message) {
        super(message);
    }

    public ProtocolException(String message, Throwable cause) {
        super(message, cause);
    }
}
