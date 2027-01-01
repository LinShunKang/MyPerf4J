package cn.myperf4j.base.metric.exporter.log.standard;

import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.metric.MethodMetrics;
import cn.myperf4j.base.metric.exporter.log.AbstractLogMethodMetricsExporter;
import cn.myperf4j.base.metric.formatter.standard.StdMethodMetricsFormatter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Created by LinShunkang on 2018/7/11
 */
public class StdLogMethodMetricsExporter extends AbstractLogMethodMetricsExporter {

    private static final Logger LOGGER = LoggerFactory.getLogger(StdLogMethodMetricsExporter.class);

    private static final StdMethodMetricsFormatter FORMATTER = new StdMethodMetricsFormatter();

    private final ConcurrentMap<Long, List<MethodMetrics>> metricsMap = new ConcurrentHashMap<>(8);

    @Override
    public void beforeProcess(long processId, long startMillis, long stopMillis) {
        metricsMap.put(processId, new ArrayList<>(64));
    }

    @Override
    public void process(MethodMetrics metrics, long processId, long startMillis, long stopMillis) {
        final List<MethodMetrics> metricsList = metricsMap.get(processId);
        if (metricsList != null) {
            metricsList.add(metrics);
        } else {
            LOGGER.error("process({}, {}, {}): metricsList is null!", processId, startMillis, stopMillis);
        }
    }

    @Override
    public void afterProcess(long processId, long startMillis, long stopMillis) {
        final List<MethodMetrics> metricsList = metricsMap.remove(processId);
        if (metricsList != null) {
            appender.appendAndFlush(FORMATTER.format(metricsList, startMillis, stopMillis));
        } else {
            LOGGER.error("afterProcess({}, {}, {}): metricsList is null!", processId, startMillis, stopMillis);
        }
    }
}
