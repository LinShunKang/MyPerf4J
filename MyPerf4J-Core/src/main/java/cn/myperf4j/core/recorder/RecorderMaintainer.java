package cn.myperf4j.core.recorder;

import cn.myperf4j.base.MethodTag;
import cn.myperf4j.base.Scheduler;
import cn.myperf4j.base.annotation.VisibleForTesting;
import cn.myperf4j.base.config.RecorderConfig;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.metric.MethodMetrics;
import cn.myperf4j.base.metric.exporter.MethodMetricsExporter;
import cn.myperf4j.base.util.concurrent.ExecutorManager;
import cn.myperf4j.core.MethodTagMaintainer;
import cn.myperf4j.core.recorder.tuner.AdaptiveRecorderTuner;
import cn.myperf4j.core.recorder.tuner.RecorderTuner;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy;
import java.util.concurrent.atomic.AtomicReferenceArray;

import static cn.myperf4j.base.constant.PropertyKeys.Metrics.TIME_SLICE_METHOD;
import static cn.myperf4j.base.constant.PropertyKeys.Recorder.BACKUP_COUNT;
import static cn.myperf4j.base.constant.PropertyValues.Recorder.MAX_BACKUP_RECORDERS_COUNT;
import static cn.myperf4j.base.constant.PropertyValues.Recorder.MIN_BACKUP_RECORDERS_COUNT;
import static cn.myperf4j.base.util.concurrent.ThreadUtils.newThreadFactory;
import static cn.myperf4j.core.MethodMetricsCalculator.calMetrics;
import static cn.myperf4j.core.MethodTagMaintainer.MAX_METHOD_CNT;
import static cn.myperf4j.core.recorder.tuner.FixedRecorderTuner.FIXED_RECORDER_TUNER;
import static java.lang.System.currentTimeMillis;
import static java.util.concurrent.TimeUnit.MILLISECONDS;

/**
 * Created by LinShunkang on 2018/4/25
 */
