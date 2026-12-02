package dev.guidedmapping.app.api;

import dev.guidedmapping.app.config.GmProperties;
import dev.guidedmapping.app.session.ConnectionState;
import dev.guidedmapping.app.session.SessionState;
import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.model.Sample;
import dev.guidedmapping.core.check.CheckService;
import dev.guidedmapping.core.check.result.CheckResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.random.RandomGenerator;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** {@code POST /api/check} and {@code POST /api/sample}. */
@RestController
public class CheckController {

    private final CheckService checks;
    private final GmProperties properties;
    private final RandomGenerator random;
    private final Clock clock;

    public CheckController(CheckService checks, GmProperties properties, RandomGenerator random, Clock clock) {
        this.checks = checks;
        this.properties = properties;
        this.random = random;
        this.clock = clock;
    }

    @PostMapping("/api/check")
    public CheckResult check(@Valid @RequestBody Dtos.CheckRequest body, HttpServletRequest request) {
        ConnectionState state = SessionState.of(request.getSession(true)).get(body.connectionId());
        CheckService.Mode mode = mode(body.mode());
        return checks.check(
                new CheckService.Request(
                        body.revision(),
                        mode,
                        body.baselineSampleId(),
                        body.earlierSources() == null ? List.of() : body.earlierSources(),
                        body.state()),
                state);
    }

    @PostMapping("/api/sample")
    public Dtos.SampleResponse sample(@Valid @RequestBody Dtos.SampleRequest body, HttpServletRequest request) {
        ConnectionState state = SessionState.of(request.getSession(true)).get(body.connectionId());
        Instant now = clock.instant();
        Instant last = state.lastSampleRequest();
        Duration cooldown = Duration.ofSeconds(properties.check().sampleCooldownSeconds());
        if (last != null && last.plus(cooldown).isAfter(now)) {
            long wait = Math.max(1, Duration.between(now, last.plus(cooldown)).toSeconds());
            throw new ApiErrorException(
                    ErrorCode.SAMPLE_COOLDOWN,
                    "Sample cooldown",
                    Map.of("retryAfterSeconds", wait),
                    Map.of("Retry-After", Long.toString(wait)));
        }
        state.markSampleRequest(now);
        Sample sample =
                state.connector().sample(state.settings(), properties.check().sampleSize(), random);
        state.replaceSample(sample);
        return new Dtos.SampleResponse(
                sample.sampleId(),
                sample.items().size(),
                sample.total(),
                sample.method().name().toLowerCase(Locale.ROOT));
    }

    static CheckService.Mode mode(String value) {
        try {
            return CheckService.Mode.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new RepositoryException(ErrorCode.INVALID_REQUEST, "Unknown mode " + value);
        }
    }
}
