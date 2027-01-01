package cn.myperf4j.base.util;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static cn.myperf4j.base.util.DateUtils.isSameDay;
import static cn.myperf4j.base.util.DateUtils.isSameHour;
import static cn.myperf4j.base.util.DateUtils.isSameMinute;
import static java.time.temporal.ChronoUnit.DAYS;
import static java.time.temporal.ChronoUnit.HOURS;
import static java.time.temporal.ChronoUnit.MINUTES;

/**
 * Created by LinShunkang on 2020/07/26
 */
public class DateUtilsTest {

    @Test
    public void testSameDay() {
        final Instant now = Instant.now();
        Assertions.assertTrue(isSameDay(now, now));
        Assertions.assertFalse(isSameDay(now, now.plus(1, DAYS)));

        final ZoneId shanghai = ZoneId.of("Asia/Shanghai");
        final Instant lateNight = ZonedDateTime.of(2026, 12, 31, 0, 30, 0, 0, shanghai).toInstant();
        final Instant afternoon = ZonedDateTime.of(2026, 12, 31, 23, 59, 59, 0, shanghai).toInstant();
        final Instant prevNight = ZonedDateTime.of(2026, 12, 30, 23, 59, 59, 0, shanghai).toInstant();
        Assertions.assertTrue(isSameDay(lateNight, afternoon, shanghai));
        Assertions.assertFalse(isSameDay(prevNight, lateNight, shanghai));
    }

    @Test
    public void testSameMinute() {
        final Instant now = Instant.now();
        Assertions.assertTrue(isSameMinute(now, now));
        Assertions.assertFalse(isSameMinute(now, now.plus(1, MINUTES)));
    }

    @Test
    public void testSameHour() {
        final Instant now = Instant.now();
        Assertions.assertTrue(isSameHour(now, now));
        Assertions.assertFalse(isSameHour(now, now.plus(1, HOURS)));
    }
}
