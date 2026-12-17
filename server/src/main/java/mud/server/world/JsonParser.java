package mud.server.world;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimalny parser JSON (bez zależności zewnętrznych). Zwraca:
 * obiekt -> {@code Map<String, Object>}, tablica -> {@code List<Object>}, tekst -> {@code String},
 * liczba -> {@code Double}, {@code true/false} -> {@code Boolean}, {@code null} -> {@code null}.
 */
public final class JsonParser {
    private final String text;
    private int pos;

    private JsonParser(String text) {
        this.text = text;
    }

    public static Object parse(String text) throws WorldFormatException {
        JsonParser p = new JsonParser(text);
        p.skipWhitespace();
        Object value = p.readValue();
        p.skipWhitespace();
        if (p.pos != text.length()) {
            throw p.error("nadmiarowe znaki po końcu dokumentu");
        }
        return value;
    }

    private Object readValue() throws WorldFormatException {
        if (pos >= text.length()) {
            throw error("nieoczekiwany koniec danych");
        }
        char c = text.charAt(pos);
        return switch (c) {
            case '{' -> readObject();
            case '[' -> readArray();
            case '"' -> readString();
            case 't' -> readLiteral("true", Boolean.TRUE);
            case 'f' -> readLiteral("false", Boolean.FALSE);
            case 'n' -> readLiteral("null", null);
            default -> {
                if (c == '-' || (c >= '0' && c <= '9')) {
                    yield readNumber();
                }
                throw error("nieoczekiwany znak '" + c + "'");
            }
        };
    }

    private Map<String, Object> readObject() throws WorldFormatException {
        Map<String, Object> map = new LinkedHashMap<>();
        pos++; // {
        skipWhitespace();
        if (peek() == '}') {
            pos++;
            return map;
        }
        while (true) {
            skipWhitespace();
            if (peek() != '"') {
                throw error("oczekiwano klucza w cudzysłowie");
            }
            String key = readString();
            skipWhitespace();
            expect(':');
            skipWhitespace();
            map.put(key, readValue());
            skipWhitespace();
            char c = next();
            if (c == '}') {
                return map;
            }
            if (c != ',') {
                throw error("oczekiwano ',' lub '}'");
            }
        }
    }

    private List<Object> readArray() throws WorldFormatException {
        List<Object> list = new ArrayList<>();
        pos++; // [
        skipWhitespace();
        if (peek() == ']') {
            pos++;
            return list;
        }
        while (true) {
            skipWhitespace();
            list.add(readValue());
            skipWhitespace();
            char c = next();
            if (c == ']') {
                return list;
            }
            if (c != ',') {
                throw error("oczekiwano ',' lub ']'");
            }
        }
    }

    private String readString() throws WorldFormatException {
        pos++; // "
        StringBuilder sb = new StringBuilder();
        while (true) {
            char c = next();
            if (c == '"') {
                return sb.toString();
            }
            if (c == '\\') {
                char e = next();
                switch (e) {
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    case '/' -> sb.append('/');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (pos + 4 > text.length()) {
                            throw error("niepełna sekwencja \\u");
                        }
                        try {
                            sb.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                        } catch (NumberFormatException ex) {
                            throw error("nieprawidłowa sekwencja \\u");
                        }
                        pos += 4;
                    }
                    default -> throw error("nieznana sekwencja escape \\" + e);
                }
            } else if (c < 0x20) {
                throw error("znak sterujący w tekście");
            } else {
                sb.append(c);
            }
        }
    }

    private Double readNumber() throws WorldFormatException {
        int start = pos;
        while (pos < text.length() && "+-0123456789.eE".indexOf(text.charAt(pos)) >= 0) {
            pos++;
        }
        try {
            return Double.parseDouble(text.substring(start, pos));
        } catch (NumberFormatException e) {
            throw error("nieprawidłowa liczba");
        }
    }

    private Object readLiteral(String literal, Object value) throws WorldFormatException {
        if (!text.startsWith(literal, pos)) {
            throw error("nieprawidłowy literał");
        }
        pos += literal.length();
        return value;
    }

    private void skipWhitespace() {
        while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
            pos++;
        }
    }

    private char peek() throws WorldFormatException {
        if (pos >= text.length()) {
            throw error("nieoczekiwany koniec danych");
        }
        return text.charAt(pos);
    }

    private char next() throws WorldFormatException {
        char c = peek();
        pos++;
        return c;
    }

    private void expect(char expected) throws WorldFormatException {
        if (next() != expected) {
            throw error("oczekiwano '" + expected + "'");
        }
    }

    private WorldFormatException error(String message) {
        return new WorldFormatException("Błąd JSON na pozycji " + pos + ": " + message);
    }
}
