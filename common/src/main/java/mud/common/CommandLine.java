package mud.common;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Prosty parser argumentów: argumenty pozycyjne oraz opcje w postaci {@code --nazwa wartość}.
 */
public final class CommandLine {
    private final List<String> positional;
    private final Map<String, String> options;

    private CommandLine(List<String> positional, Map<String, String> options) {
        this.positional = positional;
        this.options = options;
    }

    /**
     * @param allowedOptions dozwolone nazwy opcji (bez {@code --})
     * @throws IllegalArgumentException przy nieznanej opcji lub braku wartości
     */
    public static CommandLine parse(String[] args, Set<String> allowedOptions) {
        List<String> positional = new ArrayList<>();
        Map<String, String> options = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (a.startsWith("--")) {
                String name = a.substring(2);
                if (!allowedOptions.contains(name)) {
                    throw new IllegalArgumentException("nieznana opcja: " + a);
                }
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("brak wartości dla opcji " + a);
                }
                options.put(name, args[++i]);
            } else {
                positional.add(a);
            }
        }
        return new CommandLine(List.copyOf(positional), Map.copyOf(options));
    }

    public List<String> positional() {
        return positional;
    }

    public int intOption(String name, int defaultValue, int min, int max) {
        String value = options.get(name);
        if (value == null) {
            return defaultValue;
        }
        int parsed;
        try {
            parsed = Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("opcja --" + name + " wymaga liczby, podano: " + value);
        }
        if (parsed < min || parsed > max) {
            throw new IllegalArgumentException("opcja --" + name + " musi być w zakresie " + min + ".." + max);
        }
        return parsed;
    }

    public String stringOption(String name, String defaultValue) {
        return options.getOrDefault(name, defaultValue);
    }
}
