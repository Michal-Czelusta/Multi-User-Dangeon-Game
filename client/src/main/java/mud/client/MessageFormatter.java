package mud.client;

import mud.common.Direction;
import mud.common.EventInfo;
import mud.common.RoomInfo;

import java.util.List;

/**
 * Zamienia wiadomości stanu na czytelny polski tekst.
 */
public final class MessageFormatter {
    private MessageFormatter() {
    }

    public static String room(RoomInfo room) {
        StringBuilder sb = new StringBuilder();
        sb.append("== ").append(room.name()).append(" ==\n");
        sb.append(room.description()).append('\n');
        sb.append("Wyjścia: ").append(room.exits().isEmpty() ? "brak" : String.join(", ",
                room.exits().stream().map(MessageFormatter::directionName).toList())).append('\n');
        sb.append(players(room.players()));
        return sb.toString();
    }

    private static String players(List<String> players) {
        return players.isEmpty() ? "Nikogo poza tobą tu nie ma." : "Obecni: " + String.join(", ", players);
    }

    public static String event(EventInfo e) {
        return switch (e.kind()) {
            case JOIN -> "* " + e.player() + " dołącza do gry.";
            case LEAVE -> "* " + e.player() + " opuszcza grę.";
            case TIMEOUT -> "* " + e.player() + " znika (brak aktywności).";
            case ENTER -> "* " + e.player() + " przychodzi " + fromDirection(e.direction()) + ".";
            case EXIT -> "* " + e.player() + " odchodzi " + toDirection(e.direction()) + ".";
            case SAY -> e.player() + ": " + e.text();
        };
    }

    private static String directionName(String wire) {
        return Direction.parse(wire).map(Direction::displayName).orElse(wire);
    }

    private static String fromDirection(String wire) {
        return Direction.parse(wire).map(d -> switch (d) {
            case POLNOC -> "z północy";
            case POLUDNIE -> "z południa";
            case WSCHOD -> "ze wschodu";
            case ZACHOD -> "z zachodu";
        }).orElse("skądś");
    }

    private static String toDirection(String wire) {
        return Direction.parse(wire).map(d -> "na " + d.displayName()).orElse("gdzieś");
    }
}
