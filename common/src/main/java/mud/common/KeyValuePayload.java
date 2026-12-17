package mud.common;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Treść wielopolowa: linie {@code klucz=wartość} rozdzielone znakiem nowej linii.
 * W wartościach {@code \} zapisujemy jako {@code \\}, a nową linię jako {@code \n}
 * (to escapowanie wewnętrzne, niezależne od escapowania całej treści w {@link Message}).
 */
public final class KeyValuePayload {
    private KeyValuePayload() {
    }

    public static String encode(Map<String, String> fields) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : fields.entrySet()) {
            String key = e.getKey();
            if (key.isEmpty() || key.contains("=") || key.contains("\n") || key.contains("\\")) {
                throw new IllegalArgumentException("nieprawidłowy klucz: " + key);
            }
            if (!sb.isEmpty()) {
                sb.append('\n');
            }
            sb.append(key).append('=').append(escapeValue(e.getValue()));
        }
        return sb.toString();
    }

    public static Map<String, String> decode(String payload) throws ProtocolException {
        Map<String, String> fields = new LinkedHashMap<>();
        if (payload.isEmpty()) {
            return fields;
        }
        for (String line : payload.split("\n", -1)) {
            int eq = line.indexOf('=');
            if (eq <= 0) {
                throw new ProtocolException("nieprawidłowa linia treści: " + line);
            }
            fields.put(line.substring(0, eq), unescapeValue(line.substring(eq + 1)));
        }
        return fields;
    }

    /** Zwraca wymagane pole albo zgłasza błąd protokołu. */
    public static String require(Map<String, String> fields, String key) throws ProtocolException {
        String value = fields.get(key);
        if (value == null) {
            throw new ProtocolException("brak pola '" + key + "'");
        }
        return value;
    }

    private static String escapeValue(String value) {
        return value.replace("\\", "\\\\").replace("\n", "\\n");
    }

    private static String unescapeValue(String value) throws ProtocolException {
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != '\\') {
                sb.append(c);
                continue;
            }
            if (i + 1 >= value.length()) {
                throw new ProtocolException("niedokończona sekwencja escape w wartości");
            }
            char next = value.charAt(++i);
            if (next == '\\') {
                sb.append('\\');
            } else if (next == 'n') {
                sb.append('\n');
            } else {
                throw new ProtocolException("nieznana sekwencja escape w wartości: \\" + next);
            }
        }
        return sb.toString();
    }
}
