package cn.myperf4j.base.metric.exporter.log.standard;

import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.metric.JvmMemoryMetricsV3;
import cn.myperf4j.base.metric.exporter.log.AbstractLogJvmMemoryMetricsV3Exporter;
import cn.myperf4j.base.metric.formatter.standard.StdJvmMemoryMetricsV3Formatter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Created by LinShunkang on 2026/06/30
 */
public class StdLogJvmMemoryMetricsV3Exporter extends AbstractLogJvmMemoryMetricsV3Exporter {

    private static final Logger LOGGER = LoggerFactory.getLogger(StdLogJvmMemoryMetricsV3Exporter.class);

    private static final StdJvmMemoryMetricsV3Formatter FORMATTER = new StdJvmMemoryMetricsV3Formatter();

    private final ConcurrentMap<Long, List<JvmMemoryMetricsV3>> metricsMap = new ConcurrentHashMap<>(8);

    @Override
    public void beforeProcess(long processId, long startMillis, long stopMillis) {
        metricsMap.put(processId, new ArrayList<>(8));
    }

    @Override
    public void process(JvmMemoryMetricsV3 metrics, long processId, long startMillis, long stopMillis) {
        final List<JvmMemoryMetricsV3> metricsList = metricsMap.get(processId);
        if (metricsList != null) {
            metricsList.add(metrics);
        } else {
            LOGGER.error("process({}, {}, {}): metricsList is null!", processId, startMillis, stopMillis);
        }
    }

    @Override
    public void afterProcess(long processId, long startMillis, long stopMillis) {
        final List<JvmMemoryMetricsV3> metricsList = metricsMap.remove(processId);
        if (metricsList != null) {
            appender.appendAndFlush(FORMATTER.format(metricsList, startMillis, stopMillis));
        } else {
            LOGGER.error("afterProcess({}, {}, {}): metricsList is null!", processId, startMillis, stopMillis);
        }
    }
}
