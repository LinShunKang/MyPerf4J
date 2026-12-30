package cn.myperf4j.core;

import cn.myperf4j.base.Scheduler;
import cn.myperf4j.base.Version;
import cn.myperf4j.base.config.FilterConfig;
import cn.myperf4j.base.config.HttpServerConfig;
import cn.myperf4j.base.config.LevelMappingFilter;
import cn.myperf4j.base.config.MetricsConfig;
import cn.myperf4j.base.config.MyProperties;
import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.base.config.ProfilingFilter;
import cn.myperf4j.base.constant.PropertyValues.Separator;
import cn.myperf4j.base.http.HttpHeaders;
import cn.myperf4j.base.http.HttpResponse;
import cn.myperf4j.base.http.server.Dispatcher;
import cn.myperf4j.base.http.server.SimpleHttpServer;
import cn.myperf4j.base.util.Logger;
import cn.myperf4j.base.util.StrUtils;
import cn.myperf4j.base.util.concurrent.ExecutorManager;
import cn.myperf4j.base.util.concurrent.ShutdownManager;
import cn.myperf4j.core.recorder.RecorderMaintainer;
import cn.myperf4j.core.scheduler.JvmMetricsScheduler;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.Properties;

import static cn.myperf4j.base.config.BasicConfig.loadBasicConfig;
import static cn.myperf4j.base.config.FilterConfig.loadFilterConfig;
import static cn.myperf4j.base.config.HttpServerConfig.loadHttpServerConfig;
import static cn.myperf4j.base.config.InfluxDbConfig.loadInfluxDbConfig;
import static cn.myperf4j.base.config.MetricsConfig.loadMetricsConfig;
import static cn.myperf4j.base.config.RecorderConfig.loadRecorderConfig;
import static cn.myperf4j.base.constant.PropertyKeys.Basic.PROPERTIES_FILE_DIR;
import static cn.myperf4j.base.constant.PropertyKeys.PRO_FILE_NAME;
import static cn.myperf4j.base.constant.PropertyValues.DEFAULT_PRO_FILE;
import static cn.myperf4j.base.constant.PropertyValues.Separator.ELE;
import static cn.myperf4j.base.constant.PropertyValues.Separator.ELE_KV;
import static cn.myperf4j.base.http.HttpRespStatus.NOT_FOUND;
import static cn.myperf4j.base.http.HttpRespStatus.OK;
import static cn.myperf4j.base.metric.exporter.MetricsExporterFactory.getBufferPoolMetricsExporter;
import static cn.myperf4j.base.metric.exporter.MetricsExporterFactory.getClassMetricsExporter;
import static cn.myperf4j.base.metric.exporter.MetricsExporterFactory.getCompilationExporter;
import static cn.myperf4j.base.metric.exporter.MetricsExporterFactory.getFileDescExporter;
import static cn.myperf4j.base.metric.exporter.MetricsExporterFactory.getGcMetricsExporter;
import static cn.myperf4j.base.metric.exporter.MetricsExporterFactory.getGcMetricsV3Exporter;
import static cn.myperf4j.base.metric.exporter.MetricsExporterFactory.getMemoryMetricsExporter;
import static cn.myperf4j.base.metric.exporter.MetricsExporterFactory.getMemoryMetricsV3Exporter;
import static cn.myperf4j.base.metric.exporter.MetricsExporterFactory.getMethodMetricsExporter;
import static cn.myperf4j.base.metric.exporter.MetricsExporterFactory.getThreadMetricsExporter;
import static cn.myperf4j.base.util.StrUtils.splitAsList;
import static cn.myperf4j.base.util.SysProperties.LINE_SEPARATOR;
import static cn.myperf4j.base.util.net.NetUtils.isPortAvailable;
import static java.util.concurrent.TimeUnit.SECONDS;

/**
 * Created by LinShunkang on 2018/4/11
 */
public final class Bootstrap {

    private static boolean initialized;

    private Bootstrap() {
    }

    public static synchronized boolean initial() {
        try {
            if (initialized) {
                Logger.warn("Bootstrap is already initialized.");
                return true;
            }

            Logger.info("Thanks sincerely for using MyPerf4J.");
            if (!(initialized = doInitial())) {
                Logger.error("Bootstrap doInitial() FAILURE!");
                return false;
            }

            printBannerText();
            Logger.info("Bootstrap doInitial() SUCCESS!");
            return true;
        } catch (Exception e) {
            Logger.error("Bootstrap.initial()", e);
        }
        return false;
    }

