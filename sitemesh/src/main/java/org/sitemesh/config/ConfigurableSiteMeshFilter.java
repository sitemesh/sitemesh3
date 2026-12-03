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

import jakarta.servlet.*;
import org.sitemesh.DecoratorSelector;
import org.sitemesh.builder.SiteMeshFilterBuilder;
import org.sitemesh.config.properties.PropertiesFilterConfigurator;
import org.sitemesh.config.xml.Xml;
import org.sitemesh.config.xml.XmlFilterConfigurator;

import org.sitemesh.content.ContentProcessor;
import org.sitemesh.webapp.SiteMeshFilter;
import org.sitemesh.webapp.WebAppContext;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.ParserConfigurationException;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A SiteMesh filter that can be dropped in to web.xml, that does not require having to write any Java code.
 *
 * <h2>Approach 1: Embed configuration as init-params</h2>
 *
 * <p>The minimum required to make this useful is to add a {@code decoratorMappings} init parameter.
 * Decorator names are resolved against the <code>/WEB-INF/decorators/</code> prefix.</p>
 *
 * <h3>/WEB-INF/web.xml</h3>
 * <pre>
 *  &lt;filter&gt;
 *    &lt;filter-name&gt;sitemesh&lt;/filter-name&gt;
 *    &lt;filter-class&gt;org.sitemesh.config.ConfigurableSiteMeshFilter&lt;/filter-class&gt;
 *    &lt;init-param&gt;
 *      &lt;param-name&gt;decoratorMappings&lt;/param-name&gt;
 *      &lt;param-value&gt;
 *        /*=my-decorator.html
 *        /admin/*=admin-decorator.html
 *      &lt;/param-value&gt;
 *    &lt;/init-param&gt;
 *  &lt;/filter&gt;
 *
 *  &lt;filter-mapping&gt;
 *    &lt;filter-name&gt;sitemesh&lt;/filter-name&gt;
 *    &lt;url-pattern&gt;/*&lt;/url-pattern&gt;
 *  &lt;/filter-mapping&gt;
 * </pre>
 *
 * <h2>Approach 2: Put the configuration in an XML file</h2>
 *
 * <p>Alternatively the configuration can be specified in a separate XML file. This has the advantage
 * that it can be changed at runtime without having to restart the web-application. Also, the same
 * config file could potentially be reused to generate offline content.</p>
 *
 * <h3>/WEB-INF/web.xml</h3>
 * <pre>
 *  &lt;filter&gt;
 *    &lt;filter-name&gt;sitemesh&lt;/filter-name&gt;
 *    &lt;filter-class&gt;org.sitemesh.config.ConfigurableSiteMeshFilter&lt;/filter-class&gt;
 *  &lt;/filter&gt;
 *
 *  &lt;filter-mapping&gt;
 *    &lt;filter-name&gt;sitemesh&lt;/filter-name&gt;
 *    &lt;url-pattern&gt;/*&lt;/url-pattern&gt;
 *  &lt;/filter-mapping&gt;
 * </pre>
 *
 * <h3>/WEB-INF/sitemesh3.xml</h3>
 * <pre>
 *  &lt;sitemesh&gt;
 *    &lt;mapping path="/*" decorator="my-decorator.html"/&gt;
 *    &lt;mapping path="/admin/*" decorator="admin-decorator.html"/&gt;
 *  &lt;/sitemesh&gt;
 * </pre>
 *
 * <p>The default configuration path of <code>/WEB-INF/sitemesh3.xml</code> can be changed by
 * adding a <code>configFile</code> init-param to the filter.</p>
 *
 * <h2>Reference</h2>
 *
 * <p><b><code>decoratorMappings</code></b>: A list of mappings of path patterns to decorators.
 * Each entry should consist of pattern=decorator, separated by whitespace or commas. If multiple decorators
 * are required, they should be delimited with a pipe | char (and no whitespace)
 * e.g. <code>/admin/*=admin.html, *.secret=secret.html|common.html</code>. Decorator names are
 * resolved against the <code>/WEB-INF/decorators/</code> prefix.</p>
 *
 * <p><b><code>decoratorPrefix</code></b> (optional): The prefix prepended to decorator names.
 * Defaults to <code>/WEB-INF/decorators/</code>.</p>
 *
 * <p><b><code>mimeTypes</code></b> (optional): A list of mime-types, separated by whitespace
 * or commas, that should attempt to be decorated. Defaults to <code>text/html</code>.</p>
 *
 * <p><b><code>tagRuleBundles</code></b> (optional): The <i>names</i> of any
 * additional {@link org.sitemesh.content.tagrules.TagRuleBundle}s to install, separated by whitespace or commas.
 * These will be added to the default bundles (as set up in
 * {@link org.sitemesh.builder.BaseSiteMeshBuilder#setupDefaults()}):
 * {@link org.sitemesh.content.tagrules.html.CoreHtmlTagRuleBundle} and
 * {@link org.sitemesh.content.tagrules.decorate.DecoratorTagRuleBundle}.
 * Note: The <code>contentProcessor</code> and <code>tagRuleBundles</code> are mutually exclusive
 * - you should not set them both.</p>
 *
 * <p><b><code>clearTagRuleBundles</code></b> (optional): <code>true</code>, <code>yes</code> or
 * <code>1</code> to remove the default bundles (and any added earlier) before adding those named
 * by <code>tagRuleBundles</code>, so that only those are installed. Defaults to <code>false</code>.</p>
 *
 * <p><b><code>contentProcessor</code></b> (optional): The <i>name</i> of the
 * {@link org.sitemesh.content.ContentProcessor} to use.
 * Note: The <code>contentProcessor</code> and <code>tagRuleBundles</code> are mutually exclusive
 * - you should not set them both.</p>
 *
 * <p><b><code>exclude</code></b> (optional): A list of path patterns to exclude from
 * decoration, separated by whitespace or commas. e.g. <code>/javadoc/*, somepage.html, *.jsp</code></p>
 *
 * <p><b><code>dispatchMode</code></b> (optional): How the decorator is dispatched -
 * <code>include</code>, <code>forward</code>, or <code>detect</code>. Defaults to
 * <code>detect</code> (use <code>include</code> on Tomcat 11+, <code>forward</code>
 * elsewhere). See {@link org.sitemesh.webapp.DispatchMode}.</p>
 *
 * <p><b><code>includeErrorPages</code></b> (optional): Whether responses with an error status
 * (400 and above) are decorated: <code>true</code>, <code>yes</code> or <code>1</code>, or
 * <code>false</code>. Defaults to <code>false</code>.</p>
 *
 * <p><b><code>decoratorSelector</code></b> (optional): The <i>name</i> of the
 * {@link org.sitemesh.DecoratorSelector} to use. Defaults to
 * {@link org.sitemesh.config.MetaTagBasedDecoratorSelector}. A selector set this way does not get
 * the <code>/WEB-INF/decorators/</code> prefix, so its decorator mappings take full paths.</p>
 *
 * <p><b><code>configFile</code></b> (optional): The path of the XML config file. Defaults to
 * <code>/WEB-INF/sitemesh3.xml</code>.</p>
 *
 * <p><b><code>autoReload</code></b> (optional): Whether to reload the XML config file when it
 * changes: <code>true</code>, <code>yes</code> or <code>1</code>, or <code>false</code>.
 * Defaults to <code>true</code>. A background daemon thread checks the file once a second and,
 * when it has changed, builds a new filter and swaps it in; requests keep using the current
 * filter until the swap, and requests already running finish on the filter they started with.
 * If the new configuration fails to load, the error is logged and the current filter stays in
 * place. The thread is started only for a config file on disk (not for a <code>classpath:</code>
 * file, or one inside a packed WAR), and is stopped by {@link #destroy()}.</p>
 *
 * <p>Where a <i>name</i> is used, this means the fully qualified class name, which must
 * have a default constructor.</p>
 *
 * @author Joe Walnes
 * @see PropertiesFilterConfigurator
 */

