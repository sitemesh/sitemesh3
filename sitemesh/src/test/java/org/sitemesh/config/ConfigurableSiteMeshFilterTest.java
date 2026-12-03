/*
 *    Copyright 2009-2026 SiteMesh authors.
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 */

package org.sitemesh.config;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import junit.framework.TestCase;
import org.sitemesh.webapp.WebEnvironment;
import org.w3c.dom.Element;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

public class ConfigurableSiteMeshFilterTest extends TestCase {

    private static final String CONFIG = "<sitemesh><mapping path='/*' decorator='my-decorator'/></sitemesh>";
    private static final String CONTENT = "<title>Hello world</title>";

    private static final String DECORATOR = "Decorated: <sitemesh:write property='title'/>";
    private static final String OTHER_CONFIG = "<sitemesh><mapping path='/*' decorator='other-decorator'/></sitemesh>";
    private static final String OTHER_DECORATOR = "Other: <sitemesh:write property='title'/>";
    private static final String RELOAD_THREAD = "sitemesh-config-reload";

    /**
     * A filter reading the given config file and checking it for changes every {@code interval}
     * milliseconds. {@code setups} counts finished (re)loads: deployed filters, and failed setups.
     */
    private static ConfigurableSiteMeshFilter reloadingFilter(final File config, final AtomicInteger setups,
                                                              final long interval) {
        return new ConfigurableSiteMeshFilter() {
            @Override
            protected String getConfigFileName() {
                return config.getAbsolutePath();
            }

            @Override
            protected Filter setup() throws ServletException {
                try {
                    return super.setup();
                } catch (ServletException | RuntimeException e) {
                    setups.incrementAndGet();
                    throw e;
                }
            }

            @Override
            protected void deployNewFilter(Filter newFilter) throws ServletException {
                super.deployNewFilter(newFilter);
                setups.incrementAndGet();
            }

            @Override
            protected long getAutoReloadCheckInterval() {
                return interval;
            }
        };
    }

    private static WebEnvironment webEnvironment(Filter filter) throws Exception {
        return new WebEnvironment.Builder()
                .addFilter("/*", filter)
                .addStaticContent("/WEB-INF/decorators/my-decorator", "text/html", DECORATOR)
                .addStaticContent("/WEB-INF/decorators/other-decorator", "text/html", OTHER_DECORATOR)
                .addStaticContent("/content", "text/html", CONTENT)
                .create();
    }

    /** Write the file and move its timestamp on, so the change is seen even within one clock tick. */
    private static void rewrite(File config, String content) throws Exception {
        long previous = config.lastModified();
        Files.writeString(config.toPath(), content);
        assertTrue(config.setLastModified(Math.max(previous, System.currentTimeMillis()) + 2000));
    }

