package dev.guidedmapping.core.model;

import dev.guidedmapping.core.suggest.NameNormaliser;
import java.util.List;
import java.util.Optional;

/**
 * Names of groups. Two names are the same group when their keys are equal. The key is the normalised name
 * of the rule suggestions (case, separators, camel case, QName prefixes and simple plurals are ignored).
 */
public final class GroupNames {

    public static final int MAX_LENGTH = 100;

    private GroupNames() {}

    public static String key(String name) {
        return NameNormaliser.normalise(name);
    }

    public static boolean same(String a, String b) {
        return key(a).equals(key(b));
    }

    /** Trimmed, 1 to 100 characters, at least one Unicode letter or digit, and a key that is not empty. */
    public static boolean valid(String name) {
        if (name == null || name.isEmpty() || name.length() > MAX_LENGTH || !name.equals(name.strip())) {
            return false;
        }
        return name.codePoints().anyMatch(Character::isLetterOrDigit)
                && !key(name).isEmpty();
    }

    /**
     * Trims, cuts to 100 characters and trims again. The result can still be not {@link #valid(String)}.
     */
    public static String clean(String name) {
        String text = name == null ? "" : name.strip();
        if (text.length() > MAX_LENGTH) {
            text = text.substring(0, MAX_LENGTH).strip();
        }
        return text;
    }

    /** The group with the same key as the name. */
    public static Optional<Group> find(List<Group> groups, String name) {
        String key = key(name);
        return groups.stream().filter(group -> key(group.name()).equals(key)).findFirst();
    }
}
