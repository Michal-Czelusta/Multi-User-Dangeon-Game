package mud.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CommandParserTest {

    @Test
    void parsesAllCommands() {
        assertEquals(new Command.Move("wschod"), CommandParser.parse("/idz wschod"));
        assertEquals(new Command.Move("północ"), CommandParser.parse("  /idź   północ "));
        assertEquals(new Command.Look(), CommandParser.parse("/rozejrzyj"));
        assertEquals(new Command.Look(), CommandParser.parse("/look"));
        assertEquals(new Command.Say("Cześć | hej"), CommandParser.parse("/powiedz Cześć | hej"));
        assertEquals(new Command.Say("hi"), CommandParser.parse("/say hi"));
        assertEquals(new Command.Help(), CommandParser.parse("/pomoc"));
        assertEquals(new Command.Quit(), CommandParser.parse("/wyjdz"));
        assertEquals(new Command.Quit(), CommandParser.parse("/WYJDZ"));
    }

    @Test
    void plainTextIsSay() {
        assertEquals(new Command.Say("dzień dobry"), CommandParser.parse("dzień dobry"));
    }

    @Test
    void emptyLineAndEndOfInput() {
        assertEquals(new Command.Empty(), CommandParser.parse("   "));
        assertEquals(new Command.Quit(), CommandParser.parse(null), "koniec wejścia = wyjście");
    }

    @Test
    void invalidCommands() {
        assertInstanceOf(Command.Invalid.class, CommandParser.parse("/idz"));
        assertInstanceOf(Command.Invalid.class, CommandParser.parse("/powiedz   "));
        assertInstanceOf(Command.Invalid.class, CommandParser.parse("/taniec"));
    }

    @Test
    void directionIsPassedToServerUnvalidated() {
        // Walidacja kierunku należy do serwera (odpowiada ERR).
        assertEquals(new Command.Move("w gore"), CommandParser.parse("/idz w gore"));
    }
}