public class ConfigurableSiteMeshFilter implements Filter {

    // TODO: This class could needs thorough unit-tests.

    private final static Logger logger = Logger.getLogger(ConfigurableSiteMeshFilter.class.getName());

    // Final(ish) fields. These are intialized during init() and will never change. Can't be marked final
    // as they can't be initialized in constructor.
    private boolean initialized;
    private File xmlConfigFile;
    private FilterConfig filterConfig;
    private Map<String,String> configProperties;
    private boolean autoReload;

    // Fields that may change during the lifecycle of the Filter (if autoReload==true).
    // The filter is swapped, and destroyed, under configLock (below).
    private volatile Filter filter;
    private volatile long timestampOfXmlFileAtLastLoad;
    // Whether the config file is one on disk that can change: set by loadConfigXml().
    private volatile boolean configFileOnDisk;

    // Checks the config file for changes in the background when autoReload is on; null otherwise.
    private ScheduledExecutorService reloadChecker;
    // The last reload failure logged, so that the same failure is not logged every interval.
    // Only the reload thread uses it.
    private String lastReloadFailure;

    // Guards the swap of filter and destroyed. Held only briefly: never while a filter is built,
    // so that destroy() cannot be held up by a slow or stuck reload.
    private final Object configLock = new Object();
    // Serializes the building of new filters (in init() and reloads).
    private final Object reloadLock = new Object();
    // Set by destroy(), so that a reload finishing after it does not deploy its filter. Guarded by configLock.
    private boolean destroyed;

