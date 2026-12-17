package mud.client;

/**
 * Komenda wpisana przez użytkownika (po sparsowaniu przez {@link CommandParser}).
 */
public sealed interface Command {
    record Move(String direction) implements Command {
    }

    record Look() implements Command {
    }

    record Say(String text) implements Command {
    }

    record Help() implements Command {
    }

    record Quit() implements Command {
    }

    /** Pusta linia – nic nie robimy. */
    record Empty() implements Command {
    }

    /** Błędna komenda z komunikatem dla użytkownika. */
    record Invalid(String message) implements Command {
    }
}
