package cn.myperf4j.base.util;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

public final class DateUtils {

    private static final ZoneId ZONE_ID = ZoneId.systemDefault();

    public static boolean isSameDay(Instant instant1, Instant instant2) {
        return isSameDay(instant1, instant2, ZONE_ID);
    }

    public static boolean isSameDay(Instant instant1, Instant instant2, ZoneId zoneId) {
        final ZonedDateTime zdt1 = instant1.atZone(zoneId);
        final ZonedDateTime zdt2 = instant2.atZone(zoneId);
        return zdt1.toLocalDate().equals(zdt2.toLocalDate());
    }

    public static boolean isSameHour(Instant instant1, Instant instant2) {
        return isSameHour(instant1, instant2, ZONE_ID);
    }

    public static boolean isSameHour(Instant instant1, Instant instant2, ZoneId zoneId) {
        final ZonedDateTime zdt1 = instant1.atZone(zoneId);
        final ZonedDateTime zdt2 = instant2.atZone(zoneId);
        return zdt1.getHour() == zdt2.getHour()
                && zdt1.toLocalDate().equals(zdt2.toLocalDate());
    }

    public static boolean isSameMinute(Instant instant1, Instant instant2) {
        return isSameMinute(instant1, instant2, ZONE_ID);
    }

    public static boolean isSameMinute(Instant instant1, Instant instant2, ZoneId zoneId) {
        final ZonedDateTime zdt1 = instant1.atZone(zoneId);
        final ZonedDateTime zdt2 = instant2.atZone(zoneId);
        return zdt1.getMinute() == zdt2.getMinute()
                && zdt1.getHour() == zdt2.getHour()
                && zdt1.toLocalDate().equals(zdt2.toLocalDate());
    }

    private DateUtils() {
        //empty
    }
}
