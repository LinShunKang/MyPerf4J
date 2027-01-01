package cn.myperf4j.core.recorder.tuner;

import cn.myperf4j.base.MethodTag;
import cn.myperf4j.base.buffer.LongBuf;
import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.base.config.RecorderConfig;
import cn.myperf4j.base.metric.MethodMetrics;
import cn.myperf4j.base.metric.exporter.MethodMetricsExporter;
import cn.myperf4j.core.MethodMetricsCalculator;
import cn.myperf4j.core.MethodTagMaintainer;
import cn.myperf4j.core.recorder.Recorder;
import cn.myperf4j.core.recorder.RecorderMaintainer;
import cn.myperf4j.core.recorder.RecorderSpec;
import cn.myperf4j.core.recorder.Recorders;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReferenceArray;

import static cn.myperf4j.core.MethodTagMaintainer.MAX_METHOD_CNT;
import static cn.myperf4j.core.recorder.tuner.FixedRecorderTuner.FIXED_RECORDER_TUNER;
import static java.util.concurrent.TimeUnit.MILLISECONDS;

/**
 * Created by LinShunkang on 2026/12/28
 */
public class AdaptiveRecorderTunerTest {

    private static final int ARR_MIN_CAP = 64;

    private static final int ARR_DEFAULT_CAP = 1024;

    private static final int ARR_DEFAULT_MAX_CAP = 4096;

    private static final int MAP_MIN_CAP = 128;

    private static final int MAP_DEFAULT_MAX_CAP = 4096;

    @BeforeEach
    public void setUp() {
        configureGlobalRecorder(ARR_DEFAULT_CAP, MAP_MIN_CAP, true);
    }

    @AfterEach
    public void tearDown() {
        configureGlobalRecorder(ARR_DEFAULT_CAP, MAP_MIN_CAP, true);
    }

    @Test
    public void testArrayTypeTransitionsCooldownAndSpecImmutability() {
        configureGlobalRecorder(ARR_DEFAULT_CAP, MAP_MIN_CAP, true);
        final AdaptiveRecorderTuner tuner = new AdaptiveRecorderTuner();
        final int methodId = 1;
        final MethodTag tag = newTag("OrderService", "createOrder");

        Recorder rec = tuner.createRecorder(methodId);
        final RecorderSpecTuner specTuner = tuner.specTuner(methodId);
        final RecorderSpec initSpec = specTuner.targetSpec();
        Assertions.assertEquals(new RecorderSpec(false, ARR_DEFAULT_CAP, MAP_MIN_CAP), initSpec);
        Assertions.assertFalse(initSpec.isFastArray());
        Assertions.assertFalse(rec.isFastArray());
        Assertions.assertEquals("SimpleAtomicIntArray", innerTimingArrayType(rec));

        long now = 1_000_000L;

        // 1. 短暂闲置分片（< 60 片）：保持 SimpleAtomicIntArray 与原容量，targetSpec 引用不变（0 对象分配）
        for (int s = 0; s < 5; s++) {
            now += 1000L;
            tuner.onIdleSlice(rec, now);
            Assertions.assertSame(initSpec, specTuner.targetSpec());
        }

        // 2. 单片高并发脉冲（12000 RPS 后紧跟 1 片空闲）：防抖拦截，不误升 FastAtomicIntArray
        recordUniform(rec, 12_000, 20);
        tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
        now += 1000L;
        rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        Assertions.assertFalse(rec.isFastArray());

        now += 1000L;
        tuner.onIdleSlice(rec, now);
        Assertions.assertFalse(specTuner.targetSpec().isFastArray());

        // 3. 连续 2 个高并发时间片（12000 RPS）：确认升级为 FastAtomicIntArray
        for (int s = 0; s < 2; s++) {
            recordUniform(rec, 12_000, 20);
            tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
            now += 1000L;
            rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        }
        final RecorderSpec fastSpec = specTuner.targetSpec();
        Assertions.assertTrue(fastSpec.isFastArray());
        Assertions.assertTrue(rec.isFastArray());
        Assertions.assertEquals("FastAtomicIntArray", innerTimingArrayType(rec));

        // 4. 迟滞区保持：流量落在 [2500, 10000) 之间（4000 RPS）稳定保持 Fast，targetSpec 零分配复用
        for (int s = 0; s < 10; s++) {
            recordUniform(rec, 4000, 600);
            tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
            now += 1000L;
            rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
            Assertions.assertSame(fastSpec, specTuner.targetSpec());
            Assertions.assertTrue(rec.isFastArray());
        }

        // 5. 低流量降级：降至 1000 RPS（< 2500 RPS），满 60 片但未满 120s 冷却期（此前仅过 10s）仍保持 Fast；
        // 累计走满 120s 冷却期（10s + 110s = 120s）后降回 SimpleAtomicIntArray
        for (int s = 0; s < 109; s++) {
            recordUniform(rec, 1000, 600);
            tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
            now += 1000L;
            rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
            Assertions.assertTrue(rec.isFastArray());
        }
        recordUniform(rec, 1000, 600);
        tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
        now += 1000L;
        rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        Assertions.assertFalse(specTuner.targetSpec().isFastArray());
        Assertions.assertFalse(rec.isFastArray());
        Assertions.assertEquals("SimpleAtomicIntArray", innerTimingArrayType(rec));
    }