    private static boolean doInitial() {
        if (!initProperties()) {
            Logger.error("Bootstrap initProperties() FAILURE!");
            return false;
        }

        if (!initProfilingConfig()) {
            Logger.error("Bootstrap initProfilingConfig() FAILURE!");
            return false;
        }

        if (!initLogger()) {
            Logger.error("Bootstrap initLogger() FAILURE!");
            return false;
        }

        if (!initPackageFilter()) {
            Logger.error("Bootstrap initPackageFilter() FAILURE!");
            return false;
        }

        if (!initClassLoaderFilter()) {
            Logger.error("Bootstrap initClassLoaderFilter() FAILURE!");
            return false;
        }

        if (!initAnnotationFilter()) {
            Logger.error("Bootstrap initAnnotationFilter() FAILURE!");
            return false;
        }

        if (!initMethodFilter()) {
            Logger.error("Bootstrap initMethodFilter() FAILURE!");
            return false;
        }

        if (!initClassLevelMapping()) {
            Logger.error("Bootstrap initClassLevelMapping() FAILURE!");
            return false;
        }

        if (!initShutDownHook()) {
            Logger.error("Bootstrap initShutDownHook() FAILURE!");
            return false;
        }

        if (!initScheduler()) {
            Logger.error("Bootstrap initScheduler() FAILURE!");
            return false;
        }

        if (!initHttpServer()) {
            Logger.error("Bootstrap initHttpServer() FAILURE!");
            return false;
        }
        return true;
    }

    private static boolean initProperties() {
        final String configFilePath = System.getProperty(PRO_FILE_NAME, DEFAULT_PRO_FILE);
        try (InputStream in = Files.newInputStream(Paths.get(configFilePath))) {
            final Properties properties = new Properties();
            properties.load(in);
            properties.put(PROPERTIES_FILE_DIR.key(), parseConfigFileDir(configFilePath));
            return MyProperties.initial(properties);
        } catch (IOException e) {
            Logger.error("Bootstrap.initProperties()", e);
        }
        return false;
    }

    private static String parseConfigFileDir(String configFilePath) {
        final int idx = configFilePath.lastIndexOf(File.separatorChar);
        return configFilePath.substring(0, idx + 1);
    }

    private static boolean initProfilingConfig() {
        try {
            ProfilingConfig.basicConfig(loadBasicConfig());
            ProfilingConfig.metricsConfig(loadMetricsConfig());
            ProfilingConfig.influxDBConfig(loadInfluxDbConfig());
            ProfilingConfig.filterConfig(loadFilterConfig());
            ProfilingConfig.recorderConfig(loadRecorderConfig());
            ProfilingConfig.httpServerConfig(loadHttpServerConfig());
            return true;
        } catch (Exception e) {
            Logger.error("Bootstrap.initProfilingConfig()", e);
        }
        return false;
    }

    private static boolean initLogger() {
        try {
            Logger.setDebugEnable(ProfilingConfig.basicConfig().debug());
            return true;
        } catch (Exception e) {
            Logger.error("Bootstrap.initLogger()", e);
        }
        return false;
    }

    private static boolean initPackageFilter() {
        try {
            final FilterConfig filterConfig = ProfilingConfig.filterConfig();
            ProfilingFilter.addAllIncludePackage(splitAsList(filterConfig.includePackages(), ELE));
            ProfilingFilter.addAllExcludePackage(splitAsList(filterConfig.excludePackages(), ELE));
            return true;
        } catch (Exception e) {
            Logger.error("Bootstrap.initPackageFilter()", e);
        }
        return false;
    }

    private static boolean initClassLoaderFilter() {
        try {
            final FilterConfig filterConfig = ProfilingConfig.filterConfig();
            final List<String> excludeList = splitAsList(filterConfig.excludeClassLoaders(), ELE);
            excludeList.forEach(ProfilingFilter::addExcludeClassLoader);
            return true;
        } catch (Exception e) {
            Logger.error("Bootstrap.initClassLoaderFilter()", e);
        }
        return false;
    }

    private static boolean initAnnotationFilter() {
        try {
            final FilterConfig filterConfig = ProfilingConfig.filterConfig();
            final List<String> includeList = splitAsList(filterConfig.includeAnnotations(), ELE);
            includeList.forEach(ProfilingFilter::addIncludeAnnotation);
            ProfilingFilter.addAllAnnotationScanPackages(splitAsList(filterConfig.annotationScanPackages(), ELE));
            return true;
        } catch (Exception e) {
            Logger.error("Bootstrap.initAnnotationFilter()", e);
        }
        return false;
    }

    private static boolean initMethodFilter() {
        try {
            final FilterConfig filterConfig = ProfilingConfig.filterConfig();
            final List<String> excludeList = splitAsList(filterConfig.excludeMethods(), ELE);
            excludeList.forEach(ProfilingFilter::addExcludeMethods);
            return true;
        } catch (Exception e) {
            Logger.error("Bootstrap.initMethodFilter()", e);
        }
        return false;
    }

