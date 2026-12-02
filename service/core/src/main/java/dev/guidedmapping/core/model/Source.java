package dev.guidedmapping.core.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * A mapping source. {@code type} holds the connector's native word and is the JSON discriminator;
 * {@code signal} is the neutral word, written for consumers and ignored on read.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = Source.LocationSource.class, name = "folder"),
    @JsonSubTypes.Type(value = Source.TypeSource.class, name = "contentType"),
    @JsonSubTypes.Type(value = Source.TagSource.class, name = "tag"),
    @JsonSubTypes.Type(value = Source.CategorySource.class, name = "category"),
    @JsonSubTypes.Type(value = Source.PropertySource.class, name = "property")
})
@JsonIgnoreProperties(value = "signal", allowGetters = true)
public sealed interface Source {

    @JsonProperty("signal")
    String signal();

    record LocationSource(String path, boolean includeSubfolders) implements Source {
        @Override
        public String signal() {
            return "location";
        }
    }

    record TypeSource(String contentType) implements Source {
        @Override
        public String signal() {
            return "type";
        }
    }

    record TagSource(String tag) implements Source {
        @Override
        public String signal() {
            return "label";
        }
    }

    record CategorySource(String path) implements Source {
        @Override
        public String signal() {
            return "label";
        }
    }

    record PropertySource(String property, String value) implements Source {
        @Override
        public String signal() {
            return "property";
        }
    }
}