    @Test
    public void testOrthogonalSubTunersShortIdleHoldAndLongIdleShrink() {
        final TimingArrayCapTuner timingTuner = new TimingArrayCapTuner(ARR_DEFAULT_CAP);
        final TimingMapCapTuner mapTuner = new TimingMapCapTuner(512);
        final TimingArrayTypeTuner arrayTuner = new TimingArrayTypeTuner(false);
        final MethodTag tag = newTag("OrthogonalService", "exec");
        long now = 1_500_000L;

        // 先触发高并发使 arrayTuner 进入 Fast 模式，同时另外两路处在稳态死区内保持 1024 与 512
        for (int s = 0; s < 2; s++) {
            final MethodMetrics metrics = buildMetrics(tag, 1, now, now + 1000L, 12_000L, 600, 700);
            Assertions.assertEquals(ARR_DEFAULT_CAP, timingTuner.onActive(metrics, now + 1000L));
            Assertions.assertEquals(512, mapTuner.onActive(200, 12_000L, now + 1000L));
            arrayTuner.onActive(12_000, now + 1000L);
            now += 1000L;
        }
        Assertions.assertTrue(arrayTuner.isFastArray());

        // 短暂空闲 59 片（每片 2s，未满 60 片阈值）：三路均保持原规格不发生抖动
        for (int s = 0; s < 59; s++) {
            now += 2000L;
            Assertions.assertEquals(ARR_DEFAULT_CAP, timingTuner.onIdle(now));
            Assertions.assertEquals(512, mapTuner.onIdle(now));
            Assertions.assertTrue(arrayTuner.onIdle(now));
        }

        // 第 60 个连续空闲片（且累计 120s 满足全部冷却条件）：三路同步一步收缩至最小冷态规格（Simple, 64, 128）
        now += 2000L;
        Assertions.assertEquals(ARR_MIN_CAP, timingTuner.onIdle(now));
        Assertions.assertEquals(MAP_MIN_CAP, mapTuner.onIdle(now));
        Assertions.assertFalse(arrayTuner.onIdle(now));

        // 后续长期空闲保持最小容量不变
        for (int s = 0; s < 20; s++) {
            now += 2000L;
            Assertions.assertEquals(ARR_MIN_CAP, timingTuner.onIdle(now));
            Assertions.assertEquals(MAP_MIN_CAP, mapTuner.onIdle(now));
            Assertions.assertFalse(arrayTuner.onIdle(now));
        }
    }

    @Test
    public void testOneStepShrinkCrossWindowPeakPreservationAndSlowExpand() {
        configureGlobalRecorder(ARR_DEFAULT_CAP, MAP_MIN_CAP, true);
        final AdaptiveRecorderTuner tuner = new AdaptiveRecorderTuner();

        // 1. 高并发低延迟方法（12000 RPS, 耗时 1~12 ms）：
        // TimingArrayTypeTuner 升级与 TimingArrayCapTuner 缩容正交，满 30 个窗口即从 1024 一步缩至 64 档
        final int fastMethodId = 2;
        final MethodTag fastTag = newTag("CacheService", "get");
        Recorder fastRec = tuner.createRecorder(fastMethodId);
        long now = 2_000_000L;

        for (int s = 0; s < 2; s++) {
            recordUniform(fastRec, 12_000, 12);
            tuner.onActiveSlice(fastRec,
                    MethodMetricsCalculator.calMetrics(fastRec, fastTag, now, now + 1000L), now + 1000L);
            now += 1000L;
            fastRec = reconcileSingle(fastRec, tuner.getTargetSpec(fastMethodId));
        }
        Assertions.assertTrue(tuner.getTargetSpec(fastMethodId).isFastArray());
        Assertions.assertTrue(fastRec.isFastArray());
        Assertions.assertEquals(ARR_DEFAULT_CAP, fastRec.timingArrayCap());

        int shrinkReplacements = 0;
        for (int s = 0; s < 28; s++) {
            recordUniform(fastRec, 12_000, 12);
            tuner.onActiveSlice(fastRec,
                    MethodMetricsCalculator.calMetrics(fastRec, fastTag, now, now + 1000L), now + 1000L);
            now += 1000L;
            final RecorderSpec target = tuner.getTargetSpec(fastMethodId);
            if (!target.matches(fastRec)) {
                fastRec = new Recorder(fastMethodId, target);
                shrinkReplacements++;
            } else {
                fastRec.resetRecord();
            }
        }
        Assertions.assertEquals(1, shrinkReplacements);
        Assertions.assertEquals(ARR_MIN_CAP, fastRec.timingArrayCap());
        Assertions.assertEquals(MAP_MIN_CAP, fastRec.timingMapCap());
        Assertions.assertTrue(fastRec.isFastArray());

        // 2. 跨窗口全局峰值保留验证：前 29 个窗口耗时 280ms（目标档位 512），第 30 个窗口仅 10ms（单窗口目标 64），
        // 缩容必须依据全部 30 个窗口的全局峰值 280ms 精确落入 512 档，而非跨档错缩至 64；TimingMapCapTuner 同理
        final int peakMethodId = 3;
        final MethodTag peakTag = newTag("SearchService", "search");
        Recorder peakRec = tuner.createRecorder(peakMethodId);
        for (int s = 0; s < 29; s++) {
            recordFixed(peakRec, 100, 280);
            tuner.onActiveSlice(peakRec,
                    MethodMetricsCalculator.calMetrics(peakRec, peakTag, now, now + 1000L), now + 1000L);
            now += 1000L;
            peakRec = reconcileSingle(peakRec, tuner.getTargetSpec(peakMethodId));
        }
        Assertions.assertEquals(ARR_DEFAULT_CAP, peakRec.timingArrayCap());

        recordFixed(peakRec, 100, 10);
        tuner.onActiveSlice(peakRec,
                MethodMetricsCalculator.calMetrics(peakRec, peakTag, now, now + 1000L), now + 1000L);
        now += 1000L;
        peakRec = reconcileSingle(peakRec, tuner.getTargetSpec(peakMethodId));
        Assertions.assertEquals(512, peakRec.timingArrayCap());

        final TimingMapCapTuner mapPeakTuner = new TimingMapCapTuner(512);
        for (int s = 0; s < 29; s++) {
            now += 1000L;
            Assertions.assertEquals(512, mapPeakTuner.onActive(100, 100L, now));
        }
        now += 1000L;
        Assertions.assertEquals(256, mapPeakTuner.onActive(0, 100L, now));

        // 3. 低频慢方法（耗时 1500 ms）：稀疏分片（5 次 < MIN_EXPAND_SAMPLES=8）过滤不计连击；
        // 连续 2 个有效分片（30 RPS）即从 1024 扩容至 2048，且保持 SimpleAtomicIntArray
        final int slowMethodId = 4;
        final MethodTag slowTag = newTag("ReportService", "generateReport");
        Recorder slowRec = tuner.createRecorder(slowMethodId);

        recordFixed(slowRec, 5, 1500);
        tuner.onActiveSlice(slowRec,
                MethodMetricsCalculator.calMetrics(slowRec, slowTag, now, now + 1000L), now + 1000L);
        now += 1000L;
        slowRec = reconcileSingle(slowRec, tuner.getTargetSpec(slowMethodId));
        recordFixed(slowRec, 30, 1500);
        tuner.onActiveSlice(slowRec,
                MethodMetricsCalculator.calMetrics(slowRec, slowTag, now, now + 1000L), now + 1000L);
        now += 1000L;
        slowRec = reconcileSingle(slowRec, tuner.getTargetSpec(slowMethodId));
        Assertions.assertEquals(ARR_DEFAULT_CAP, slowRec.timingArrayCap());

        recordFixed(slowRec, 30, 1500);
        tuner.onActiveSlice(slowRec,
                MethodMetricsCalculator.calMetrics(slowRec, slowTag, now, now + 1000L), now + 1000L);
        now += 1000L;
        slowRec = reconcileSingle(slowRec, tuner.getTargetSpec(slowMethodId));
        Assertions.assertFalse(tuner.getTargetSpec(slowMethodId).isFastArray());
        Assertions.assertFalse(slowRec.isFastArray());
        Assertions.assertEquals(2048, slowRec.timingArrayCap());
    }

