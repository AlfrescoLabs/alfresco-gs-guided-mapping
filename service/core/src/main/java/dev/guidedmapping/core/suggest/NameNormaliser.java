package dev.guidedmapping.core.suggest;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Normalises names for matching: case, separators, camel case, QName prefixes and simple plurals. */
public final class NameNormaliser {

    private NameNormaliser() {}

    public static String normalise(String name) {
        if (name == null) {
            return "";
        }
        String text = name;
        int colon = text.indexOf(':');
        if (colon >= 0 && colon < text.length() - 1 && text.indexOf(' ') < 0) {
            text = text.substring(colon + 1);
        }
        text = text.replaceAll("([a-z0-9])([A-Z])", "$1 $2");
        List<String> tokens = new ArrayList<>();
        for (String raw : text.split("[/_\\-.\\s:]+")) {
            if (!raw.isEmpty()) {
                tokens.add(singular(raw.toLowerCase(Locale.ROOT)));
            }
        }
        return String.join(" ", tokens);
    }

    private static String singular(String word) {
        if (word.endsWith("ies") && word.length() > 3) {
            return word.substring(0, word.length() - 3) + "y";
        }
        if (word.endsWith("s") && word.length() > 3) {
            return word.substring(0, word.length() - 1);
        }
        return word;
    }
}
