package mud.common;

import java.util.Map;

/**
 * Treść WELCOME: przyjęty nick oraz opis lokacji startowej.
 */
public record WelcomeInfo(String nick, RoomInfo room) {

    public String toPayload() {
        Map<String, String> f = room.toFields();
        f.put("nick", nick);
        return KeyValuePayload.encode(f);
    }

    public static WelcomeInfo fromPayload(String payload) throws ProtocolException {
        Map<String, String> f = KeyValuePayload.decode(payload);
        return new WelcomeInfo(KeyValuePayload.require(f, "nick"), RoomInfo.fromFields(f));
    }
}
