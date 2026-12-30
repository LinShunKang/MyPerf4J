package cn.myperf4j.core.recorder;

import java.util.Objects;

/**
 * Created by LinShunkang on 2026/12/27
 */
public final class RecorderSpec {

    private final boolean fastArray;

    private final int timingArrayCap;

    private final int timingMapCap;

    public RecorderSpec(boolean fastArray, int timingArrayCap, int timingMapCap) {
        this.fastArray = fastArray;
        this.timingArrayCap = timingArrayCap;
        this.timingMapCap = timingMapCap;
    }

    public boolean isFastArray() {
        return fastArray;
    }

    public int timingArrayCap() {
        return timingArrayCap;
    }

    public int timingMapCap() {
        return timingMapCap;
    }

    public boolean matches(Recorder recorder) {
        return recorder.isFastArray() == fastArray
                && recorder.timingArrayCap() == timingArrayCap
                && recorder.timingMapCap() == timingMapCap;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }

        if (!(o instanceof RecorderSpec)) {
            return false;
        }

        final RecorderSpec that = (RecorderSpec) o;
        return fastArray == that.fastArray
                && timingArrayCap == that.timingArrayCap
                && timingMapCap == that.timingMapCap;
    }

    @Override
    public int hashCode() {
        return Objects.hash(fastArray, timingArrayCap, timingMapCap);
    }

    @Override
    public String toString() {
        return "RecorderSpec{" +
                "fastArray=" + fastArray +
                ", timingArrayCap=" + timingArrayCap +
                ", timingMapCap=" + timingMapCap +
                '}';
    }
}
