package cn.myperf4j.base.metric.exporter.log;

import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.base.log.appender.LogAppender;
import cn.myperf4j.base.metric.exporter.JvmClassMetricsExporter;

import static cn.myperf4j.base.log.appender.LogAppenderFactory.getAppender;

/**
 * Created by LinShunkang on 2018/8/25
 */
public abstract class AbstractLogJvmClassMetricsExporter implements JvmClassMetricsExporter {

    protected final LogAppender appender = getAppender(ProfilingConfig.metricsConfig().classMetricsFile());

    @Override
    public void beforeProcess(long processId, long startMillis, long stopMillis) {
        //empty
    }

    @Override
    public void afterProcess(long processId, long startMillis, long stopMillis) {
        appender.flush();
    }
}
