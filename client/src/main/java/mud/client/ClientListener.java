package mud.client;

import mud.common.EventInfo;
import mud.common.RoomInfo;
import mud.common.WelcomeInfo;

/**
 * Odbiorca zdarzeń z serwera. Metody są wywoływane z wątku odbiorczego klienta,
 * zawsze w kolejności seq wiadomości stanu.
 */
public interface ClientListener {
    default void onWelcome(WelcomeInfo welcome) {
    }

    default void onRoom(RoomInfo room) {
    }

    default void onEvent(EventInfo event) {
    }

    /** Błąd serwera niezwiązany z bieżącą komendą (np. ERR|0 dla uszkodzonego datagramu). */
    default void onServerError(String message) {
    }

    /** Brak PONG przez zadany czas – połączenie uznane za utracone. */
    default void onConnectionLost() {
    }
}
