package mud.client;

import mud.common.EventInfo;
import mud.common.RoomInfo;
import mud.common.WelcomeInfo;

import java.io.PrintStream;

/**
 * Wypisywanie w konsoli. Wszystkie wypisy są synchronizowane, a powiadomienia
 * z wątku odbiorczego zaczynają się od powrotu karetki i kończą ponownym znakiem
 * zachęty – dzięki temu nie sklejają się z linią, którą użytkownik właśnie wpisuje
 * (na tyle, na ile pozwala zwykła konsola bez bibliotek TUI).
 */
public final class ConsoleUi implements ClientListener {
    static final String PROMPT = "> ";
    private final PrintStream out;
    private final Runnable onConnectionLost;

    public ConsoleUi(PrintStream out, Runnable onConnectionLost) {
        this.out = out;
        this.onConnectionLost = onConnectionLost;
    }

    /** Wypisuje komunikat "w tle" (np. powiadomienie) i odtwarza znak zachęty. */
    public synchronized void notify(String text) {
        out.print("\r" + " ".repeat(PROMPT.length()) + "\r");
        out.println(text);
        out.print(PROMPT);
        out.flush();
    }

    public void info(String text) {
        notify(text);
    }

    public void error(String text) {
        notify("! " + text);
    }

    public synchronized void prompt() {
        out.print(PROMPT);
        out.flush();
    }

    @Override
    public void onWelcome(WelcomeInfo welcome) {
        notify("Witaj w grze, " + welcome.nick() + "! Wpisz /pomoc, aby zobaczyć komendy.\n"
                + MessageFormatter.room(welcome.room()));
    }

    @Override
    public void onRoom(RoomInfo room) {
        notify(MessageFormatter.room(room));
    }

    @Override
    public void onEvent(EventInfo event) {
        notify(MessageFormatter.event(event));
    }

    @Override
    public void onServerError(String message) {
        error("Serwer: " + message);
    }

    @Override
    public void onConnectionLost() {
        error("utracono połączenie z serwerem");
        onConnectionLost.run();
    }
}