    /** Name of the init-param used to specify the XML config file location. */
    public static final String CONFIG_FILE_PARAM = "configFile";

    /** Path of the XML config file used if the {@link #CONFIG_FILE_PARAM} init-param is not set. */
    public static final String CONFIG_FILE_DEFAULT = "/WEB-INF/sitemesh3.xml";

    /** Name of the init-param used to enable/disable automatic reloading of the config file. */
    public static final String AUTO_RELOAD_PARAM = "autoReload";

    /** Whether auto reloading is enabled if the {@link #AUTO_RELOAD_PARAM} init-param is not set. */
    public static final boolean AUTO_RELOAD_DEFAULT = true;

    /** Default time between checks for a changed config file, in milliseconds. */
    public static final long AUTO_RELOAD_CHECK_INTERVAL_DEFAULT = 1000;

    public void init(FilterConfig filterConfig) throws ServletException {
        stopReloadChecker(); // in case init() is called again: don't leave the first thread running
        this.filterConfig = filterConfig;
        configProperties = getConfigProperties(filterConfig);
        autoReload = getAutoReload();
        synchronized (configLock) {
            destroyed = false;
        }

        synchronized (reloadLock) {
            deployNewFilter(setup());
        }
        if (shouldCheckForChanges()) {
            logger.config("Auto reloading enabled");
            startReloadChecker();
        } else {
            logger.config(autoReload
                    ? "Auto reloading enabled, but the config file is not a file on disk; not checking it for changes"
                    : "Auto reloading disabled");
        }

        initialized = true;
    }

    /**
     * Whether to start the background thread that checks the config file for changes. By default,
     * when auto reloading is on and the config file is a file on disk: a {@code classpath:} file,
     * or one read from a packed WAR, cannot change while the application runs. Override, for
     * example, to watch for changes with a {@link #reloadRequired()} of your own.
     *
     * @return true to check for changes in the background.
     */
    protected boolean shouldCheckForChanges() {
        return autoReload && configFileOnDisk;
    }

