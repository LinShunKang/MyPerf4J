package cn.myperf4j.core;

import cn.myperf4j.base.MethodTag;
import cn.myperf4j.base.config.MetricsConfig;
import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;

import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;

import static cn.myperf4j.base.util.TypeDescUtils.getMethodParamsDesc;

/**
 * Created by LinShunkang on 2018/5/20
 */
public final class MethodTagMaintainer extends AbstractMethodTagMaintainer {

    private static final Logger LOGGER = LoggerFactory.getLogger(MethodTagMaintainer.class);

    public static final int MAX_METHOD_CNT = 1024 * 32;

    private static final int MAX_PROBES = 4;

    private static final int METHOD_CACHE_SIZE = 8192;

    private static final int METHOD_CACHE_MASK = METHOD_CACHE_SIZE - 1;

    private static final MethodTagMaintainer instance = new MethodTagMaintainer();

    private static final MetricsConfig metricsConfig = ProfilingConfig.metricsConfig();

    private final AtomicInteger index = new AtomicInteger(0);

    private final AtomicReferenceArray<MethodTag> methodTagArr = new AtomicReferenceArray<>(MAX_METHOD_CNT);

    //为了解决 JDK21 及其之前的版本中 Method#hashCode() 每次调用都需要重新计算哈希值的问题而引入
    private final AtomicReferenceArray<MethodIdSlot> methodIdL1Cache = new AtomicReferenceArray<>(METHOD_CACHE_SIZE);

    private final ConcurrentHashMap<Method, Integer> methodIdL2Cache = new ConcurrentHashMap<>(4096);

    public static MethodTagMaintainer getInstance() {
        return instance;
    }

    private MethodTagMaintainer() {
        //empty
    }

    @Override
    public int addMethodTag(MethodTag methodTag) {
        final int methodId = index.getAndIncrement();
        if (methodId >= MAX_METHOD_CNT) {
            LOGGER.warn("addMethodTag({}): methodId[{}] >= MAX_NUM[{}], ignored!", methodTag, methodId, MAX_METHOD_CNT);
            return -1;
        }

        methodTagArr.set(methodId, methodTag);
        LOGGER.debug("addMethodTag('{}'): methodId=[{}]", methodTag.getSimpleDesc(), methodId);
        return methodId;
    }

    @Override
    public int addMethodTag(Method method) {
        if (method == null) {
            return -1;
        }

        final int h = System.identityHashCode(method);
        final int baseIdx = (h ^ (h >>> 13)) & METHOD_CACHE_MASK;
        for (int p = 0; p < MAX_PROBES; ++p) {
            final MethodIdSlot slot = methodIdL1Cache.get((baseIdx + p) & METHOD_CACHE_MASK);
            if (slot == null) {
                break;
            }

            if (slot.method == method) {
                return slot.methodTagId;
            }
        }
        return addMethodTagSlow(method, baseIdx);
    }

    private int addMethodTagSlow(Method method, int baseIdx) {
        Integer tagId = methodIdL2Cache.get(method);
        if (tagId != null) {
            cacheMethodIdSlot(baseIdx, method, tagId);
            return tagId;
        }

        synchronized (this) {
            tagId = methodIdL2Cache.get(method);
            if (tagId == null) {
                final int newTagId = addMethodTag(createMethodTag(method));
                if (newTagId < 0) {
                    return -1;
                }

                methodIdL2Cache.put(method, tagId = newTagId);
            }
        }

        cacheMethodIdSlot(baseIdx, method, tagId);
        return tagId;
    }

    private void cacheMethodIdSlot(int baseIdx, Method method, int methodTagId) {
        final MethodIdSlot newSlot = new MethodIdSlot(method, methodTagId);
        for (int p = 0; p < MAX_PROBES; ++p) {
            final int idx = (baseIdx + p) & METHOD_CACHE_MASK;
            final MethodIdSlot cur = methodIdL1Cache.get(idx);
            if (cur != null) {
                if (cur.method == method) {
                    return;
                }
                continue;
            }

            if (methodIdL1Cache.compareAndSet(idx, null, newSlot)) {
                return;
            }

            final MethodIdSlot witness = methodIdL1Cache.get(idx);
            if (witness != null && witness.method == method) {
                return;
            }
        }
    }

    private static MethodTag createMethodTag(Method method) {
        final String methodParamDesc = metricsConfig.showMethodParams() ? getMethodParamsDesc(method) : "";
        final Class<?> declaringClass = method.getDeclaringClass();
        return MethodTag.getDynamicProxyInstance(declaringClass.getName(),
                declaringClass.getSimpleName(),
                method.getName(),
                methodParamDesc);
    }

    @Override
    public MethodTag getMethodTag(int methodId) {
        if (0 <= methodId && methodId < MAX_METHOD_CNT) {
            return methodTagArr.get(methodId);
        }
        return null;
    }

    @Override
    public int getMethodTagCount() {
        return Math.min(index.get(), MAX_METHOD_CNT);
    }

    private static final class MethodIdSlot {

        private final Method method;

        private final int methodTagId;

        MethodIdSlot(Method method, int methodTagId) {
            this.method = method;
            this.methodTagId = methodTagId;
        }
    }
}
