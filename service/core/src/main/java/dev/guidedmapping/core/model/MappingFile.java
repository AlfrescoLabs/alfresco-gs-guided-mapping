package dev.guidedmapping.core.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** The export file. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MappingFile(int formatVersion, String generatedAt, RepositoryInfo repository, List<Mapping> mappings) {

    public static final int FORMAT_VERSION = 1;

    public MappingFile {
        mappings = List.copyOf(mappings);
    }
}
