package cn.myperf4j.base.metric.exporter.log;

import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.base.log.appender.LogAppender;
import cn.myperf4j.base.metric.exporter.JvmFileDescMetricsExporter;

import static cn.myperf4j.base.log.appender.LogAppenderFactory.getAppender;

/**
 * Created by LinShunkang on 2019/11/09
 */
public abstract class AbstractLogJvmFileDescMetricsExporter implements JvmFileDescMetricsExporter {

    protected final LogAppender appender = getAppender(ProfilingConfig.metricsConfig().fileDescMetricsFile());

    @Override
    public void beforeProcess(long processId, long startMillis, long stopMillis) {
        //empty
    }

    @Override
    public void afterProcess(long processId, long startMillis, long stopMillis) {
        appender.flush();
    }
}
