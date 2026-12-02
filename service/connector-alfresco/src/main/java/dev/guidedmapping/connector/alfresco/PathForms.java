package dev.guidedmapping.connector.alfresco;

import java.util.ArrayList;
import java.util.List;

/**
 * Location path forms. Stored: {@code /Sites/legal/documentLibrary/Contracts}. Display:
 * {@code legal / Contracts}. Relative (from Company Home): {@code Sites/legal/documentLibrary/Contracts}.
 */
public final class PathForms {

    private static final String COMPANY_HOME = "/Company Home";

    private PathForms() {}

    /** A search or node {@code path.name} (with {@code /Company Home}) to the stored form. */
    public static String fromSearchPath(String pathName) {
        if (pathName.startsWith(COMPANY_HOME)) {
            String rest = pathName.substring(COMPANY_HOME.length());
            return rest.isEmpty() ? "/" : rest;
        }
        return pathName;
    }

    /** The stored form to the display form. */
    public static String display(String stored) {
        List<String> segments = segments(stored);
        if (segments.size() >= 3
                && segments.get(0).equals("Sites")
                && segments.get(2).equals("documentLibrary")) {
            List<String> shown = new ArrayList<>();
            shown.add(segments.get(1));
            shown.addAll(segments.subList(3, segments.size()));
            return String.join(" / ", shown);
        }
        return String.join(" / ", segments);
    }

    /** The display or stored form to the stored form. */
    public static String toStored(String value) {
        if (value.startsWith("/")) {
            return value;
        }
        List<String> segments = new ArrayList<>();
        for (String part : value.split("/")) {
            if (!part.isBlank()) {
                segments.add(part.trim());
            }
        }
        if (segments.isEmpty()) {
            return "/";
        }
        if (segments.get(0).equals("Shared")) {
            return "/" + String.join("/", segments);
        }
        List<String> stored = new ArrayList<>(List.of("Sites", segments.get(0), "documentLibrary"));
        stored.addAll(segments.subList(1, segments.size()));
        return "/" + String.join("/", stored);
    }

    /** The stored form to the {@code relativePath} from Company Home. */
    public static String toRelativePath(String stored) {
        return stored.startsWith("/") ? stored.substring(1) : stored;
    }

    /** Folder depth below its location root (document library or Shared). */
    public static int depth(String stored) {
        List<String> segments = segments(stored);
        if (segments.size() >= 3
                && segments.get(0).equals("Sites")
                && segments.get(2).equals("documentLibrary")) {
            return segments.size() - 3;
        }
        if (!segments.isEmpty() && segments.get(0).equals("Shared")) {
            return segments.size() - 1;
        }
        return segments.size();
    }

    private static List<String> segments(String stored) {
        List<String> segments = new ArrayList<>();
        for (String part : stored.split("/")) {
            if (!part.isEmpty()) {
                segments.add(part);
            }
        }
        return segments;
    }
}
