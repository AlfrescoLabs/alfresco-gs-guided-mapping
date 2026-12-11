package dev.guidedmapping.core.suggest;

import dev.guidedmapping.connector.api.model.PropertyItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The target property name of a suggested row: the property title in lower camel case ("Created Date"
 * gives {@code createdDate}). Without a title (the title equals the id), or when the title has no ASCII
 * letter or digit, the local part of the id is used as is. The browser uses the same rule.
 */
public final class TargetPropertyNames {

    private TargetPropertyNames() {}

    public static String of(PropertyItem property) {
        String local = localPart(property.qname());
        if (property.title() == null || property.title().equals(property.qname())) {
            return local;
        }
        String name = lowerCamel(property.title());
        return name.isEmpty() ? local : name;
    }

    /** Splits on runs of characters outside A-Z, a-z and 0-9, lower-cases each word, then joins in camel case. */
    static String lowerCamel(String text) {
        List<String> words = new ArrayList<>();
        for (String word : text.split("[^A-Za-z0-9]+")) {
            if (!word.isEmpty()) {
                words.add(word.toLowerCase(Locale.ROOT));
            }
        }
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < words.size(); i++) {
            String word = words.get(i);
            result.append(i == 0 ? word : Character.toUpperCase(word.charAt(0)) + word.substring(1));
        }
        return result.toString();
    }

    private static String localPart(String qname) {
        int colon = qname.indexOf(':');
        return colon < 0 ? qname : qname.substring(colon + 1);
    }
}