    @Test
    public void testFixedRecorderTunerAndCustomLargeCeilingPreservation() throws Exception {
        // 1. FixedRecorderTuner 契约验证：adaptiveEnable = false 时注入单例，支持 methodTagId=0 且锁定固定规格
        final RecorderMaintainer fixedMaintainer = newIsolatedMaintainer();
        final MethodMetricsExporter noopExporter = newNoopExporter();
        try {
            final RecorderConfig fixedConf = configureGlobalRecorder(1500, 48, false);
            fixedMaintainer.initial(noopExporter, fixedConf);
            Assertions.assertSame(FIXED_RECORDER_TUNER, fixedMaintainer.getRecorderTuner());

            fixedMaintainer.addRecorder(0);
            final Recorder rawRec0 = fixedMaintainer.getRecorder(0);
            Assertions.assertEquals(1500, rawRec0.timingArrayCap());
            Assertions.assertEquals(64, rawRec0.timingMapCap());

            configureGlobalRecorder(8000, 8192, false);
            fixedMaintainer.addRecorder(11);
            final Recorder rawRec11 = fixedMaintainer.getRecorder(11);
            Assertions.assertEquals(8000, rawRec11.timingArrayCap());
            Assertions.assertEquals(8192, rawRec11.timingMapCap());

            final Recorders fixedBuf = new Recorders(new AtomicReferenceArray<>(4));
            final Recorder dirtyRec = new Recorder(10, 128, 32);
            dirtyRec.recordTime(0L, 5_000_000L);
            fixedBuf.setRecorder(0, dirtyRec);
            fixedBuf.setNeedsReset(true);
            fixedBuf.setWriting(true);
            FIXED_RECORDER_TUNER.reconcileOrReset(fixedBuf);
            Assertions.assertTrue(dirtyRec.hasRecord());

            fixedBuf.setWriting(false);
            FIXED_RECORDER_TUNER.reconcileOrReset(fixedBuf);
            Assertions.assertFalse(dirtyRec.hasRecord());
        } finally {
            shutdownMaintainer(fixedMaintainer);
        }

        // 2. TimingArrayCapTuner 与 TimingMapCapTuner 为超出默认上限（8000 > 4096, 8192 > 4096）的配置保留专属上限
        configureGlobalRecorder(8000, 8192, true);
        final AdaptiveRecorderTuner tuner = new AdaptiveRecorderTuner();
        final int customId = 12;
        final MethodTag tag = newTag("HeavyBatchService", "exportAll");
        Recorder rec = tuner.createRecorder(customId);
        Assertions.assertEquals(8000, rec.timingArrayCap());
        Assertions.assertEquals(8192, rec.timingMapCap());

        long now = 30_000_000L;
        for (int s = 0; s < 30; s++) {
            recordFixed(rec, 100, 15);
            tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
            now += 1000L;
            rec = reconcileSingle(rec, tuner.getTargetSpec(customId));
        }
        Assertions.assertEquals(ARR_MIN_CAP, rec.timingArrayCap());
        Assertions.assertEquals(MAP_MIN_CAP, rec.timingMapCap());

        for (int s = 0; s < 2; s++) {
            recordFixed(rec, 100, 5500);
            for (int d = 0; d < 5000; d++) {
                rec.recordTime(0L, (8100L + d) * 1_000_000L);
            }
            tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
            now += 1000L;
            rec = reconcileSingle(rec, tuner.getTargetSpec(customId));
        }
        Assertions.assertEquals(8000, rec.timingArrayCap());
        Assertions.assertEquals(8192, rec.timingMapCap());
    }

