package dev.guidedmapping.app.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

class TargetsLeftoverCheckTest {

    @TempDir
    Path configDir;

    @Test
    void aSetTargetsFileIsALeftover() {
        MockEnvironment environment = new MockEnvironment().withProperty("TARGETS_FILE", "file:/config/targets.yml");
        assertThat(new TargetsLeftoverCheck(environment, configDir).leftover()).isTrue();
    }

    @Test
    void aTargetsFileInTheConfigFolderIsALeftover() throws Exception {
        Files.writeString(configDir.resolve("targets.yml"), "targets: []\n");
        assertThat(new TargetsLeftoverCheck(new MockEnvironment(), configDir).leftover())
                .isTrue();
    }

    @Test
    void neitherIsNoLeftover() {
        TargetsLeftoverCheck check = new TargetsLeftoverCheck(new MockEnvironment(), configDir);
        assertThat(check.leftover()).isFalse();
        check.run(null);
    }
}
