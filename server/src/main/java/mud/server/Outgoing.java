package mud.server;

import mud.common.Message;

import java.net.SocketAddress;

/**
 * Wiadomość do wysłania pod wskazany adres. Logika gry zwraca listę takich obiektów,
 * a warstwa sieciowa tylko je wysyła – dzięki temu logikę można testować bez sieci.
 */
public record Outgoing(SocketAddress to, Message message) {
}
