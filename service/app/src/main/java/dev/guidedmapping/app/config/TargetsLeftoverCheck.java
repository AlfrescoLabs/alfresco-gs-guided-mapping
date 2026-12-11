package dev.guidedmapping.app.config;

import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;

/**
 * Target content types come from the groups in the UI. An install that still sets {@code TARGETS_FILE} or
 * has {@code targets.yml} in the config folder gets one warning; the file is ignored and the app starts.
 */
public class TargetsLeftoverCheck implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(TargetsLeftoverCheck.class);

    static final String WARNING = "TARGETS_FILE is set or /config/targets.yml exists. Target content types now come"
            + " from the groups in the UI; the file is ignored.";

    private final Environment environment;
    private final Path configDir;

    public TargetsLeftoverCheck(Environment environment, Path configDir) {
        this.environment = environment;
        this.configDir = configDir;
    }

    /** True when a leftover setting or file is found. */
    boolean leftover() {
        String setting = environment.getProperty("TARGETS_FILE");
        return (setting != null && !setting.isBlank()) || Files.exists(configDir.resolve("targets.yml"));
    }

    @Override
    public void run(ApplicationArguments args) {
        if (leftover()) {
            LOG.warn(WARNING);
        }
    }
}
