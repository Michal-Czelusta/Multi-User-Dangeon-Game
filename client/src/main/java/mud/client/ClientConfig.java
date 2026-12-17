package mud.client;

import mud.common.Protocol;

/**
 * Parametry czasowe klienta.
 *
 * @param retransmitTimeoutMs czas oczekiwania na odpowiedź przed retransmisją
 * @param maxAttempts         maksymalna liczba prób wysłania komendy
 * @param pingIntervalMs      co ile wysyłać PING
 * @param pongTimeoutMs       po jakim czasie bez PONG uznać połączenie za utracone
 */
public record ClientConfig(long retransmitTimeoutMs, int maxAttempts, long pingIntervalMs, long pongTimeoutMs) {

    public static ClientConfig defaults() {
        return new ClientConfig(Protocol.RETRANSMIT_TIMEOUT_MS, Protocol.MAX_ATTEMPTS,
                Protocol.PING_INTERVAL_MS, Protocol.INACTIVITY_TIMEOUT_MS);
    }

    public ClientConfig withMaxAttempts(int attempts) {
        return new ClientConfig(retransmitTimeoutMs, attempts, pingIntervalMs, pongTimeoutMs);
    }
}