    //MethodLevelMapping=Controller:[*Controller];Api:[*Api,*ApiImpl];
    private static boolean initClassLevelMapping() {
        try {
            final MetricsConfig metricsConfig = ProfilingConfig.metricsConfig();
            final String levelMappings = metricsConfig.classLevelMapping();
            if (StrUtils.isBlank(levelMappings)) {
                Logger.info("ClassLevelMapping is blank, so use default mappings.");
                return true;
            }

            for (String mappingPair : splitAsList(levelMappings, ELE)) {
                final List<String> pairs = splitAsList(mappingPair, ELE_KV);
                if (pairs.size() != 2) {
                    Logger.warn("MethodLevelMapping is not correct: " + mappingPair);
                    continue;
                }
                LevelMappingFilter.putLevelMapping(pairs.get(0), getMappingExpList(pairs.get(1)));
            }
            return true;
        } catch (Exception e) {
            Logger.error("Bootstrap.initClassLevelMapping()", e);
        }
        return false;
    }

    //Api:[*Api,*ApiImpl]
    private static List<String> getMappingExpList(String expStr) {
        expStr = expStr.substring(1, expStr.length() - 1);
        return splitAsList(expStr, Separator.ARR_ELE);
    }

    private static boolean initShutDownHook() {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            Logger.info("ENTER ShutdownHook...");
            try {
                ExecutorManager.stopAll(6, SECONDS);
                ShutdownManager.closeAll();
            } finally {
                Logger.info("EXIT ShutdownHook...");
            }
        }));
        return true;
    }

    private static boolean initScheduler() {
        try {
            final MetricsConfig config = ProfilingConfig.metricsConfig();
            LightWeightScheduler.dispatchScheduleTask(buildRecorderMaintainer(), config.methodMilliTimeSlice());
            LightWeightScheduler.dispatchScheduleTask(buildJvmMetricsScheduler(), config.jvmMilliTimeSlice());
            return true;
        } catch (Exception e) {
            Logger.error("Bootstrap.initScheduler()", e);
        }
        return false;
    }

    private static RecorderMaintainer buildRecorderMaintainer() {
        final RecorderMaintainer maintainer = RecorderMaintainer.getInstance();
        final String exporter = ProfilingConfig.metricsConfig().metricsExporter();
        maintainer.initial(getMethodMetricsExporter(exporter), ProfilingConfig.recorderConfig());
        return maintainer;
    }

    private static Scheduler buildJvmMetricsScheduler() {
        final String exporter = ProfilingConfig.metricsConfig().metricsExporter();
        return new JvmMetricsScheduler(
                getClassMetricsExporter(exporter),
                getGcMetricsExporter(exporter),
                getGcMetricsV3Exporter(exporter),
                getMemoryMetricsExporter(exporter),
                getMemoryMetricsV3Exporter(exporter),
                getBufferPoolMetricsExporter(exporter),
                getThreadMetricsExporter(exporter),
                getCompilationExporter(exporter),
                getFileDescExporter(exporter)
        );
    }

    private static boolean initHttpServer() {
        try {
            final HttpServerConfig config = ProfilingConfig.httpServerConfig();
            final SimpleHttpServer server = new SimpleHttpServer.Builder()
                    .port(choseHttpServerPort(config))
                    .minWorkers(config.getMinWorkers())
                    .maxWorkers(config.getMaxWorkers())
                    .acceptCnt(config.getAcceptCount())
                    .dispatcher(getHttpServerDispatch())
                    .build();
            server.startAsync();
            return true;
        } catch (Exception e) {
            Logger.error("Bootstrap.initHttpServer()", e);
        }
        return false;
    }

    private static int choseHttpServerPort(final HttpServerConfig config) {
        final int preferencePort = config.getPreferencePort();
        if (isPortAvailable(preferencePort)) {
            Logger.info("Use " + preferencePort + " as HttpServer port.");
            return preferencePort;
        }

        for (int port = config.getMinPort(); port < config.getMaxPort(); port++) {
            if (isPortAvailable(port)) {
                Logger.info("Use " + port + " as HttpServer port.");
                return port;
            }
        }
        throw new IllegalStateException("Has no available port for HttpServer!");
    }

    private static Dispatcher getHttpServerDispatch() {
        return request -> {
            if ("/switch/debugMode".equals(request.getPath())) {
                Logger.setDebugEnable(request.getBoolParam("enable"));
            } else {
                return new HttpResponse(NOT_FOUND, new HttpHeaders(0), "");
            }
            return new HttpResponse(OK, new HttpHeaders(0), "Success");
        };
    }

    private static void printBannerText() {
        Logger.info(LINE_SEPARATOR +
                "    __  ___      ____            ______ __      __" + LINE_SEPARATOR +
                "   /  |/  /_  __/ __ \\___  _____/ __/ // /     / /" + LINE_SEPARATOR +
                "  / /|_/ / / / / /_/ / _ \\/ ___/ /_/ // /___  / / " + LINE_SEPARATOR +
                " / /  / / /_/ / ____/  __/ /  / __/__  __/ /_/ /  " + LINE_SEPARATOR +
                "/_/  /_/\\__, /_/    \\___/_/  /_/    /_/  \\____/   " + LINE_SEPARATOR +
                "       /____/                                     v" + Version.getVersion() + LINE_SEPARATOR);
    }
}
