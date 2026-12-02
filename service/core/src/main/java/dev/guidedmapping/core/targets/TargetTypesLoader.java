package dev.guidedmapping.core.targets;

import dev.guidedmapping.connector.api.model.DataType;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;

/** Reads {@code targets.yml}. Any problem stops startup with the file name and line. */
public final class TargetTypesLoader {

    private TargetTypesLoader() {}

    public static TargetTypes load(InputStream input, String fileName) {
        YamlTree yaml = new YamlTree(fileName);
        MappingNode root = yaml.root(input);
        List<TargetType> targets = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (Node item : yaml.requiredList(root, "targets")) {
            MappingNode target = yaml.mapping(item, "a target");
            String name = yaml.requiredString(target, "name");
            if (!names.add(name)) {
                throw yaml.error(target, "duplicate target name '" + name + "'");
            }
            List<TargetType.TargetProperty> properties = new ArrayList<>();
            for (Node propertyNode : yaml.requiredList(target, "properties")) {
                MappingNode property = yaml.mapping(propertyNode, "a property");
                String dataType = yaml.requiredString(property, "dataType");
                DataType type;
                try {
                    type = DataType.fromJson(dataType);
                } catch (IllegalArgumentException e) {
                    throw yaml.error(property, "unknown dataType '" + dataType + "'");
                }
                properties.add(new TargetType.TargetProperty(
                        yaml.requiredString(property, "name"), yaml.requiredString(property, "title"), type));
            }
            targets.add(new TargetType(
                    name,
                    yaml.optionalStrings(target, "synonyms"),
                    yaml.optionalStrings(target, "repositoryTypes"),
                    properties));
        }
        return new TargetTypes(targets);
    }
}
