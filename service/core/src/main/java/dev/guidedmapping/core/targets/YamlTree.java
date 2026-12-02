package dev.guidedmapping.core.targets;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

/** Small helpers over the SnakeYAML node tree, so errors can name the file and line. */
final class YamlTree {

    private final String fileName;

    YamlTree(String fileName) {
        this.fileName = fileName;
    }

    MappingNode root(InputStream input) {
        Node node = new Yaml(new LoaderOptions()).compose(new InputStreamReader(input, StandardCharsets.UTF_8));
        if (!(node instanceof MappingNode mapping)) {
            throw error(node, "the file must hold a mapping");
        }
        return mapping;
    }

    Optional<Node> child(MappingNode mapping, String key) {
        for (NodeTuple tuple : mapping.getValue()) {
            if (tuple.getKeyNode() instanceof ScalarNode scalar
                    && scalar.getValue().equals(key)) {
                return Optional.of(tuple.getValueNode());
            }
        }
        return Optional.empty();
    }

    String requiredString(MappingNode mapping, String key) {
        Node node = child(mapping, key).orElseThrow(() -> error(mapping, "missing key '" + key + "'"));
        if (!(node instanceof ScalarNode scalar) || scalar.getValue().isBlank()) {
            throw error(node, "key '" + key + "' must be a non-empty text");
        }
        return scalar.getValue();
    }

    List<Node> requiredList(MappingNode mapping, String key) {
        Node node = child(mapping, key).orElseThrow(() -> error(mapping, "missing key '" + key + "'"));
        return list(node, key);
    }

    List<String> optionalStrings(MappingNode mapping, String key) {
        Optional<Node> node = child(mapping, key);
        if (node.isEmpty()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (Node item : list(node.get(), key)) {
            if (!(item instanceof ScalarNode scalar)) {
                throw error(item, "items of '" + key + "' must be texts");
            }
            values.add(scalar.getValue());
        }
        return values;
    }

    MappingNode mapping(Node node, String what) {
        if (!(node instanceof MappingNode mapping)) {
            throw error(node, what + " must be a mapping");
        }
        return mapping;
    }

    private List<Node> list(Node node, String key) {
        if (!(node instanceof SequenceNode sequence)) {
            throw error(node, "key '" + key + "' must be a list");
        }
        return sequence.getValue();
    }

    IllegalStateException error(Node node, String problem) {
        int line = node == null ? 1 : node.getStartMark().getLine() + 1;
        return new IllegalStateException(fileName + " line " + line + ": " + problem);
    }
}
