package cn.myperf4j.base.metric.exporter.http.influxdb;

import cn.myperf4j.base.influxdb.InfluxDbClient;
import cn.myperf4j.base.influxdb.InfluxDbClientFactory;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.metric.MethodMetrics;
import cn.myperf4j.base.metric.exporter.MethodMetricsExporter;
import cn.myperf4j.base.metric.formatter.influxdb.InfluxMethodMetricsFormatter;
import cn.myperf4j.base.util.collections.ListUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Created by LinShunkang on 2020/05/17
 */
public class InfluxHttpMethodMetricsExporter implements MethodMetricsExporter {

    private static final Logger LOGGER = LoggerFactory.getLogger(InfluxHttpMethodMetricsExporter.class);

    private static final int BATCH_SIZE = 256;

    private static final InfluxMethodMetricsFormatter FORMATTER = new InfluxMethodMetricsFormatter();

    private static final InfluxDbClient CLIENT = InfluxDbClientFactory.getClient();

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
        if (metricsList == null) {
            LOGGER.warn("afterProcess({}, {}, {}): metricsList is null!", processId, startMillis, stopMillis);
            return;
        }

        if (metricsList.size() <= BATCH_SIZE) {
            CLIENT.writeMetricsAsync(FORMATTER.format(metricsList, startMillis, stopMillis));
        } else {
            for (List<MethodMetrics> subMetricsList : ListUtils.partition(metricsList, BATCH_SIZE)) {
                CLIENT.writeMetricsAsync(FORMATTER.format(subMetricsList, startMillis, stopMillis));
            }
        }
    }
}
