package dev.guidedmapping.core.targets;

import java.util.List;
import java.util.Map;

/** The naming table shown under "How this repository names things". */
public record NamingTable(List<Row> rows) {

    public static final List<String> COLUMNS = List.of("alfresco", "nuxeo", "onbase", "sharepoint", "googledrive");

    public NamingTable {
        rows = List.copyOf(rows);
    }

    public record Row(String signal, String hint, Map<String, String> values) {
        public Row {
            values = Map.copyOf(values);
        }
    }
}