    public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse, FilterChain filterChain) throws IOException, ServletException {
        if (!initialized) {
            throw new ServletException(getClass().getName() + ".init(FilterConfig) was not called");
        }
        filter.doFilter(servletRequest, servletResponse, filterChain);
    }

    public void destroy() {
        stopReloadChecker();
        Filter current;
        synchronized (configLock) {
            // A reload still running (stopReloadChecker() gives up waiting on a stuck one)
            // destroys its own filter rather than deploying it; see deployNewFilter().
            destroyed = true;
            current = filter;
        }
        if (current != null) {
            current.destroy();
        }
    }

    /**
     * Start the daemon thread that runs {@link #reloadIfNecessary()} every
     * {@link #getAutoReloadCheckInterval()} milliseconds.
     */
    private void startReloadChecker() {
        // The thread runs setup(), which may load classes and resources through the context
        // class loader, so give it the one init() ran with, as a request thread would have had.
        // The thread ends in destroy(), so it holds on to that class loader no longer than the
        // filter itself does.
        final ClassLoader contextClassLoader = Thread.currentThread().getContextClassLoader();
        String filterName = filterConfig.getFilterName();
        final String threadName = "sitemesh-config-reload" + (filterName == null ? "" : "-" + filterName);
        reloadChecker = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, threadName);
            thread.setDaemon(true);
            thread.setContextClassLoader(contextClassLoader);
            return thread;
        });
        long interval = Math.max(1, getAutoReloadCheckInterval());
        reloadChecker.scheduleWithFixedDelay(this::checkForReload, interval, interval, TimeUnit.MILLISECONDS);
    }

    /**
     * Run by the reload checker. Never throws: anything thrown would cancel all further checks,
     * without a word. A failure is logged once; it is logged again only if it changes, so a
     * failure that repeats every interval does not flood the log.
     */
    private void checkForReload() {
        try {
            reloadIfNecessary();
            lastReloadFailure = null;
        } catch (Throwable e) {
            String failure = e.toString();
            if (failure.equals(lastReloadFailure)) {
                logger.log(Level.FINE, "SiteMesh configuration reload failed again", e);
            } else {
                lastReloadFailure = failure;
                logger.log(Level.SEVERE, "Could not reload the SiteMesh configuration; still using the"
                        + " previous one.", e);
            }
        }
    }

    /**
     * Stop the reload checker, waiting briefly for a reload in progress to finish, so that no
     * thread of the web application outlives it.
     */
    private void stopReloadChecker() {
        ScheduledExecutorService checker = reloadChecker;
        if (checker == null) {
            return;
        }
        reloadChecker = null;
        // shutdown() cancels the periodic check but lets a reload in progress finish.
        checker.shutdown();
        try {
            if (!checker.awaitTermination(10, TimeUnit.SECONDS)) {
                checker.shutdownNow();
                logger.warning("SiteMesh config reload thread did not finish within 10 seconds; interrupted it");
            }
        } catch (InterruptedException e) {
            checker.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Return the configuration properties that are passed to {@link org.sitemesh.config.properties.PropertiesFilterConfigurator}.
     *
     * <p>This implementation simply reads them from the Filter's {@code <init-param>}s in {@code web.xml}.
     * To read from another place, override this.</p>
     *
     * @param filterConfig the Filter's configuration, used to read the {@code <init-param>}s.
     * @return the configuration properties.
     */
    protected Map<String, String> getConfigProperties(FilterConfig filterConfig) {
        Map<String, String> initParams = new HashMap<>();
        for (Enumeration<String> initParameterNames = filterConfig.getInitParameterNames(); initParameterNames.hasMoreElements();) {
            String key = initParameterNames.nextElement();
            initParams.put(key, filterConfig.getInitParameter(key).trim());
        }
        return initParams;
    }

    /**
     * Build the underlying SiteMesh filter, applying the properties, XML and custom
     * configuration mechanisms (in that order).
     *
     * @return the configured filter to delegate to.
     * @throws ServletException if the configuration cannot be loaded.
     */
    protected Filter setup() throws ServletException {
        ObjectFactory objectFactory = getObjectFactory();
        SiteMeshFilterBuilder builder = new SiteMeshFilterBuilder();

        new PropertiesFilterConfigurator(objectFactory, configProperties)
                .configureFilter(builder);

        new XmlFilterConfigurator(getObjectFactory(),
                loadConfigXml(filterConfig, getConfigFileName()))
                .configureFilter(builder);

        applyCustomConfiguration(builder);

        return builder.create();
    }

    /**
     * Override this to apply custom configuration after after the default configuration mechanisms.
     *
     * @param builder builder used to configure the filter.
     */
    @SuppressWarnings("UnusedDeclaration")
    protected void applyCustomConfiguration(SiteMeshFilterBuilder builder) {
    }

    /**
     * Determine if a reload is required. Override this to change the behavior.
     *
     * @return true if the config file has changed since it was last loaded.
     */
    protected boolean reloadRequired() {
        File file = xmlConfigFile;
        return file != null && timestampOfXmlFileAtLastLoad != file.lastModified();
    }

    /**
     * Whether the config file should be monitored for changes and automatically reloaded.
     *
     * @return true if auto reloading is enabled.
     */
    protected boolean getAutoReload() {
        String autoReload = configProperties.get(AUTO_RELOAD_PARAM);
        if (autoReload == null) {
            return AUTO_RELOAD_DEFAULT;
        } else {
            String lower = autoReload.toLowerCase(Locale.ROOT);
            return lower.equals("1") || lower.equals("true") || lower.equals("yes");
        }
    }

    /**
     * Time between checks for a changed config file when auto reloading is enabled. The checks
     * run on a background thread, not on request threads. Override to change it; it is read
     * once, by {@link #init(FilterConfig)}, and values below 1 are treated as 1.
     *
     * @return the interval in milliseconds (defaults to {@link #AUTO_RELOAD_CHECK_INTERVAL_DEFAULT}).
     */
    protected long getAutoReloadCheckInterval() {
        return AUTO_RELOAD_CHECK_INTERVAL_DEFAULT;
    }

    /**
     * Gets the SiteMesh XML config file name.
     * Looks for a 'configFile' property in the Filter init-params.
     * If not found, defaults to '/WEB-INF/sitemesh3.xml'.
     *
     * @return the config file name.
     */
    protected String getConfigFileName() {
        String config = configProperties.get(CONFIG_FILE_PARAM);
        if (config == null || config.length() == 0) {
            config = CONFIG_FILE_DEFAULT;
        }
        return config;
    }

    /**
     * Return the {@link ObjectFactory} used to instantiate classes named in the configuration.
     * Override this to change how objects are created.
     *
     * @return the object factory (defaults to {@link ObjectFactory.Default}).
     */
    protected ObjectFactory getObjectFactory() {
        return new ObjectFactory.Default();
    }

    private File loadFile(ServletContext servletContext, String fileName) {
        if (fileName.startsWith("classpath:")) {
            return null;
        }
        String filePath = servletContext.getRealPath(fileName);
        return filePath != null? new File(filePath) : null;
    }

    private InputStream loadStream(ServletContext servletContext, String fileName) throws IOException {
        if (fileName.startsWith("classpath:")) {
            return loadClasspathStream(fileName.substring("classpath:".length()));
        }
        return servletContext.getResourceAsStream(fileName);
    }

    private InputStream loadClasspathStream(String classPathResource) {
        // load the configuration
        InputStream is = getClass().getClassLoader().getResourceAsStream(classPathResource);
        if (is == null){ // load the configuration using another classloader
            is = Thread.currentThread().getContextClassLoader().getResourceAsStream(classPathResource);
        }
        return is;
    }

    /**
     * Load the XML config file. Will try a number of locations until it finds the file.
     * <pre>
     * - Will first search for a file on disk relative to the root of the web-app.
     * - Then a file with the absolute path.
     * - Then a file as a resource in the ServletContext (allowing for files embedded in a .war file).
     * - If none of those find the file, null will be returned.
     * </pre>
     *
     * @param filterConfig the Filter's configuration, used to access the {@link ServletContext}.
     * @param configFilePath path of the config file to load.
     * @return the root element of the config file, or null if the file was not found.
     * @throws ServletException if the config file cannot be parsed.
     */
    protected Element loadConfigXml(FilterConfig filterConfig, String configFilePath) throws ServletException {
        try {
            DocumentBuilder documentBuilder = Xml.getSecureDocumentBuilder();

            ServletContext servletContext = filterConfig.getServletContext();
            xmlConfigFile = loadFile(servletContext, configFilePath);
            // Tomcat's getRealPath() maps even an absolute file system path under the web-app
            // root, returning a path that does not exist rather than null.
            File absoluteFile = new File(configFilePath);
            // A web-app path has a real path when the web-app is unpacked; with none (a packed WAR,
            // or a classpath: file) the file is read through the ServletContext or class loader
            // and cannot change, unless the path names an existing file on disk.
            configFileOnDisk = xmlConfigFile != null || (absoluteFile.isAbsolute() && absoluteFile.exists());
            if (xmlConfigFile == null
                    || (!xmlConfigFile.canRead() && absoluteFile.isAbsolute() && absoluteFile.canRead())) {
                xmlConfigFile = absoluteFile;
            }
            // Record the timestamp even when the file is missing (0), so that a deleted file
            // triggers one reload rather than a reload on every request.
            timestampOfXmlFileAtLastLoad = xmlConfigFile.lastModified();

            if (xmlConfigFile.canRead()) {
                try {
                    logger.config("Loading SiteMesh 3 config file: " + xmlConfigFile.getAbsolutePath());
                    Document document = documentBuilder.parse(xmlConfigFile);
                    return document.getDocumentElement();
                } catch (SAXException e) {
                    throw new ServletException("Could not parse " + xmlConfigFile.getAbsolutePath(), e);
                }
            } else {
                InputStream stream = loadStream(servletContext, configFilePath);
                if (stream == null) {
                    String message = "No config file present - using defaults and init-params. Tried: "
                            + xmlConfigFile.getAbsolutePath() + " and ServletContext:" + configFilePath;
                    if (CONFIG_FILE_DEFAULT.equals(configFilePath)) {
                        logger.config(message); // optional: SiteMesh works without one
                    } else {
                        logger.warning(message); // a config file was named, so it was expected
                    }
                    return null;
                }
                try {
                    logger.config("Loading SiteMesh 3 config file from ServletContext " + configFilePath);
                    Document document = documentBuilder.parse(stream);
                    return document.getDocumentElement();
                } catch (SAXException e) {
                    throw new ServletException("Could not parse " + configFilePath + " (loaded by ServletContext)", e);
                } finally {
                    stream.close();
                }
            }

        } catch (IOException e) {
            throw new ServletException(e);
        } catch (ParserConfigurationException e) {
            throw new ServletException("Could not initialize DOM parser", e);
        }
    }

    /**
     * Rebuild and redeploy the underlying filter if auto reloading is enabled and the
     * config file has changed.
     *
     * <p>When auto reloading is enabled, a background thread calls this every
     * {@link #getAutoReloadCheckInterval()} milliseconds; requests do not. It can also be
     * called directly, e.g. to pick up a change straight away. If the new configuration
     * fails to load, the deployed filter is kept.</p>
     *
     * @throws ServletException if the new configuration cannot be loaded.
     */
    protected void reloadIfNecessary() throws ServletException {
        if (!autoReload) {
            return;
        }
        synchronized (reloadLock) {
            if (reloadRequired()) {
                deployNewFilter(setup());
            }
        }
    }

    /**
     * Initialize and switch to a new underlying filter, destroying the old one (if any). Requests
     * already running in the old filter finish there. If {@link #destroy()} has been called, the
     * new filter is destroyed instead of being deployed.
     *
     * @param newFilter the filter to deploy. Must not be null.
     * @throws ServletException if newFilter is null or fails to initialize.
     */
    protected void deployNewFilter(Filter newFilter) throws ServletException {
        if (newFilter == null) {
            throw new ServletException("Cannot deploy null filter");
        }
        newFilter.init(filterConfig);
        Filter oldFilter;
        synchronized (configLock) {
            if (destroyed) {
                oldFilter = newFilter;
            } else {
                oldFilter = filter;
                filter = newFilter;
            }
        }
        if (oldFilter != null) {
            oldFilter.destroy();
        }
    }

    /**
     * @return the {@link ContentProcessor} used by the deployed filter.
     */
    public ContentProcessor getContentProcessor() {
        return ((SiteMeshFilter) filter).getContentProcessor();
    }

    /**
     * @return the {@link DecoratorSelector} used by the deployed filter.
     */
    public DecoratorSelector<WebAppContext> getDecoratorSelector() {
        return ((SiteMeshFilter) filter).getDecoratorSelector();
    }

    /**
     * Callback interface allowing custom configuration to be supplied as a lambda
     * to {@link #create(CustomConfiguration)}.
     */
    public interface CustomConfiguration {
        /**
         * Apply custom configuration after the default configuration mechanisms.
         *
         * @param builder builder used to configure the filter.
         */
        void applyCustomConfiguration(SiteMeshFilterBuilder builder);
    }

    /**
     * Create a filter that applies the given custom configuration after the default
     * configuration mechanisms.
     *
     * @param config the custom configuration to apply.
     * @return a new filter instance.
     */
    public static ConfigurableSiteMeshFilter create(CustomConfiguration config) {
        return new ConfigurableSiteMeshFilter() {
            @Override
            protected void applyCustomConfiguration(SiteMeshFilterBuilder builder) {
                config.applyCustomConfiguration(builder);
            }
        };
    }

}
    