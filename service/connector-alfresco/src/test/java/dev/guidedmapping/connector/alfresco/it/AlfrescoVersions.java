package dev.guidedmapping.connector.alfresco.it;

import java.util.Arrays;
import java.util.stream.Stream;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.ArgumentsProvider;
import org.junit.jupiter.params.support.ParameterDeclarations;

/**
 * Alfresco versions for {@code @ArgumentsSource}. The Maven build runs one Failsafe execution per
 * version (system property {@code it.alfresco.versions}), so each JVM starts a single stack.
 */
public class AlfrescoVersions implements ArgumentsProvider {

    public static final String DEFAULT = "7.4.2,25.3.0";

    @Override
    public Stream<? extends Arguments> provideArguments(ParameterDeclarations parameters, ExtensionContext context) {
        return Arrays.stream(System.getProperty("it.alfresco.versions", DEFAULT).split(","))
                .map(String::trim)
                .filter(version -> !version.isEmpty())
                .map(Arguments::of);
    }
}