public final class RecorderMaintainer implements Scheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(RecorderMaintainer.class);

    private static final RecorderMaintainer INSTANCE = new RecorderMaintainer();

    private static final int MAX_DELAY_TASKS = 1024;

    private final ScheduledThreadPoolExecutor backgroundExecutor;

    private final List<Recorders> recordersList;

    private int curIndex;

    private volatile Recorders curRecorders;

    private MethodMetricsExporter metricsExporter;

    private RecorderTuner recorderTuner;

    private volatile boolean initialized;

    private RecorderMaintainer() {
        this.backgroundExecutor = backgroundExecutor();
        this.recordersList = new ArrayList<>(4);
        this.curIndex = 0;
        this.recorderTuner = FIXED_RECORDER_TUNER;
    }

    private ScheduledThreadPoolExecutor backgroundExecutor() {
        final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1,
                newThreadFactory("MyPerf4J-BGExecutor_"),
                new DiscardOldestPolicy());
        ExecutorManager.addExecutorService(executor);
        return executor;
    }

    public synchronized void initial(MethodMetricsExporter metricsExporter, RecorderConfig recorderConf) {
        if (initialized) {
            return;
        }

        this.recordersList.clear();
        this.recordersList.addAll(initRecorders(recorderConf.backupCount()));
        this.curRecorders = this.recordersList.get(curIndex);
        this.curRecorders.setWriting(true);
        this.metricsExporter = metricsExporter;
        this.recorderTuner = recorderConf.adaptiveEnable() ? new AdaptiveRecorderTuner() : FIXED_RECORDER_TUNER;
        this.initialized = true;
    }

    private List<Recorders> initRecorders(int bakRecordersCnt) {
        final int actualCount = correctBackupCnt(bakRecordersCnt) + 1;
        final List<Recorders> result = new ArrayList<>(actualCount);
        for (int i = 0; i < actualCount; ++i) {
            result.add(new Recorders(new AtomicReferenceArray<>(MAX_METHOD_CNT)));
        }
        return result;
    }

    private int correctBackupCnt(int backupCnt) {
        if (backupCnt < MIN_BACKUP_RECORDERS_COUNT) {
            return MIN_BACKUP_RECORDERS_COUNT;
        } else if (backupCnt > MAX_BACKUP_RECORDERS_COUNT) {
            return MAX_BACKUP_RECORDERS_COUNT;
        }
        return backupCnt;
    }

    public void addRecorder(int methodTagId) {
        if (methodTagId < 0) {
            return;
        }

        for (final Recorders recorders : recordersList) {
            recorders.setRecorder(methodTagId, recorderTuner.createRecorder(methodTagId));
        }
    }

    public Recorder getRecorder(int methodTagId) {
        return curRecorders != null ? curRecorders.getRecorder(methodTagId) : null;
    }

    @VisibleForTesting
    public RecorderTuner getRecorderTuner() {
        return recorderTuner;
    }

    @Override
    public void run(long lastTimeSliceStartTime, long millisTimeSlice) {
        try {
            if (!initialized) {
                LOGGER.warn("run({}, {}): is not initialized!", lastTimeSliceStartTime, millisTimeSlice);
                return;
            }

            final Recorders lastRecorders = turnAroundRecorders(lastTimeSliceStartTime, millisTimeSlice);
            final ExportMetricsTask task = new ExportMetricsTask(metricsExporter, lastRecorders, recorderTuner);
            backgroundExecutor.schedule(task, 10, MILLISECONDS);
        } catch (Exception e) {
            LOGGER.error("run({}, {}): has error!", lastTimeSliceStartTime, millisTimeSlice, e);
        } finally {
            tryDiscardDelayTask();
        }
    }

    private Recorders turnAroundRecorders(long lastTimeSliceStartTime, long millisTimeSlice) {
        final Recorders last = this.curRecorders;
        last.setStartTime(lastTimeSliceStartTime);
        last.setStopTime(lastTimeSliceStartTime + millisTimeSlice);
        last.setWriting(false);
        last.setNeedsReset(true);
        this.curRecorders = nextRecorders(lastTimeSliceStartTime, millisTimeSlice);
        return last;
    }

    private Recorders nextRecorders(long lastTimeSliceStartTime, long millisTimeSlice) {
        curIndex = (curIndex + 1) % recordersList.size();
        LOGGER.debug("nextRecorders({}, {}) curIndex={}", lastTimeSliceStartTime, millisTimeSlice, curIndex);

        final Recorders next = recordersList.get(curIndex);
        next.setStartTime(lastTimeSliceStartTime + millisTimeSlice);
        next.setStopTime(lastTimeSliceStartTime + 2 * millisTimeSlice);
        next.setWriting(true);
        next.resetIfNeeded();
        return next;
    }

    private void tryDiscardDelayTask() {
        final BlockingQueue<Runnable> queue = backgroundExecutor.getQueue();
        if (queue.size() >= MAX_DELAY_TASKS) {
            queue.poll();
            LOGGER.warn("tryDiscardDelayTask(): the delay task count reach {}, so discard oldest!", MAX_DELAY_TASKS);
        }
    }

    @Override
    public String name() {
        return "RecorderMaintainer";
    }

    public static RecorderMaintainer getInstance() {
        return INSTANCE;
    }

    private static final class ExportMetricsTask implements Runnable {

        private static final Logger LOGGER = LoggerFactory.getLogger(ExportMetricsTask.class);

        private final MethodTagMaintainer methodTagMaintainer;

        private final MethodMetricsExporter metricsExporter;

        private final Recorders lastRecorders;

        private final RecorderTuner recorderTuner;

        private ExportMetricsTask(MethodMetricsExporter metricsExporter,
                                  Recorders lastRecorders,
                                  RecorderTuner recorderTuner) {
            this.methodTagMaintainer = MethodTagMaintainer.getInstance();
            this.metricsExporter = metricsExporter;
            this.lastRecorders = lastRecorders;
            this.recorderTuner = recorderTuner;
        }

        @Override
        public void run() {
            if (lastRecorders.isWriting()) {
                LOGGER.warn("run() the lastRecorders is writing! Please increase `{}` or `{}`!P1",
                        TIME_SLICE_METHOD, BACKUP_COUNT);
                return;
            }

            final long start = currentTimeMillis();
            final long epochStartMillis = lastRecorders.getStartTime();
            final long epochEndMillis = lastRecorders.getStopTime();
            try {
                metricsExporter.beforeProcess(epochStartMillis, epochStartMillis, epochEndMillis);

                final int actualSize = methodTagMaintainer.getMethodTagCount();
                for (int id = 0; id < actualSize; ++id) {
                    if (lastRecorders.isWriting()) {
                        LOGGER.warn("run() the lastRecorders is writing! Please increase `{}` or `{}`!P2",
                                TIME_SLICE_METHOD, BACKUP_COUNT);
                        break;
                    }

                    final Recorder recorder = lastRecorders.getRecorder(id);
                    if (recorder == null) {
                        continue;
                    } else if (!recorder.hasRecord()) {
                        recorderTuner.onIdleSlice(recorder, epochEndMillis);
                        continue;
                    }

                    final MethodTag methodTag = methodTagMaintainer.getMethodTag(id);
                    final MethodMetrics metrics = calMetrics(recorder, methodTag, epochStartMillis, epochEndMillis);
                    recorderTuner.onActiveSlice(recorder, metrics, epochEndMillis);
                    metricsExporter.process(metrics, epochStartMillis, epochStartMillis, epochEndMillis);
                }
            } catch (Throwable t) {
                LOGGER.error("run(): has error!", t);
            } finally {
                metricsExporter.afterProcess(epochStartMillis, epochStartMillis, epochEndMillis);
                recorderTuner.reconcileOrReset(lastRecorders);
                if (LOGGER.isDebugEnabled()) {
                    LOGGER.debug("run(): finished, cost: {}ms", currentTimeMillis() - start);
                }
            }
        }
    }
}
