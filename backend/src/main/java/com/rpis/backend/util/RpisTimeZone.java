package com.rpis.backend.util;

import java.time.ZoneId;
import java.util.TimeZone;

/**
 * The institution's display zone, pinned once at start-up.
 *
 * <p>Notification timestamps are zone-less {@code TIMESTAMP} values written from the JVM
 * local clock; pinning the JVM default makes that wall-clock value independent of the
 * host's zone, and the notification serializer uses the same zone to emit an explicit
 * offset such as {@code +08:00}.
 */
public final class RpisTimeZone {

    private static volatile ZoneId zone = ZoneId.systemDefault();

    private RpisTimeZone() {
    }

    public static ZoneId zone() {
        return zone;
    }

    public static synchronized void use(String zoneId) {
        ZoneId resolved = ZoneId.of(zoneId);
        TimeZone.setDefault(TimeZone.getTimeZone(resolved));
        zone = resolved;
    }
}
