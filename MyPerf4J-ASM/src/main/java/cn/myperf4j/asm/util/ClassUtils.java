package cn.myperf4j.asm.util;

/**
 * Created by LinShunkang on 2026/12/27
 */
public final class ClassUtils {

    private static final String INVOCATION_HANDLER = "java/lang/reflect/InvocationHandler";

    private static final String INVOKE_METHOD_DESC =
            "(Ljava/lang/Object;Ljava/lang/reflect/Method;[Ljava/lang/Object;)Ljava/lang/Object;";

    public static boolean isInvocationHandler(String[] interfaces) {
        if (interfaces == null) {
            return false;
        }

        for (String inf : interfaces) {
            if (INVOCATION_HANDLER.equals(inf)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isInvocationHandlerMethod(String methodName, String methodDesc) {
        return methodName.equals("invoke") && methodDesc.equals(INVOKE_METHOD_DESC);
    }

    private ClassUtils() {
    }
}
