package dev.guidedmapping.core.check;

import dev.guidedmapping.core.model.Source;
import java.util.Locale;

/** Overlap between two sources from the structure: folders, type hierarchy, categories, equal values. */
public final class OverlapDetector {

    private final SchemaIndex index;

    public OverlapDetector(SchemaIndex index) {
        this.index = index;
    }

    /** True when the two sources can match the same items, judged from the structure only. */
    public boolean structural(Source first, Source second) {
        return covers(first, second) || covers(second, first);
    }

    /** True when every item of {@code inner} is also an item of {@code outer}. */
    public boolean covers(Source outer, Source inner) {
        if (outer instanceof Source.LocationSource a && inner instanceof Source.LocationSource b) {
            return SchemaIndex.isSameOrUnderPath(b.path(), a.path());
        }
        if (outer instanceof Source.TypeSource a && inner instanceof Source.TypeSource b) {
            return index.isSameOrSubtype(b.contentType(), a.contentType());
        }
        if (outer instanceof Source.CategorySource a && inner instanceof Source.CategorySource b) {
            String lowerA = a.path().toLowerCase(Locale.ROOT);
            String lowerB = b.path().toLowerCase(Locale.ROOT);
            return SchemaIndex.isSameOrUnderPath(lowerB, lowerA);
        }
        if (outer instanceof Source.TagSource a && inner instanceof Source.TagSource b) {
            return a.tag().equalsIgnoreCase(b.tag());
        }
        if (outer instanceof Source.PropertySource a && inner instanceof Source.PropertySource b) {
            return a.property().equals(b.property())
                    && a.value().trim().equalsIgnoreCase(b.value().trim());
        }
        return false;
    }

    public static boolean sameKind(Source first, Source second) {
        return first.getClass().equals(second.getClass());
    }
}
