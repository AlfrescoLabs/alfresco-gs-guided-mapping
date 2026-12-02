package dev.guidedmapping.core.export;

import dev.guidedmapping.connector.api.model.ConnectionInfo;
import dev.guidedmapping.core.model.Mapping;
import dev.guidedmapping.core.model.MappingFile;
import dev.guidedmapping.core.model.RepositoryInfo;
import dev.guidedmapping.core.model.WorkingMapping;
import dev.guidedmapping.core.model.WorkingState;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Writes the export: working fields removed, generation time in UTC, repository info, file name. */
public final class ExportWriter {

    private final Clock clock;

    public ExportWriter(Clock clock) {
        this.clock = clock;
    }

    /** {@code state} must already have row 0 regenerated (see {@code CheckService.validated}). */
    public MappingFile write(WorkingState state, String connector, ConnectionInfo info) {
        List<Mapping> mappings =
                state.mappings().stream().map(WorkingMapping::toMapping).toList();
        String generatedAt = DateTimeFormatter.ISO_INSTANT.format(
                clock.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        return new MappingFile(
                MappingFile.FORMAT_VERSION,
                generatedAt,
                new RepositoryInfo(connector, info.product(), info.version()),
                mappings);
    }

    /** {@code mapping-<connection>-<yyyy-mm-dd>.json}; characters other than a-z, 0-9 and - become -. */
    public String fileName(String connectionName) {
        String name = connectionName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9-]", "-");
        String date = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC).toString();
        return "mapping-" + name + "-" + date + ".json";
    }
}
