package mud.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EscapingTest {

    @Test
    void escapeAndUnescapeAreInverse() throws ProtocolException {
        String[] samples = {"", "zwykły tekst", "|", "\\", "\n", "\\|\n", "a\\nb", "||\\\\||"};
        for (String s : samples) {
            assertEquals(s, Escaping.unescape(Escaping.escape(s)), "dla: " + s);
        }
    }

    @Test
    void escapedTextHasNoBarePipes() {
        String escaped = Escaping.escape("a|b|c");
        assertEquals("a\\|b\\|c", escaped);
    }
}
