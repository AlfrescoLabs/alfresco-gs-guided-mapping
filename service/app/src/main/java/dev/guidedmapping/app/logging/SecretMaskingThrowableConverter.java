package dev.guidedmapping.app.logging;

import ch.qos.logback.classic.pattern.ThrowableProxyConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

/** Stack trace converter that hides the same secrets as {@link SecretMaskingConverter}. */
public class SecretMaskingThrowableConverter extends ThrowableProxyConverter {

    @Override
    public String convert(ILoggingEvent event) {
        return SecretMaskingConverter.mask(super.convert(event));
    }
}
