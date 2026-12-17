package mud.common;

/**
 * Escapowanie treści wiadomości: {@code \} -> {@code \\}, {@code |} -> {@code \|},
 * znak nowej linii -> {@code \n}. Dzięki temu treść może zawierać separator pola.
 */
public final class Escaping {
    private Escaping() {
    }

    public static String escape(String raw) {
        StringBuilder sb = new StringBuilder(raw.length() + 8);
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '|' -> sb.append("\\|");
                case '\n' -> sb.append("\\n");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * Odwraca {@link #escape(String)}. Nieznana sekwencja, samotny {@code \} na końcu
     * albo nieescapowany {@code |} oznaczają uszkodzoną wiadomość.
     */
    public static String unescape(String escaped) throws ProtocolException {
        StringBuilder sb = new StringBuilder(escaped.length());
        for (int i = 0; i < escaped.length(); i++) {
            char c = escaped.charAt(i);
            if (c == '|') {
                throw new ProtocolException("nieescapowany znak '|' w treści");
            }
            if (c != '\\') {
                sb.append(c);
                continue;
            }
            if (i + 1 >= escaped.length()) {
                throw new ProtocolException("niedokończona sekwencja escape na końcu treści");
            }
            char next = escaped.charAt(++i);
            switch (next) {
                case '\\' -> sb.append('\\');
                case '|' -> sb.append('|');
                case 'n' -> sb.append('\n');
                default -> throw new ProtocolException("nieznana sekwencja escape: \\" + next);
            }
        }
        return sb.toString();
    }
}
