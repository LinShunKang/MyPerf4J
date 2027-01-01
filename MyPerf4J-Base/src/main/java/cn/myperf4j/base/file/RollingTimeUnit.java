package cn.myperf4j.base.file;

import cn.myperf4j.base.util.DateUtils;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static java.time.ZoneId.systemDefault;
import static java.time.format.DateTimeFormatter.ofPattern;
import static java.time.temporal.ChronoUnit.HOURS;
import static java.time.temporal.ChronoUnit.MINUTES;

/**
 * Created by LinShunkang on 2026/12/31
 */
public enum RollingTimeUnit {

    DAILY("'.'yyyy-MM-dd") {
        @Override
        Instant computeEpoch(Instant now, int epochOffset, ZoneId zoneId) {
            return now.atZone(zoneId)
                    .toLocalDate()
                    .plusDays(epochOffset)
                    .atStartOfDay(zoneId)
                    .toInstant();
        }

        @Override
        boolean isSameEpoch(Instant instant1, Instant instant2, ZoneId zoneId) {
            return DateUtils.isSameDay(instant1, instant2, zoneId);
        }
    },

    HOURLY("'.'yyyy-MM-dd-HH") {
        @Override
        Instant computeEpoch(Instant now, int epochOffset, ZoneId zoneId) {
            return now.atZone(zoneId)
                    .truncatedTo(HOURS)
                    .plusHours(epochOffset)
                    .toInstant();
        }

        @Override
        boolean isSameEpoch(Instant instant1, Instant instant2, ZoneId zoneId) {
            return DateUtils.isSameHour(instant1, instant2, zoneId);
        }
    },

    MINUTELY("'.'yyyy-MM-dd-HH-mm") {
        @Override
        Instant computeEpoch(Instant now, int epochOffset, ZoneId zoneId) {
            return now.atZone(zoneId)
                    .truncatedTo(MINUTES)
                    .plusMinutes(epochOffset)
                    .toInstant();
        }

        @Override
        boolean isSameEpoch(Instant instant1, Instant instant2, ZoneId zoneId) {
            return DateUtils.isSameMinute(instant1, instant2, zoneId);
        }
    };

    private final DateTimeFormatter defaultFormatter;

    RollingTimeUnit(String datePattern) {
        this.defaultFormatter = ofPattern(datePattern).withZone(systemDefault());
    }

    DateTimeFormatter formatter(ZoneId zoneId) {
        return defaultFormatter.withZone(zoneId);
    }

    abstract Instant computeEpoch(Instant now, int epochOffset, ZoneId zoneId);

    abstract boolean isSameEpoch(Instant instant1, Instant instant2, ZoneId zoneId);
}
