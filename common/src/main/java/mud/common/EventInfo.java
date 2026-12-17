package mud.common;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Treść EVENT.
 *
 * @param kind      rodzaj zdarzenia
 * @param player    gracz, którego dotyczy zdarzenie
 * @param direction kierunek (dla ENTER/EXIT), w przeciwnym razie pusty
 * @param text      treść wypowiedzi (dla SAY), w przeciwnym razie pusta
 */
public record EventInfo(EventKind kind, String player, String direction, String text) {

    public static EventInfo of(EventKind kind, String player) {
        return new EventInfo(kind, player, "", "");
    }

    public String toPayload() {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("kind", kind.wireName());
        f.put("player", player);
        if (!direction.isEmpty()) {
            f.put("dir", direction);
        }
        if (!text.isEmpty()) {
            f.put("text", text);
        }
        return KeyValuePayload.encode(f);
    }

    public static EventInfo fromPayload(String payload) throws ProtocolException {
        Map<String, String> f = KeyValuePayload.decode(payload);
        String kindName = KeyValuePayload.require(f, "kind");
        EventKind kind = EventKind.fromWire(kindName)
                .orElseThrow(() -> new ProtocolException("nieznany rodzaj zdarzenia: " + kindName));
        return new EventInfo(kind, KeyValuePayload.require(f, "player"),
                f.getOrDefault("dir", ""), f.getOrDefault("text", ""));
    }
}
