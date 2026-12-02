package dev.guidedmapping.app.api;

import dev.guidedmapping.app.session.ConnectionState;
import dev.guidedmapping.app.session.SessionState;
import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.core.check.CheckService;
import dev.guidedmapping.core.check.result.CheckResult;
import dev.guidedmapping.core.check.result.Flag;
import dev.guidedmapping.core.check.result.MappingCheck;
import dev.guidedmapping.core.export.ExportWriter;
import dev.guidedmapping.core.model.MappingFile;
import dev.guidedmapping.core.model.WorkingState;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** {@code POST /api/export}: checks the exact state again, refuses open flags, writes the file. */
@RestController
public class ExportController {

    private final CheckService checks;
    private final ExportWriter writer;

    public ExportController(CheckService checks, ExportWriter writer) {
        this.checks = checks;
        this.writer = writer;
    }

    @PostMapping("/api/export")
    public ResponseEntity<MappingFile> export(@Valid @RequestBody Dtos.ExportRequest body, HttpServletRequest request) {
        ConnectionState state = SessionState.of(request.getSession(true)).get(body.connectionId());
        CheckResult result = checks.check(
                new CheckService.Request(
                        body.revision(),
                        CheckService.Mode.EXPORT,
                        body.baselineSampleId(),
                        body.earlierSources() == null ? List.of() : body.earlierSources(),
                        body.state()),
                state);
        if (result.openFlags() > 0) {
            List<Dtos.BlockedFlag> open = new ArrayList<>();
            for (MappingCheck mapping : result.mappings()) {
                for (Flag flag : mapping.flags()) {
                    if (flag.open()) {
                        open.add(new Dtos.BlockedFlag(mapping.index(), mapping.id(), flag.code()));
                    }
                }
            }
            throw new ApiErrorException(
                    ErrorCode.EXPORT_BLOCKED,
                    "Open flags at export",
                    Map.of("openFlags", result.openFlags(), "flags", open),
                    Map.of());
        }
        WorkingState validated = checks.validated(body.state(), state.schema());
        MappingFile file = writer.write(validated, state.connector().id(), state.info());
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(writer.fileName(state.name()))
                                .build()
                                .toString())
                .body(file);
    }
}
