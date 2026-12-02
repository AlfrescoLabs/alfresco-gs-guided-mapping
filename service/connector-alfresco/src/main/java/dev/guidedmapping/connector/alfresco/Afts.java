package dev.guidedmapping.connector.alfresco;

import java.util.List;
import java.util.stream.Collectors;

/** Builds pieces of Alfresco FTS queries. */
public final class Afts {

    private Afts() {}

    /** A quoted AFTS string literal; backslash and double quote are escaped. */
    public static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /** ISO 9075 encoding of one QName path segment, for PATH queries. */
    public static String iso9075(String name) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean valid =
                    Character.isLetter(c) || c == '_' || (i > 0 && (Character.isDigit(c) || c == '-' || c == '.'));
            if (valid) {
                out.append(c);
            } else {
                out.append(String.format("_x%04X_", (int) c));
            }
        }
        return out.toString();
    }

    /** The PATH member query for a category path such as {@code HR/Personnel} (subcategories included). */
    public static String categoryMembers(String categoryPath) {
        String segments = List.of(categoryPath.split("/")).stream()
                .filter(segment -> !segment.isEmpty())
                .map(segment -> "cm:" + iso9075(segment))
                .collect(Collectors.joining("/"));
        return "PATH:\"/cm:categoryRoot/cm:generalclassifiable/" + segments + "//member\"";
    }
}
