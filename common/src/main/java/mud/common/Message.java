package mud.common;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Pojedyncza wiadomość protokołu: {@code TYP|seq|treść} zakodowana w UTF-8.
 *
 * @param type    typ wiadomości
 * @param seq     numer sekwencyjny (>= 0)
 * @param payload treść (nieescapowana), nigdy null
 */
public record Message(MessageType type, long seq, String payload) {

    public Message {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(payload, "payload");
        if (seq < 0) {
            throw new IllegalArgumentException("seq nie może być ujemny: " + seq);
        }
    }

    public Message(MessageType type, long seq) {
        this(type, seq, "");
    }

    /**
     * Koduje wiadomość do bajtów UTF-8.
     *
     * @throws ProtocolException gdy wynik przekracza {@link Protocol#MAX_DATAGRAM_BYTES}
     */
    public byte[] encode() throws ProtocolException {
        String text = type.name() + '|' + seq + '|' + Escaping.escape(payload);
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > Protocol.MAX_DATAGRAM_BYTES) {
            throw new ProtocolException("wiadomość za długa: " + bytes.length + " B (limit "
                    + Protocol.MAX_DATAGRAM_BYTES + " B)");
        }
        return bytes;
    }

    public static Message decode(byte[] data) throws ProtocolException {
        return decode(data, 0, data.length);
    }

    /**
     * Dekoduje datagram. Każdy błąd (za długi, zły UTF-8, nieznany typ, zły seq,
     * zły format) kończy się {@link ProtocolException}, nigdy innym wyjątkiem.
     */
    public static Message decode(byte[] data, int offset, int length) throws ProtocolException {
        if (length > Protocol.MAX_DATAGRAM_BYTES) {
            throw new ProtocolException("datagram za długi: " + length + " B (limit "
                    + Protocol.MAX_DATAGRAM_BYTES + " B)");
        }
        if (length == 0) {
            throw new ProtocolException("pusty datagram");
        }
        String text = decodeUtf8(data, offset, length);

        int first = text.indexOf('|');
        if (first < 0) {
            throw new ProtocolException("brak separatora '|' po typie");
        }
        int second = text.indexOf('|', first + 1);
        if (second < 0) {
            throw new ProtocolException("brak separatora '|' po seq");
        }
        MessageType type = parseType(text.substring(0, first));
        long seq = parseSeq(text.substring(first + 1, second));
        String payload = Escaping.unescape(text.substring(second + 1));
        return new Message(type, seq, payload);
    }

    private static String decodeUtf8(byte[] data, int offset, int length) throws ProtocolException {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            CharBuffer chars = decoder.decode(ByteBuffer.wrap(data, offset, length));
            return chars.toString();
        } catch (CharacterCodingException e) {
            throw new ProtocolException("nieprawidłowy UTF-8", e);
        }
    }

    private static MessageType parseType(String name) throws ProtocolException {
        try {
            return MessageType.valueOf(name);
        } catch (IllegalArgumentException e) {
            throw new ProtocolException("nieznany typ wiadomości: " + abbreviate(name));
        }
    }

    private static long parseSeq(String text) throws ProtocolException {
        if (text.isEmpty() || text.length() > 18) {
            throw new ProtocolException("nieprawidłowy seq: " + abbreviate(text));
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                throw new ProtocolException("nieprawidłowy seq: " + abbreviate(text));
            }
        }
        return Long.parseLong(text);
    }

    private static String abbreviate(String s) {
        return s.length() <= 20 ? s : s.substring(0, 20) + "...";
    }

    @Override
    public String toString() {
        return type + "|" + seq + "|" + Escaping.escape(payload);
    }
}
