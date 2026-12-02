package dev.guidedmapping.connector.alfresco;

/** The documents that counts, totals and the sample consider: content without renditions, hidden nodes, posts or working copies. */
public final class DocumentFilter {

    public static final String QUERY = "TYPE:\"cm:content\" AND NOT TYPE:\"cm:thumbnail\" AND NOT ASPECT:\"sys:hidden\""
            + " AND NOT TYPE:\"fm:post\" AND NOT ASPECT:\"cm:workingcopy\"";

    private DocumentFilter() {}

    /** The filter combined with another query. */
    public static String and(String query) {
        return "(" + QUERY + ") AND (" + query + ")";
    }
}
