package cn.myperf4j.base.util.concurrent;

import cn.myperf4j.base.util.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Created by LinShunkang on 2018/8/23
 * <p>
 * 该类用于统一管理ExecutorService，便于统一关闭线程池
 */
public final class ExecutorManager {

    private static final Set<ExecutorService> EXECUTORS = new CopyOnWriteArraySet<>();

    private ExecutorManager() {
        //empty
    }

    public static synchronized void addExecutorService(ExecutorService executor) {
        Objects.requireNonNull(executor, "executor is required!");
        EXECUTORS.add(executor);
    }

    public static void stopAll(long timeout, TimeUnit unit) {
        for (ExecutorService executor : copyExecutors()) {
            try {
                executor.shutdown();
                executor.awaitTermination(timeout, unit);
            } catch (InterruptedException e) {
                Logger.error("ExecutorManager.stopAll()", e);
                Thread.currentThread().interrupt();
            }
        }
    }

    private static synchronized List<ExecutorService> copyExecutors() {
        return new ArrayList<>(EXECUTORS);
    }
}
