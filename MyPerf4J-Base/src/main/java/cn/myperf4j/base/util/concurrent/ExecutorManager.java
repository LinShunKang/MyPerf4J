package cn.myperf4j.base.util.concurrent;

import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import static java.lang.System.currentTimeMillis;
import static java.util.concurrent.TimeUnit.MILLISECONDS;

/**
 * Created by LinShunkang on 2018/8/23
 * <p>
 * 该类用于统一管理ExecutorService，便于统一关闭线程池
 */
public final class ExecutorManager {

    private static final Logger LOGGER = LoggerFactory.getLogger(ExecutorManager.class);

    private static final Set<ExecutorService> EXECUTORS = new CopyOnWriteArraySet<>();

    private ExecutorManager() {
        //empty
    }

    public static synchronized void addExecutorService(ExecutorService executor) {
        Objects.requireNonNull(executor, "executor is required!");
        EXECUTORS.add(executor);
    }

    public static void stopAll(long timeout, TimeUnit unit) {
        final List<ExecutorService> executors = copyExecutors();
        executors.forEach(ExecutorService::shutdown);

        final long deadlineMs = currentTimeMillis() + unit.toMillis(timeout);
        for (ExecutorService executor : executors) {
            if (executor.isTerminated()) {
                continue;
            }

            try {
                executor.awaitTermination(deadlineMs - currentTimeMillis(), MILLISECONDS);
            } catch (InterruptedException e) {
                LOGGER.error("stopAll({}, {})", timeout, unit, e);
                Thread.currentThread().interrupt();
            }
        }
    }

    private static synchronized List<ExecutorService> copyExecutors() {
        return new ArrayList<>(EXECUTORS);
    }
}
