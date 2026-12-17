package mud.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class MessageTest {

    private static Message roundTrip(Message m) throws ProtocolException {
        return Message.decode(m.encode());
    }

    @Test
    void roundTripForEveryType() throws ProtocolException {
        for (MessageType type : MessageType.values()) {
            Message m = new Message(type, 42, "treść " + type);
            assertEquals(m, roundTrip(m));
        }
    }

    @Test
    void emptyPayloadRoundTrip() throws ProtocolException {
        Message m = new Message(MessageType.LOOK, 7);
        assertArrayEquals("LOOK|7|".getBytes(StandardCharsets.UTF_8), m.encode());
        assertEquals(m, roundTrip(m));
    }

    @Test
    void polishCharactersSurviveRoundTrip() throws ProtocolException {
        Message m = new Message(MessageType.SAY, 3, "Zażółć gęślą jaźń! ŻÓŁĆ");
        assertEquals(m, roundTrip(m));
    }

    @Test
    void pipeBackslashAndNewlineInPayload() throws ProtocolException {
        String payload = "a|b||c \\ d\\|e\nnowa linia \\n";
        Message m = new Message(MessageType.SAY, 5, payload);
        String wire = new String(m.encode(), StandardCharsets.UTF_8);
        assertEquals("SAY|5|a\\|b\\|\\|c \\\\ d\\\\\\|e\\nnowa linia \\\\n", wire);
        assertEquals(payload, roundTrip(m).payload());
    }

    @Test
    void messageAtLimitIsAccepted() throws ProtocolException {
        String prefix = "SAY|1|";
        String payload = "x".repeat(Protocol.MAX_DATAGRAM_BYTES - prefix.length());
        Message m = new Message(MessageType.SAY, 1, payload);
        assertEquals(Protocol.MAX_DATAGRAM_BYTES, m.encode().length);
        assertEquals(m, roundTrip(m));
    }

    @Test
    void tooLongMessageIsRejectedBeforeSending() {
        Message m = new Message(MessageType.SAY, 1, "x".repeat(Protocol.MAX_DATAGRAM_BYTES));
        assertThrows(ProtocolException.class, m::encode);
    }

    @Test
    void tooLongBecauseOfMultibyteCharacters() {
        // 700 znaków "ż" to 1400 bajtów w UTF-8 – limit liczymy w bajtach, nie znakach.
        Message m = new Message(MessageType.SAY, 1, "ż".repeat(700));
        assertThrows(ProtocolException.class, m::encode);
    }

    @Test
    void tooLongDatagramIsRejectedOnDecode() {
        byte[] data = ("SAY|1|" + "x".repeat(1300)).getBytes(StandardCharsets.UTF_8);
        assertThrows(ProtocolException.class, () -> Message.decode(data));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "śmieci",
            "JOIN",
            "JOIN|1",
            "HELLO|1|x",
            "join|1|x",
            "JOIN||x",
            "JOIN|-1|x",
            "JOIN|abc|x",
            "JOIN|1a|x",
            "JOIN|99999999999999999999999|x",
            "SAY|1|nieescapowany|pipe",
            "SAY|1|zła sekwencja \\x",
            "SAY|1|backslash na końcu \\",
    })
    void garbageIsRejected(String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        assertThrows(ProtocolException.class, () -> Message.decode(data));
    }

    @Test
    void invalidUtf8IsRejected() {
        byte[] data = {'S', 'A', 'Y', '|', '1', '|', (byte) 0xC3, (byte) 0x28, (byte) 0xFF};
        assertThrows(ProtocolException.class, () -> Message.decode(data));
    }

    @Test
    void randomBytesNeverThrowAnythingButProtocolException() {
        java.util.Random random = new java.util.Random(1234);
        for (int i = 0; i < 5_000; i++) {
            byte[] data = new byte[random.nextInt(64)];
            random.nextBytes(data);
            if (random.nextBoolean() && data.length > 6) {
                System.arraycopy("SAY|1|".getBytes(StandardCharsets.UTF_8), 0, data, 0, 6);
            }
            try {
                Message.decode(data);
            } catch (ProtocolException expected) {
                // poprawne zachowanie
            } catch (RuntimeException e) {
                fail("nieoczekiwany wyjątek dla danych losowych: " + e);
            }
        }
    }

    @Test
    void decodeRespectsOffsetAndLength() throws ProtocolException {
        byte[] buffer = new byte[100];
        byte[] encoded = new Message(MessageType.PING, 9).encode();
        System.arraycopy(encoded, 0, buffer, 10, encoded.length);
        assertEquals(new Message(MessageType.PING, 9), Message.decode(buffer, 10, encoded.length));
    }

    @Test
    void negativeSeqIsNotAllowed() {
        assertThrows(IllegalArgumentException.class, () -> new Message(MessageType.PING, -1));
    }
}
