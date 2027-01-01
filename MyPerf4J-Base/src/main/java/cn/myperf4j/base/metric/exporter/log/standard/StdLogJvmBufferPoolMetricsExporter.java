package cn.myperf4j.base.metric.exporter.log.standard;

import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.metric.JvmBufferPoolMetrics;
import cn.myperf4j.base.metric.exporter.log.AbstractLogJvmBufferPoolMetricsExporter;
import cn.myperf4j.base.metric.formatter.standard.StdJvmBufferPoolMetricsFormatter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Created by LinShunkang on 2018/8/25
 */
public class StdLogJvmBufferPoolMetricsExporter extends AbstractLogJvmBufferPoolMetricsExporter {

    private static final Logger LOGGER = LoggerFactory.getLogger(StdLogJvmBufferPoolMetricsExporter.class);

    private static final StdJvmBufferPoolMetricsFormatter FORMATTER = new StdJvmBufferPoolMetricsFormatter();

    private final ConcurrentMap<Long, List<JvmBufferPoolMetrics>> metricsMap = new ConcurrentHashMap<>(8);

    @Override
    public void beforeProcess(long processId, long startMillis, long stopMillis) {
        metricsMap.put(processId, new ArrayList<>(2));
    }

    @Override
    public void process(JvmBufferPoolMetrics metrics, long processId, long startMillis, long stopMillis) {
        final List<JvmBufferPoolMetrics> metricsList = metricsMap.get(processId);
        if (metricsList != null) {
            metricsList.add(metrics);
        } else {
            LOGGER.error("process({}, {}, {}): metricsList is null!", processId, startMillis, stopMillis);
        }
    }

    @Override
    public void afterProcess(long processId, long startMillis, long stopMillis) {
        final List<JvmBufferPoolMetrics> metricsList = metricsMap.remove(processId);
        if (metricsList != null) {
            appender.appendAndFlush(FORMATTER.format(metricsList, startMillis, stopMillis));
        } else {
            LOGGER.error("afterProcess({}, {}, {}): metricsList is null!", processId, startMillis, stopMillis);
        }
    }
}
