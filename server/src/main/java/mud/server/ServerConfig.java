package mud.server;

import mud.common.Protocol;

/**
 * Parametry czasowe serwera.
 *
 * @param retransmitTimeoutMs po jakim czasie bez ACK ponowić wiadomość stanu
 * @param inactivityTimeoutMs po jakim czasie ciszy usunąć gracza
 * @param tickIntervalMs      okres pracy wątku sprzątającego
 */
public record ServerConfig(long retransmitTimeoutMs, long inactivityTimeoutMs, long tickIntervalMs) {

    public static ServerConfig defaults() {
        return new ServerConfig(Protocol.RETRANSMIT_TIMEOUT_MS, Protocol.INACTIVITY_TIMEOUT_MS, 100);
    }
}