    private static void awaitSetups(AtomicInteger setups, int expected) throws InterruptedException {
        await(() -> setups.get() >= expected);
        assertEquals(expected, setups.get());
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            Thread.sleep(5);
        }
    }

    private static List<Thread> reloadThreads() {
        List<Thread> threads = new ArrayList<Thread>();
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.getName().startsWith(RELOAD_THREAD) && thread.isAlive()) {
                threads.add(thread);
            }
        }
        return threads;
    }

    public void testReloadsOnceWhenConfigFileIsDeleted() throws Exception {
        final File config = File.createTempFile("sitemesh3", ".xml");
        Files.writeString(config.toPath(), CONFIG);
        final AtomicInteger setups = new AtomicInteger();
        WebEnvironment webEnvironment = webEnvironment(reloadingFilter(config, setups, 5));
        try {
            webEnvironment.doGet("/content");
            assertEquals("Decorated: Hello world", webEnvironment.getBody());
            assertEquals(1, setups.get());

            assertTrue(config.delete());
            awaitSetups(setups, 2);
            Thread.sleep(100); // twenty more checks
            assertEquals("should reload once for the deletion, not on every check", 2, setups.get());
            webEnvironment.doGet("/content");
            assertEquals(CONTENT, webEnvironment.getBody());

            Files.writeString(config.toPath(), CONFIG);
            awaitSetups(setups, 3);
            webEnvironment.doGet("/content");
            assertEquals("Decorated: Hello world", webEnvironment.getBody());
        } finally {
            webEnvironment.stop();
            config.delete();
        }
    }

    public void testReloadsInTheBackgroundWithoutARequest() throws Exception {
        final File config = File.createTempFile("sitemesh3", ".xml");
        Files.writeString(config.toPath(), CONFIG);
        final AtomicInteger setups = new AtomicInteger();
        WebEnvironment webEnvironment = webEnvironment(reloadingFilter(config, setups, 5));
        try {
            assertEquals(1, setups.get());
            rewrite(config, OTHER_CONFIG);
            awaitSetups(setups, 2); // no request has been made since the change

            webEnvironment.doGet("/content");
            assertEquals("Other: Hello world", webEnvironment.getBody());
            assertEquals(2, setups.get());
        } finally {
            webEnvironment.stop();
            config.delete();
        }
    }

    public void testRequestsDoNotCheckForChanges() throws Exception {
        final File config = File.createTempFile("sitemesh3", ".xml");
        Files.writeString(config.toPath(), CONFIG);
        final AtomicInteger setups = new AtomicInteger();
        WebEnvironment webEnvironment = webEnvironment(reloadingFilter(config, setups, 60_000));
        try {
            assertTrue(config.delete());
            for (int i = 0; i < 3; i++) {
                webEnvironment.doGet("/content");
                assertEquals("Decorated: Hello world", webEnvironment.getBody());
            }
            assertEquals("the change should not be seen until the interval has passed", 1, setups.get());
        } finally {
            webEnvironment.stop();
            config.delete();
        }
    }

    public void testFailedReloadIsLoggedAndKeepsTheWorkingFilter() throws Exception {
        final File config = File.createTempFile("sitemesh3", ".xml");
        Files.writeString(config.toPath(), CONFIG);
        final AtomicInteger setups = new AtomicInteger();
        final List<LogRecord> errors = new CopyOnWriteArrayList<LogRecord>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel().intValue() >= Level.SEVERE.intValue()) {
                    errors.add(record);
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger logger = Logger.getLogger(ConfigurableSiteMeshFilter.class.getName());
        logger.addHandler(handler);
        List<Thread> before = reloadThreads();
        WebEnvironment webEnvironment = webEnvironment(reloadingFilter(config, setups, 5));
        try {
            List<Thread> started = reloadThreads();
            started.removeAll(before);
            assertEquals(1, started.size());
            rewrite(config, "<sitemesh><mapping"); // not well-formed
            awaitSetups(setups, 2);
            await(() -> !errors.isEmpty());
            Thread.sleep(50);
            assertEquals("a broken file is not reloaded again until it changes", 2, setups.get());
            assertEquals(1, errors.size());
            assertTrue(errors.get(0).getThrown() instanceof ServletException);

            webEnvironment.doGet("/content");
            assertEquals("Decorated: Hello world", webEnvironment.getBody());
            assertTrue("the reload thread survives the failure", started.get(0).isAlive());

            rewrite(config, OTHER_CONFIG);
            awaitSetups(setups, 3);
            webEnvironment.doGet("/content");
            assertEquals("Other: Hello world", webEnvironment.getBody());
        } finally {
            logger.removeHandler(handler);
            webEnvironment.stop();
            config.delete();
        }
    }

    public void testDestroyStopsTheReloadThread() throws Exception {
        final File config = File.createTempFile("sitemesh3", ".xml");
        Files.writeString(config.toPath(), CONFIG);
        final AtomicInteger setups = new AtomicInteger();
        List<Thread> before = reloadThreads();
        WebEnvironment webEnvironment = webEnvironment(reloadingFilter(config, setups, 5));
        try {
            List<Thread> started = reloadThreads();
            started.removeAll(before);
            assertEquals(1, started.size());
            Thread thread = started.get(0);
            assertTrue(thread.isDaemon());

            webEnvironment.stop(); // destroys the filter
            assertFalse("destroy() should wait for the thread to end", thread.isAlive());

            rewrite(config, OTHER_CONFIG);
            Thread.sleep(50);
            assertEquals("no reload after destroy()", 1, setups.get());
        } finally {
            config.delete();
        }
    }

    public void testNoReloadThreadWhenAutoReloadIsOff() throws Exception {
        List<Thread> before = reloadThreads();
        WebEnvironment webEnvironment = new WebEnvironment.Builder()
                .addFilter("/*", new ConfigurableSiteMeshFilter() {
                    @Override
                    protected boolean getAutoReload() {
                        return false;
                    }
                })
                .create();
        try {
            List<Thread> started = reloadThreads();
            started.removeAll(before);
            assertTrue(started.isEmpty());
        } finally {
            webEnvironment.stop();
        }
    }

    public void testWarnsOnlyWhenANamedConfigFileIsMissing() throws Exception {
        assertEquals(1, warningsWhenLoading("/WEB-INF/missing-sitemesh3.xml").size());
        assertEquals(0, warningsWhenLoading(ConfigurableSiteMeshFilter.CONFIG_FILE_DEFAULT).size());
    }

    private static List<String> warningsWhenLoading(final String configFile) throws Exception {
        final List<String> warnings = new ArrayList<String>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                    warnings.add(record.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger logger = Logger.getLogger(ConfigurableSiteMeshFilter.class.getName());
        logger.addHandler(handler);
        try {
            new WebEnvironment.Builder()
                    .addFilter("/*", new ConfigurableSiteMeshFilter() {
                        @Override
                        protected String getConfigFileName() {
                            return configFile;
                        }
                    })
                    .create()
                    .stop();
        } finally {
            logger.removeHandler(handler);
        }
        return warnings;
    }

    public void testLoadsAbsoluteConfigPathWhenRealPathIsUnderWebAppRoot() throws Exception {
        // Tomcat maps getRealPath("/abs/sitemesh3.xml") to "<webapp root>/abs/sitemesh3.xml".
        final File config = File.createTempFile("sitemesh3", ".xml");
        Files.writeString(config.toPath(), CONFIG);
        final ServletContext servletContext = (ServletContext) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {ServletContext.class},
                (proxy, method, args) -> "getRealPath".equals(method.getName())
                        ? "/nonexistent-webapp-root" + args[0] : null);
        FilterConfig filterConfig = (FilterConfig) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {FilterConfig.class},
                (proxy, method, args) -> "getServletContext".equals(method.getName()) ? servletContext : null);
        try {
            Element element = new ConfigurableSiteMeshFilter().loadConfigXml(filterConfig, config.getAbsolutePath());
            assertNotNull("absolute config file should be found", element);
            assertEquals("sitemesh", element.getTagName());
        } finally {
            config.delete();
        }
    }
}
