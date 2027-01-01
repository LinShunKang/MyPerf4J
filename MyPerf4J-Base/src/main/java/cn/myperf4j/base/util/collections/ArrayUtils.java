package cn.myperf4j.base.util.collections;

/**
 * Created by LinShunkang on 2020/05/16
 */
public final class ArrayUtils {

    public static boolean isEmpty(byte[] arr) {
        return arr == null || arr.length <= 0;
    }

    public static boolean isNotEmpty(byte[] arr) {
        return !isEmpty(arr);
    }

    public static <T> boolean contains(T[] array, T target) {
        if (array == null || target == null) {
            return false;
        }

        for (T t : array) {
            if (target.equals(t)) {
                return true;
            }
        }
        return false;
    }

    private ArrayUtils() {
        //empty
    }
}
