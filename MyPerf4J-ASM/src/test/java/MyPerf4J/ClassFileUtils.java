package MyPerf4J;

import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.file.Files;
import java.util.Enumeration;

/**
 * Created by LinShunkang on 2018/10/17
 */
public final class ClassFileUtils {

    private static final Logger LOGGER = LoggerFactory.getLogger(ClassFileUtils.class);

    private ClassFileUtils() {
        //empty
    }

    public static byte[] getClassFileContent(String fullClassName) throws IOException {
        final int idx = fullClassName.lastIndexOf(".");
        final String simpleClassName = fullClassName.substring(idx + 1);
        final File targetClassFile = getClasses(fullClassName.substring(0, idx), true, simpleClassName + ".class");
        if (targetClassFile == null) {
            return null;
        }
        return Files.readAllBytes(targetClassFile.toPath());
    }

    private static File getClasses(String basePackage, boolean recursive, String targetClassName) {
        String packageName = basePackage;
        if (packageName.endsWith(".")) {
            packageName = packageName.substring(0, packageName.lastIndexOf('.'));
        }

        final String package2Path = packageName.replace('.', '/');
        try {
            final Enumeration<URL> dirs = Thread.currentThread().getContextClassLoader().getResources(package2Path);
            while (dirs.hasMoreElements()) {
                final URL url = dirs.nextElement();
                final String protocol = url.getProtocol();
                if ("file".equals(protocol)) {
                    LOGGER.debug("ClassScanner scanning file type class....");

                    final String filePath = URLDecoder.decode(url.getFile(), "UTF-8");
                    final File file = scanByFile(packageName, filePath, recursive, targetClassName);
                    if (file != null) {
                        return file;
                    }
                }
            }
        } catch (IOException e) {
            LOGGER.error("getClasses({}, {})", basePackage, recursive, e);
        }
        return null;
    }

    private static File scanByFile(String packageName,
                                   String packagePath,
                                   final boolean recursive,
                                   String targetClassName) {
        final File dir = new File(packagePath);
        if (!dir.exists() || !dir.isDirectory()) {
            return null;
        }

        // 自定义文件过滤规则
        final File[] dirFiles = dir.listFiles(file -> {
            if (file.isDirectory()) {
                return recursive;
            }
            return filterClassName(file.getName());
        });

        if (dirFiles == null) {
            return null;
        }

        for (File file : dirFiles) {
            if (file.isDirectory()) {
                scanByFile(packageName + "." + file.getName(), file.getAbsolutePath(), recursive, targetClassName);
                continue;
            }

            if (file.getName().equals(targetClassName)) {
                return file;
            }
        }
        return null;
    }

    private static boolean filterClassName(String className) {
        return className.endsWith(".class");
    }
}
