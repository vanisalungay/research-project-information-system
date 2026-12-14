package com.rpis.backend.util;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;

import java.io.IOException;
import java.time.LocalDateTime;

/**
 * Serializes a notification's stored wall-clock timestamp with the institution's offset.
 *
 * <p>The zone-less column would otherwise be emitted without a zone and interpreted by
 * browsers in their own local zone; this appends the configured offset (for example
 * {@code +08:00}) without changing other entities' JSON.
 */
public class NotificationTimestampSerializer extends JsonSerializer<LocalDateTime> {

    @Override
    public void serialize(LocalDateTime value, JsonGenerator generator, SerializerProvider serializers)
            throws IOException {
        if (value == null) {
            generator.writeNull();
            return;
        }
        generator.writeString(value.atZone(RpisTimeZone.zone()).toOffsetDateTime().toString());
    }
}
