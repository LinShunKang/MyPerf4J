package cn.myperf4j.asm;

import cn.myperf4j.asm.aop.ProfilingTransformer;
import cn.myperf4j.core.Bootstrap;

import java.lang.instrument.Instrumentation;

/**
 * Created by LinShunkang on 2018/4/25
 */
public final class PreMain {

    private PreMain() {
        //empty
    }

    public static void premain(String options, Instrumentation ins) {
        if (Bootstrap.initial()) {
            ins.addTransformer(new ProfilingTransformer());
        }
    }
}
