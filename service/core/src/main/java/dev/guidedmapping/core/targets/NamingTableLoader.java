package dev.guidedmapping.core.targets;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;

/** Reads {@code naming-table.yml}: flat rows with a signal, a hint and one column per repository. */
public final class NamingTableLoader {

    private NamingTableLoader() {}

    public static NamingTable load(InputStream input, String fileName) {
        YamlTree yaml = new YamlTree(fileName);
        MappingNode root = yaml.root(input);
        List<NamingTable.Row> rows = new ArrayList<>();
        for (Node item : yaml.requiredList(root, "rows")) {
            MappingNode row = yaml.mapping(item, "a row");
            Map<String, String> values = new LinkedHashMap<>();
            for (String column : NamingTable.COLUMNS) {
                values.put(column, yaml.requiredString(row, column));
            }
            rows.add(new NamingTable.Row(yaml.requiredString(row, "signal"), yaml.requiredString(row, "hint"), values));
        }
        return new NamingTable(rows);
    }
}
