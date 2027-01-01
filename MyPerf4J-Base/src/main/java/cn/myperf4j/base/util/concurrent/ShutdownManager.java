package cn.myperf4j.base.util.concurrent;

import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Created by LinShunkang on 2026/12/30
 * <p>
 * 该类用于统一管理需要在线程池停止后按序执行的资源关闭回调（如刷空内存批次、关闭客户端会话等）
 */
public final class ShutdownManager {

    private static final Logger LOGGER = LoggerFactory.getLogger(ShutdownManager.class);

    private static final Set<Runnable> HOOKS = new LinkedHashSet<>(8);

    private ShutdownManager() {
        //empty
    }

    public static synchronized void register(Runnable hook) {
        Objects.requireNonNull(hook, "hook is required!");
        HOOKS.add(hook);
    }

    public static synchronized void unregister(Runnable hook) {
        if (hook != null) {
            HOOKS.remove(hook);
        }
    }

    public static void closeAll() {
        for (Runnable runnable : copyHooks()) {
            try {
                runnable.run();
            } catch (Throwable t) {
                LOGGER.error("closeAll()", t);
            }
        }
    }

    private static synchronized List<Runnable> copyHooks() {
        return new ArrayList<>(HOOKS);
    }

    public static synchronized int registeredCount() {
        return HOOKS.size();
    }
}
