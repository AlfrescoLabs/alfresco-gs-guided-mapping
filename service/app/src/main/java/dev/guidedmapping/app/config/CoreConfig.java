package dev.guidedmapping.app.config;

import dev.guidedmapping.ai.AiSettings;
import dev.guidedmapping.app.net.HostGuard;
import dev.guidedmapping.core.ai.OperationValidator;
import dev.guidedmapping.core.check.CheckService;
import dev.guidedmapping.core.check.FlagEngine;
import dev.guidedmapping.core.export.ExportWriter;
import dev.guidedmapping.core.model.SchemaValidator;
import dev.guidedmapping.core.suggest.RuleSuggester;
import dev.guidedmapping.core.targets.NamingTable;
import dev.guidedmapping.core.targets.NamingTableLoader;
import dev.guidedmapping.core.targets.TargetTypes;
import dev.guidedmapping.core.targets.TargetTypesLoader;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import tools.jackson.databind.json.JsonMapper;

/** Beans of the core module. Core classes take their settings as constructor parameters. */
@Configuration
@EnableConfigurationProperties(GmProperties.class)
public class CoreConfig {

    @Bean
    TargetTypes targetTypes(GmProperties properties, ResourceLoader loader) {
        Resource resource = loader.getResource(properties.targetsFile());
        try (InputStream input = resource.getInputStream()) {
            return TargetTypesLoader.load(input, fileName(resource, "targets.yml"));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + properties.targetsFile(), e);
        }
    }

    @Bean
    NamingTable namingTable(GmProperties properties, ResourceLoader loader) {
        Resource resource = loader.getResource(properties.namingTableFile());
        try (InputStream input = resource.getInputStream()) {
            return NamingTableLoader.load(input, fileName(resource, "naming-table.yml"));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + properties.namingTableFile(), e);
        }
    }

    @Bean
    SchemaValidator schemaValidator() {
        return new SchemaValidator();
    }

    @Bean
    RandomGenerator randomGenerator() {
        return new SplittableRandom();
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    RuleSuggester ruleSuggester() {
        return new RuleSuggester();
    }

    @Bean
    FlagEngine flagEngine(GmProperties properties) {
        return new FlagEngine(
                properties.check().f3MinShare(), properties.check().f3MinMatches());
    }

    @Bean
    CheckService checkService(
            TargetTypes targets,
            SchemaValidator validator,
            FlagEngine flags,
            RandomGenerator random,
            GmProperties properties) {
        return new CheckService(
                targets,
                validator,
                flags,
                random,
                properties.check().sampleSize(),
                properties.check().secondaryChildrenNote());
    }

    @Bean
    ExportWriter exportWriter(Clock clock) {
        return new ExportWriter(clock);
    }

    @Bean
    HostGuard hostGuard(GmProperties properties) {
        return new HostGuard(properties.security().allowedRepositoryHosts());
    }

    @Bean
    OperationValidator operationValidator(SchemaValidator schemaValidator, TargetTypes targets) {
        return new OperationValidator(
                schemaValidator, targets, JsonMapper.builder().build());
    }

    @Bean
    AiSettings aiSettings(GmProperties properties) {
        GmProperties.Ai ai = properties.ai();
        return new AiSettings(
                ai.baseUrl(),
                ai.model(),
                ai.apiKey(),
                ai.contextTokens(),
                ai.inputTokens(),
                ai.outputTokens(),
                ai.timeout(),
                ai.redactNames(),
                ai.providerLabel());
    }

    private static String fileName(Resource resource, String fallback) {
        String name = resource.getFilename();
        return name == null ? fallback : name;
    }
}
