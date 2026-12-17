package mud.client;

import java.util.Locale;

/**
 * Zamienia linię wpisaną w konsoli na {@link Command}. Prefiks {@code /} istnieje tylko
 * w kliencie – w sieć wychodzi odpowiedni typ wiadomości (MOVE, LOOK, SAY, LEAVE).
 * Tekst bez {@code /} jest traktowany jak {@code /powiedz}.
 */
public final class CommandParser {
    public static final String HELP = """
            Dostępne komendy:
              /idz <kierunek>   – przejdź: polnoc, poludnie, wschod, zachod (także z ogonkami)
              /rozejrzyj        – opis lokacji, wyjścia i obecni gracze (alias: /look)
              /powiedz <tekst>  – powiedz coś graczom w tej lokacji (alias: /say)
              /pomoc            – ta pomoc (alias: /help)
              /wyjdz            – wyjście z gry (alias: /quit)
            Tekst bez '/' na początku też jest wysyłany jako /powiedz.""";

    private CommandParser() {
    }

    public static Command parse(String line) {
        if (line == null) {
            return new Command.Quit();
        }
        String trimmed = line.strip();
        if (trimmed.isEmpty()) {
            return new Command.Empty();
        }
        if (!trimmed.startsWith("/")) {
            return new Command.Say(trimmed);
        }
        int space = trimmed.indexOf(' ');
        String name = (space < 0 ? trimmed.substring(1) : trimmed.substring(1, space)).toLowerCase(Locale.ROOT);
        String arg = space < 0 ? "" : trimmed.substring(space + 1).strip();
        return switch (name) {
            case "idz", "idź", "go" -> arg.isEmpty()
                    ? new Command.Invalid("Użycie: /idz <kierunek>, np. /idz wschod")
                    : new Command.Move(arg);
            case "rozejrzyj", "look" -> new Command.Look();
            case "powiedz", "say" -> arg.isEmpty()
                    ? new Command.Invalid("Użycie: /powiedz <tekst>")
                    : new Command.Say(arg);
            case "pomoc", "help", "?" -> new Command.Help();
            case "wyjdz", "wyjdź", "quit", "exit" -> new Command.Quit();
            default -> new Command.Invalid("Nieznana komenda '/" + name + "'. Wpisz /pomoc.");
        };
    }
}
