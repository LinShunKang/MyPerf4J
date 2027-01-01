package cn.myperf4j.base.test;

import cn.myperf4j.base.util.DateUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static java.time.temporal.ChronoUnit.DAYS;
import static java.time.temporal.ChronoUnit.HOURS;
import static java.time.temporal.ChronoUnit.MINUTES;

/**
 * Created by LinShunkang on 2018/10/28
 */
public class DateUtilsTest {

    @Test
    public void test() {
        final Instant now = Instant.now();
        Assertions.assertTrue(DateUtils.isSameMinute(now, now));
        Assertions.assertTrue(DateUtils.isSameHour(now, now));
        Assertions.assertTrue(DateUtils.isSameDay(now, now));

        final Instant plusMinute = now.plus(1, MINUTES);
        Assertions.assertFalse(DateUtils.isSameMinute(now, plusMinute));

        final Instant plusHour = plusMinute.plus(1, HOURS);
        Assertions.assertFalse(DateUtils.isSameHour(now, plusHour));

        final Instant plusDay = plusHour.plus(1, DAYS);
        Assertions.assertFalse(DateUtils.isSameDay(now, plusDay));
    }
}
