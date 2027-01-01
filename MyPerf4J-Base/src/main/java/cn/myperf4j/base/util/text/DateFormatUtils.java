package cn.myperf4j.base.util.text;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static java.time.Instant.ofEpochMilli;

/**
 * Created by LinShunkang on 2018/8/22
 */
public final class DateFormatUtils {

    private static final DateTimeFormatter STANDARD_SECONDS_FORMATTER = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private static final DateTimeFormatter STANDARD_MILLIS_FORMATTER = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
            .withZone(ZoneId.systemDefault());

    public static String formatToSeconds(long millis) {
        return STANDARD_SECONDS_FORMATTER.format(ofEpochMilli(millis));
    }

    public static String formatToMillis(long millis) {
        return STANDARD_MILLIS_FORMATTER.format(ofEpochMilli(millis));
    }

    public static <T extends Appendable> T formatMillisToBuf(long millis, T buf) {
        STANDARD_MILLIS_FORMATTER.formatTo(ofEpochMilli(millis), buf);
        return buf;
    }

    private DateFormatUtils() {
        //empty
    }
}
