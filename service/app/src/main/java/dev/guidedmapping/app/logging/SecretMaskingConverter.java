package dev.guidedmapping.app.logging;

import ch.qos.logback.classic.pattern.MessageConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.util.regex.Pattern;

/** Log message converter that hides JSON password fields and Authorization header values. */
public class SecretMaskingConverter extends MessageConverter {

    private static final Pattern PASSWORD_JSON = Pattern.compile("(\"password\"\\s*:\\s*\")[^\"]*(\")");
    private static final Pattern PASSWORD_TEXT = Pattern.compile("(password=)[^,\\s\\]]*");
    private static final Pattern AUTHORIZATION =
            Pattern.compile("(?i)(authorization[\"']?\\s*[:=]\\s*[\"']?)[^\"',\\s\\]]+(\\s+[^\"',\\s\\]]+)?");
    private static final Pattern BASIC = Pattern.compile("(?i)(Basic\\s+)[A-Za-z0-9+/=]{8,}");

    @Override
    public String convert(ILoggingEvent event) {
        return mask(super.convert(event));
    }

    public static String mask(String message) {
        if (message == null) {
            return null;
        }
        String masked = PASSWORD_JSON.matcher(message).replaceAll("$1***$2");
        masked = PASSWORD_TEXT.matcher(masked).replaceAll("$1***");
        masked = AUTHORIZATION.matcher(masked).replaceAll("$1***");
        return BASIC.matcher(masked).replaceAll("$1***");
    }
}