    @Test
    public void testIllegalArgumentsClampingAndLazySpecTunerInitialization() {
        final AdaptiveRecorderTuner tuner = new AdaptiveRecorderTuner();
        final MethodTag tag = newTag("ValidationService", "check");
        final Recorder validFastRec = new Recorder(20, 512, 256, true);
        final MethodMetrics validMetrics = MethodMetrics.getInstance(tag, 20, 1000L, 2000L);
        validMetrics.setTotalCount(100L);

        // 小于 MIN_CAPACITY(64 / 128) 的全局初始配置在 createRecorder 时自动对齐至各自下限
        configureGlobalRecorder(16, 32, true);
        final Recorder clampedInitRec = tuner.createRecorder(0);
        Assertions.assertEquals(ARR_MIN_CAP, clampedInitRec.timingArrayCap());
        Assertions.assertEquals(MAP_MIN_CAP, clampedInitRec.timingMapCap());

        Assertions.assertThrows(IllegalArgumentException.class, () -> tuner.createRecorder(-1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> tuner.createRecorder(MAX_METHOD_CNT));

        Assertions.assertThrows(IllegalArgumentException.class, () -> FIXED_RECORDER_TUNER.createRecorder(-1));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> FIXED_RECORDER_TUNER.createRecorder(MAX_METHOD_CNT));

        Assertions.assertThrows(IllegalArgumentException.class,
                () -> tuner.onActiveSlice(null, validMetrics, 2000L));
        Assertions.assertThrows(IllegalArgumentException.class, () -> tuner.onActiveSlice(validFastRec, null, 2000L));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> tuner.onActiveSlice(validFastRec, validMetrics, 0L));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> tuner.onActiveSlice(validFastRec, validMetrics, -100L));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> tuner.onActiveSlice(new Recorder(-1, 128, 128), validMetrics, 2000L));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> tuner.onActiveSlice(new Recorder(MAX_METHOD_CNT, 128, 128), validMetrics, 2000L));

        Assertions.assertThrows(IllegalArgumentException.class, () -> tuner.onIdleSlice(null, 2000L));
        Assertions.assertThrows(IllegalArgumentException.class, () -> tuner.onIdleSlice(validFastRec, 0L));
        Assertions.assertThrows(IllegalArgumentException.class, () -> tuner.onIdleSlice(validFastRec, -100L));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> tuner.onIdleSlice(new Recorder(-1, 128, 128), 2000L));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> tuner.onIdleSlice(new Recorder(MAX_METHOD_CNT, 128, 128), 2000L));
        Assertions.assertThrows(IllegalArgumentException.class, () -> tuner.specTuner(-1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> tuner.specTuner(MAX_METHOD_CNT));

        // 未通过 createRecorder 预先注册但携带 fastArray=true 的 Recorder，首次触发时按自身真实规格懒加载
        Assertions.assertNull(tuner.specTuner(20));
        tuner.onIdleSlice(validFastRec, 2000L);
        Assertions.assertNotNull(tuner.specTuner(20));
        Assertions.assertEquals(new RecorderSpec(true, 512, 256), tuner.getTargetSpec(20));
    }

    @Test
    public void testExtremeSingleOutlierSpikeSuppressionIncludingSubMillisecond() {
        configureGlobalRecorder(ARR_DEFAULT_CAP, MAP_MIN_CAP, true);
        final AdaptiveRecorderTuner tuner = new AdaptiveRecorderTuner();
        final MethodTag tag = newTag("RpcService", "call");
        long now = 3_000_000L;

        // 1. 亚毫秒方法（999 次 0.2ms -> TP99 = 0ms）遭遇 1 次 3800ms GC 毛刺：同样命中毛刺抑制，不被撑到 4096
        final int subMsId = 5;
        Recorder subMsRec = tuner.createRecorder(subMsId);
        for (int s = 0; s < 3; s++) {
            for (int i = 0; i < 999; i++) {
                subMsRec.recordTime(0L, 200_000L);
            }
            subMsRec.recordTime(0L, 3800L * 1_000_000L);
            tuner.onActiveSlice(subMsRec,
                    MethodMetricsCalculator.calMetrics(subMsRec, tag, now, now + 1000L), now + 1000L);
            now += 1000L;
            subMsRec = reconcileSingle(subMsRec, tuner.getTargetSpec(subMsId));
        }
        Assertions.assertTrue(subMsRec.timingArrayCap() <= 2048);

        // 2. 常规快方法（999 次 8ms -> TP99 = 8ms）遭遇 1 次 3800ms GC 毛刺：被钳制在 <= 2048
        final int fastId = 6;
        Recorder fastRec = tuner.createRecorder(fastId);
        for (int s = 0; s < 3; s++) {
            recordFixed(fastRec, 999, 8);
            fastRec.recordTime(0L, 3800L * 1_000_000L);
            tuner.onActiveSlice(fastRec,
                    MethodMetricsCalculator.calMetrics(fastRec, tag, now, now + 1000L), now + 1000L);
            now += 1000L;
            fastRec = reconcileSingle(fastRec, tuner.getTargetSpec(fastId));
        }
        Assertions.assertTrue(fastRec.timingArrayCap() <= 2048);

        // 3. 对照组：真实慢接口（TP99 = 1600 ms, TP999 = 3600 ms），正常扩容至 4096
        final int trueSlowId = 7;
        Recorder trueSlowRec = tuner.createRecorder(trueSlowId);
        for (int s = 0; s < 2; s++) {
            recordFixed(trueSlowRec, 95, 1600);
            recordFixed(trueSlowRec, 5, 3600);
            tuner.onActiveSlice(trueSlowRec,
                    MethodMetricsCalculator.calMetrics(trueSlowRec, tag, now, now + 1000L), now + 1000L);
            now += 1000L;
            trueSlowRec = reconcileSingle(trueSlowRec, tuner.getTargetSpec(trueSlowId));
        }
        Assertions.assertEquals(ARR_DEFAULT_MAX_CAP, trueSlowRec.timingArrayCap());
    }

    @Test
    public void testExtremeOutThresholdBurstZeroRebuildDeadbandAndRecovery() {
        configureGlobalRecorder(128, MAP_MIN_CAP, true);
        final AdaptiveRecorderTuner tuner = new AdaptiveRecorderTuner();
        final int methodId = 8;
        final MethodTag tag = newTag("GatewayService", "proxy");
        Recorder rec = tuner.createRecorder(methodId);
        final Recorder backupRec = tuner.createRecorder(methodId);
        long now = 4_000_000L;

        // 1. 单时间片涌入 200 个离散超阈值桶（>= 128 * 0.75，耗时均 >= 5000ms 确保始终路由至 timingMap）：
        // 当前槽热路径已自扩容至 512，与 targetSpec(512) 一致，原地 reset 复用同一实例；备份槽(128)则判定不匹配以升级至 512
        final Recorder beforeBurst = rec;
        recordFixed(rec, 200, 10);
        for (int d = 0; d < 200; d++) {
            rec.recordTime(0L, (5000L + d) * 1_000_000L);
        }
        Assertions.assertEquals(512, rec.timingMapCap());
        tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
        now += 1000L;
        final RecorderSpec spec512 = tuner.getTargetSpec(methodId);
        Assertions.assertEquals(512, spec512.timingMapCap());
        Assertions.assertTrue(spec512.matches(rec));
        Assertions.assertFalse(spec512.matches(backupRec));
        rec = reconcileSingle(rec, spec512);
        Assertions.assertSame(beforeBurst, rec);
        Assertions.assertEquals(512, rec.timingMapCap());
        Assertions.assertEquals(128, rec.timingArrayCap());

        // 2. 超上限极端雪崩（6500 个不同毫秒桶）：热路径自扩至 16384，targetSpec 封顶在 DEFAULT_MAX_CAPACITY = 4096 并触发回收
        recordFixed(rec, 200, 10);
        for (int d = 0; d < 6500; d++) {
            rec.recordTime(0L, (5000L + d) * 1_000_000L);
        }
        Assertions.assertEquals(16384, rec.timingMapCap());
        tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
        now += 1000L;
        Assertions.assertEquals(MAP_DEFAULT_MAX_CAP, tuner.getTargetSpec(methodId).timingMapCap());
        Assertions.assertFalse(tuner.getTargetSpec(methodId).matches(rec));
        rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        Assertions.assertEquals(MAP_DEFAULT_MAX_CAP, rec.timingMapCap());

        // 3. 稳态死区防抖验证：跨过 120s 冷却期后先攒 29 个低负载窗口，第 30 片落入 (25%, 75%) 死区（1500 桶）应立即重置缩容连击
        now += 121_000L;
        for (int s = 0; s < 29; s++) {
            recordFixed(rec, 100, 10);
            tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
            now += 1000L;
            rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        }
        Assertions.assertEquals(MAP_DEFAULT_MAX_CAP, rec.timingMapCap());

        recordFixed(rec, 100, 10);
        for (int d = 0; d < 1500; d++) {
            rec.recordTime(0L, (5000L + d) * 1_000_000L);
        }
        tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
        now += 1000L;
        rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        Assertions.assertEquals(MAP_DEFAULT_MAX_CAP, rec.timingMapCap());

        // 死区重置后仅来 1 个低负载窗口不会缩容，需重新走满 30 个连续低负载窗口后一步回缩至 MIN_CAPACITY = 128
        recordFixed(rec, 100, 10);
        tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
        now += 1000L;
        rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        Assertions.assertEquals(MAP_DEFAULT_MAX_CAP, rec.timingMapCap());

        for (int s = 0; s < 29; s++) {
            recordFixed(rec, 100, 10);
            tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
            now += 1000L;
            rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        }
        Assertions.assertEquals(MAP_MIN_CAP, rec.timingMapCap());
    }

    @Test
    public void testScheduledBatchJobLongIdleFullReclaimAndNextRunReExpand() {
        configureGlobalRecorder(8000, 8192, true);
        final AdaptiveRecorderTuner tuner = new AdaptiveRecorderTuner();
        final int methodId = 9;
        final MethodTag tag = newTag("BatchJobService", "runJob");
        Recorder rec = tuner.createRecorder(methodId);
        final RecorderSpecTuner specTuner = tuner.specTuner(methodId);
        long now = 5_000_000L;

        // 1. 凌晨定时任务执行：升级为 FastAtomicIntArray 且占满自定义大容量 (8000, 8192)
        for (int s = 0; s < 2; s++) {
            recordFixed(rec, 10_000, 5500);
            for (int d = 0; d < 5000; d++) {
                rec.recordTime(0L, (8100L + d) * 1_000_000L);
            }
            tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
            now += 1000L;
            rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        }
        Assertions.assertTrue(rec.isFastArray());
        Assertions.assertEquals(8000, rec.timingArrayCap());
        Assertions.assertEquals(8192, rec.timingMapCap());

        // 2. 定时任务结束进入全天闲置：经过 65 个 2s 空闲片（>= 120s 冷却且 >= 60 片），三路全部收敛至 (Simple, 64, 128)
        for (int s = 0; s < 65; s++) {
            now += 2000L;
            tuner.onIdleSlice(rec, now);
            rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        }
        final RecorderSpec coldSpec = specTuner.targetSpec();
        Assertions.assertFalse(rec.isFastArray());
        Assertions.assertEquals(ARR_MIN_CAP, rec.timingArrayCap());
        Assertions.assertEquals(MAP_MIN_CAP, rec.timingMapCap());

        // 持续闲置期间 targetSpec 引用恒定，0 对象分配
        now += 2000L;
        tuner.onIdleSlice(rec, now);
        Assertions.assertSame(coldSpec, specTuner.targetSpec());

        // 3. 次日凌晨定时任务再次启动：重新无缝扩回自定义上限 (Fast, 8000, 8192)
        for (int s = 0; s < 2; s++) {
            recordFixed(rec, 10_000, 5500);
            for (int d = 0; d < 5000; d++) {
                rec.recordTime(0L, (8100L + d) * 1_000_000L);
            }
            tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
            now += 1000L;
            rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        }
        Assertions.assertTrue(rec.isFastArray());
        Assertions.assertEquals(8000, rec.timingArrayCap());
        Assertions.assertEquals(8192, rec.timingMapCap());
    }

    @Test
    public void testExtremeBoundaryJitterZeroOscillation() {
        configureGlobalRecorder(256, MAP_MIN_CAP, true);
        final AdaptiveRecorderTuner tuner = new AdaptiveRecorderTuner();
        final int methodId = 10;
        final MethodTag tag = newTag("JitterService", "query");
        Recorder rec = tuner.createRecorder(methodId);
        long now = 6_000_000L;
        int replacements = 0;

        // 耗时在 72 ms（<= 128 * 0.6 = 76.8）与 132 ms 之间交替波动 200 个窗口，跨窗口峰值 + 40% 死区保证 0 次乒乓切换
        for (int s = 0; s < 200; s++) {
            recordFixed(rec, 200, (s & 1) == 0 ? 72 : 132);
            tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 2000L);
            now += 2000L;
            final RecorderSpec target = tuner.getTargetSpec(methodId);
            if (!target.matches(rec)) {
                rec = new Recorder(methodId, target);
                replacements++;
            } else {
                rec.resetRecord();
            }
        }
        Assertions.assertEquals(0, replacements);
        Assertions.assertEquals(256, rec.timingArrayCap());
    }

    @Test
    public void testExtremeClockRollbackAcrossAllSubTunersAndNumericSaturation() {
        configureGlobalRecorder(512, MAP_MIN_CAP, true);
        final AdaptiveRecorderTuner tuner = new AdaptiveRecorderTuner();
        final int methodId = 13;
        final MethodTag tag = newTag("ClockService", "tick");
        Recorder rec = tuner.createRecorder(methodId);
        final RecorderSpecTuner specTuner = tuner.specTuner(methodId);
        long now = 10_000_000L;

        // 1. MethodMetrics.getRPS 超大流量饱和保护，以及 Recorder#recordTime 逆序/超大纳秒差饱和保护
        final MethodMetrics extremeMm = MethodMetrics.getInstance(tag, methodId, 1000L, 2000L);
        extremeMm.setTotalCount(5_000_000_000L);
        Assertions.assertEquals(Integer.MAX_VALUE, extremeMm.getRPS());

        rec.recordTime(5000L, 1000L);
        Assertions.assertFalse(rec.hasRecord());

        final Recorder saturatedRec = new Recorder(methodId, 128, 32);
        saturatedRec.recordTime(0L, Long.MAX_VALUE);
        Assertions.assertTrue(saturatedRec.hasRecord());
        Assertions.assertEquals(1, saturatedRec.timingMapSize());
        try (LongBuf buf = new LongBuf(saturatedRec.estimateDiffCount())) {
            Assertions.assertEquals(1L, saturatedRec.fillSortedRecords(buf));
        }

        // 2. 同时触发三路升级/扩容：FastAtomicIntArray + timingArrayCap=4096 + timingMapCap=512
        for (int s = 0; s < 2; s++) {
            recordFixed(rec, 12_000, 1500);
            for (int d = 0; d < 200; d++) {
                rec.recordTime(0L, (5000L + d) * 1_000_000L);
            }
            tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
            now += 1000L;
            rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        }
        Assertions.assertTrue(rec.isFastArray());
        Assertions.assertEquals(ARR_DEFAULT_MAX_CAP, rec.timingArrayCap());
        Assertions.assertEquals(512, rec.timingMapCap());

        // 3. 活跃流量下遭遇 NTP 时钟大幅回拨 600 秒：三路各自自愈重锚，65 个 2s 低流量低延迟片后全部降级/缩容
        now -= 600_000L;
        for (int s = 0; s < 65; s++) {
            recordFixed(rec, 2000, 10);
            tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 2000L), now + 2000L);
            now += 2000L;
            rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        }
        Assertions.assertFalse(specTuner.targetSpec().isFastArray());
        Assertions.assertFalse(rec.isFastArray());
        Assertions.assertEquals(ARR_MIN_CAP, rec.timingArrayCap());
        Assertions.assertEquals(MAP_MIN_CAP, rec.timingMapCap());

        // 4. 空闲流量下再次遭遇 NTP 时钟回拨 600 秒：onIdle 同样自愈重锚并如期回收至 (Simple, 64, 128)
        for (int s = 0; s < 2; s++) {
            recordFixed(rec, 12_000, 1500);
            for (int d = 0; d < 200; d++) {
                rec.recordTime(0L, (5000L + d) * 1_000_000L);
            }
            tuner.onActiveSlice(rec, MethodMetricsCalculator.calMetrics(rec, tag, now, now + 1000L), now + 1000L);
            now += 1000L;
            rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        }
        Assertions.assertTrue(rec.isFastArray());
        Assertions.assertEquals(ARR_DEFAULT_MAX_CAP, rec.timingArrayCap());
        Assertions.assertEquals(512, rec.timingMapCap());

        now -= 600_000L;
        for (int s = 0; s < 65; s++) {
            now += 2000L;
            tuner.onIdleSlice(rec, now);
            rec = reconcileSingle(rec, tuner.getTargetSpec(methodId));
        }
        Assertions.assertFalse(rec.isFastArray());
        Assertions.assertEquals(ARR_MIN_CAP, rec.timingArrayCap());
        Assertions.assertEquals(MAP_MIN_CAP, rec.timingMapCap());
    }

    @Test
    public void testEndToEndMaintainerConcurrentRotationZeroLossAndOverrunSafety() throws Exception {
        final MethodTagMaintainer tagMaintainer = MethodTagMaintainer.getInstance();
        final int methodId = tagMaintainer.addMethodTag(newTag("ConcurrentApi", "invoke"));
        Assertions.assertTrue(methodId >= 0);

        final AtomicLong exportedTotalCount = new AtomicLong();
        final CountDownLatch exportLatch = new CountDownLatch(3);
        final MethodMetricsExporter exporter = new MethodMetricsExporter() {
            @Override
            public void beforeProcess(long processId, long startMillis, long stopMillis) {
            }

            @Override
            public void process(MethodMetrics metrics, long processId, long startMillis, long stopMillis) {
                if (metrics.getMethodTagId() == methodId && metrics.getTotalCount() > 0) {
                    exportedTotalCount.addAndGet(metrics.getTotalCount());
                }
            }

            @Override
            public void afterProcess(long processId, long startMillis, long stopMillis) {
                exportLatch.countDown();
            }
        };

        final int threads = 8;
        final int callsPerThreadPerSlice = 1500;
        final ExecutorService writerPool = Executors.newFixedThreadPool(threads);
        final RecorderMaintainer maintainer = newIsolatedMaintainer();
        final RecorderMaintainer fixedMaintainer = newIsolatedMaintainer();
        try {
            final RecorderConfig adaptiveConf = configureGlobalRecorder(ARR_DEFAULT_CAP, MAP_MIN_CAP, true);
            maintainer.initial(exporter, adaptiveConf);
            Assertions.assertInstanceOf(AdaptiveRecorderTuner.class, maintainer.getRecorderTuner());
            maintainer.addRecorder(methodId);

            for (Recorders buf : extractBuffers(maintainer)) {
                Assertions.assertFalse(buf.getRecorder(methodId).isFastArray());
                Assertions.assertEquals(ARR_DEFAULT_CAP, buf.getRecorder(methodId).timingArrayCap());
                Assertions.assertEquals(MAP_MIN_CAP, buf.getRecorder(methodId).timingMapCap());
            }

            long writtenTotal = 0L;
            long sliceStart = 20_000_000L;
            for (int slice = 0; slice < 3; slice++) {
                final CountDownLatch startGate = new CountDownLatch(1);
                final List<Future<Void>> futures = new ArrayList<>(threads);
                for (int t = 0; t < threads; t++) {
                    futures.add(writerPool.submit(new Callable<Void>() {
                        @Override
                        public Void call() throws Exception {
                            startGate.await();
                            for (int i = 0; i < callsPerThreadPerSlice; i++) {
                                maintainer.getRecorder(methodId).recordTime(0L, ((i & 7) + 1L) * 1_000_000L);
                            }
                            return null;
                        }
                    }));
                }
                startGate.countDown();
                for (int i = 0; i < futures.size(); i++) {
                    futures.get(i).get();
                }
                writtenTotal += (long) threads * callsPerThreadPerSlice;

                maintainer.run(sliceStart, 1000L);
                sliceStart += 1000L;
                Thread.sleep(60L);
            }

            Assertions.assertTrue(exportLatch.await(3000L, MILLISECONDS));
            Assertions.assertEquals(writtenTotal, exportedTotalCount.get());
            final AdaptiveRecorderTuner activeTuner = (AdaptiveRecorderTuner) maintainer.getRecorderTuner();
            Assertions.assertTrue(activeTuner.getTargetSpec(methodId).isFastArray());
            for (Recorders buf : extractBuffers(maintainer)) {
                final Recorder rec = buf.getRecorder(methodId);
                Assertions.assertTrue(rec.isFastArray());
                Assertions.assertEquals("FastAtomicIntArray", innerTimingArrayType(rec));
            }

            // 验证 Overrun 写冲突保护：writing=true 时严禁替换正在写入的实例
            final Recorders activeBuf = new Recorders(new AtomicReferenceArray<>(16));
            final Recorder activeRec = new Recorder(methodId, ARR_DEFAULT_CAP, MAP_MIN_CAP, false);
            activeBuf.setRecorder(0, activeRec);
            activeBuf.setNeedsReset(true);
            activeBuf.setWriting(true);
            maintainer.getRecorderTuner().reconcileOrReset(activeBuf);
            Assertions.assertSame(activeRec, activeBuf.getRecorder(0));
            Assertions.assertTrue(activeBuf.isNeedsReset());

            // 验证 adaptiveEnable=false 时使用 FixedRecorderTuner 完全锁定不升降级
            final RecorderConfig fixedConf = configureGlobalRecorder(ARR_DEFAULT_CAP, MAP_MIN_CAP, false);
            fixedMaintainer.initial(exporter, fixedConf);
            Assertions.assertSame(FIXED_RECORDER_TUNER, fixedMaintainer.getRecorderTuner());
            fixedMaintainer.addRecorder(methodId);
            for (int slice = 0; slice < 3; slice++) {
                recordUniform(fixedMaintainer.getRecorder(methodId), 12_000, 10);
                fixedMaintainer.run(sliceStart, 1000L);
                sliceStart += 1000L;
                Thread.sleep(40L);
            }
            for (Recorders buf : extractBuffers(fixedMaintainer)) {
                Assertions.assertFalse(buf.getRecorder(methodId).isFastArray());
            }
        } finally {
            writerPool.shutdownNow();
            shutdownMaintainer(maintainer);
            shutdownMaintainer(fixedMaintainer);
        }
    }

    private static RecorderConfig configureGlobalRecorder(int timingArrSize,
                                                          int timingMapSize,
                                                          boolean adaptiveEnable) {
        final RecorderConfig conf = new RecorderConfig();
        conf.backupCount(1);
        conf.timingArrSize(timingArrSize);
        conf.timingMapSize(timingMapSize);
        conf.adaptiveEnable(adaptiveEnable);
        ProfilingConfig.recorderConfig(conf);
        return conf;
    }

    private static MethodMetricsExporter newNoopExporter() {
        return new MethodMetricsExporter() {
            @Override
            public void beforeProcess(long processId, long startMillis, long stopMillis) {
            }

            @Override
            public void process(MethodMetrics metrics, long processId, long startMillis, long stopMillis) {
            }

            @Override
            public void afterProcess(long processId, long startMillis, long stopMillis) {
            }
        };
    }

    private static MethodMetrics buildMetrics(MethodTag tag,
                                              int methodId,
                                              long startMillis,
                                              long stopMillis,
                                              long totalCount,
                                              int tp99,
                                              int tp999) {
        final MethodMetrics mm = MethodMetrics.getInstance(tag, methodId, startMillis, stopMillis);
        mm.setTotalCount(totalCount);
        final int[] tpArr = mm.getTpArr();
        tpArr[3] = tp99;
        tpArr[4] = tp999;
        return mm;
    }

    private static RecorderMaintainer newIsolatedMaintainer() throws Exception {
        final Constructor<RecorderMaintainer> ctor = RecorderMaintainer.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        return ctor.newInstance();
    }

    @SuppressWarnings("unchecked")
    private static List<Recorders> extractBuffers(RecorderMaintainer maintainer) throws Exception {
        final Field field = RecorderMaintainer.class.getDeclaredField("recordersList");
        field.setAccessible(true);
        return (List<Recorders>) field.get(maintainer);
    }

    private static void shutdownMaintainer(RecorderMaintainer maintainer) {
        try {
            final Field field = RecorderMaintainer.class.getDeclaredField("backgroundExecutor");
            field.setAccessible(true);
            final ScheduledThreadPoolExecutor executor = (ScheduledThreadPoolExecutor) field.get(maintainer);
            if (executor != null) {
                executor.shutdownNow();
            }
        } catch (Exception ignore) {
            // ignore
        }
    }

    private static MethodTag newTag(String cls, String method) {
        return MethodTag.getGeneralInstance("cn.myperf4j.test." + cls, cls, "Service", method, "()");
    }

    private static Recorder reconcileSingle(Recorder cur, RecorderSpec target) {
        if (!target.matches(cur)) {
            return new Recorder(cur.methodTagId(), target);
        }
        cur.resetRecord();
        return cur;
    }

    private static void recordUniform(Recorder rec, int count, int maxMs) {
        for (int i = 0; i < count; i++) {
            rec.recordTime(0L, ((i % maxMs) + 1L) * 1_000_000L);
        }
    }

    private static void recordFixed(Recorder rec, int count, int ms) {
        final long nanos = ms * 1_000_000L;
        for (int i = 0; i < count; i++) {
            rec.recordTime(0L, nanos);
        }
    }

    private static String innerTimingArrayType(Recorder recorder) {
        try {
            final Field field = Recorder.class.getDeclaredField("timingArr");
            field.setAccessible(true);
            return field.get(recorder).getClass().getSimpleName();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
