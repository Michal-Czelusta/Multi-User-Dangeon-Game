package mud.server.world;

/**
 * Nieprawidłowy plik świata (składnia JSON albo niespójna mapa).
 */
public class WorldFormatException extends Exception {
    public WorldFormatException(String message) {
        super(message);
    }

    public WorldFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
