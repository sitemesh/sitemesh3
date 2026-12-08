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
package org.sitemesh.webflux;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.Charset;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.sitemesh.BaseSiteMeshContext;
import org.sitemesh.RequestAttributeSource;
import org.sitemesh.SiteMeshContext;
import org.sitemesh.config.DecoratorViewNames;
import org.sitemesh.content.Content;
import org.sitemesh.content.ContentProcessor;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.server.PathContainer;
import org.springframework.web.reactive.resource.ResourceHandlerUtils;
import org.springframework.web.reactive.result.view.View;
import org.springframework.web.reactive.result.view.ViewResolver;
import org.springframework.web.server.ServerWebExchange;

/**
 * The {@link SiteMeshContext} for one WebFlux request: it renders the decorators
 * a page is merged into.
 *
 * <p>A decorator path starting with {@code /} names a static file, looked up in
 * the configured static locations ({@code classpath:/static/} by default), the
 * way a servlet container serves {@code /decorators/main.html}. Any other name
 * is a view name, resolved through the {@link ViewResolver} the page itself was
 * resolved with and rendered with the page's model, so decorator templates can
 * use the same model attributes the page does.</p>
 *
 * <p>Rendering a decorator blocks until the view has written its output, because
 * {@link BaseSiteMeshContext} merges content synchronously (an inline
 * {@code <sitemesh:decorate>} decorates in the middle of parsing a page).
 * {@link SiteMeshReactiveView} therefore runs every merge on a scheduler that
 * allows blocking, never on an event-loop thread.</p>
 *
 * <p>While a decorator renders, the page's {@link Content} and this context are
 * exchange attributes under {@link #CONTENT_KEY} and {@link #CONTEXT_KEY}.</p>
 */
public class SiteMeshReactiveContext extends BaseSiteMeshContext implements RequestAttributeSource {

    /**
     * Exchange attribute holding the {@link Content} being merged while a decorator renders.
     */
    public static final String CONTENT_KEY = Content.class.getName();

    /**
     * Exchange attribute holding this context while a decorator renders.
     */
    public static final String CONTEXT_KEY = SiteMeshContext.class.getName();

    private final ServerWebExchange exchange;
    private final Map<String, ?> model;
    private final MediaType contentType;
    private final Charset charset;
    private final ViewResolver viewResolver;
    private final List<Resource> staticLocations;
    private Duration decoratorTimeout = Duration.ofSeconds(30);

    /**
     * @param exchange the current exchange; decorators render against it, with their body captured
     * @param model the page's model, passed on to decorator views
     * @param contentType the content type of the page being decorated
     * @param charset the charset the page was rendered in, used to read decorator output
     * @param contentProcessor parses decorator output
     * @param viewResolver resolves decorator names that do not start with {@code /}
     * @param staticLocations where decorator paths starting with {@code /} are looked up, in order
     */
    public SiteMeshReactiveContext(ServerWebExchange exchange,
                                   Map<String, ?> model,
                                   MediaType contentType,
                                   Charset charset,
                                   ContentProcessor contentProcessor,
                                   ViewResolver viewResolver,
                                   List<Resource> staticLocations) {
        super(contentProcessor);
        this.exchange = exchange;
        this.model = model;
        this.contentType = contentType;
        this.charset = charset;
        this.viewResolver = viewResolver;
        this.staticLocations = List.copyOf(staticLocations);
    }

    /**
     * @return the request path within the application, decoded and without {@code ;} parameters,
     *         which decorator mappings match against
     */
    @Override
    public String getPath() {
        return matchablePath(exchange);
    }

    /**
     * The request path within the application, decoded and without {@code ;} parameters, as the
     * servlet filter matches it and as routing sees it: {@code /adm%69n;v=1/x} is {@code /admin/x}.
     * Decorator mappings and exclusions are both matched against it.
     *
     * @param exchange the current exchange
     * @return the path to match
     */
    static String matchablePath(ServerWebExchange exchange) {
        StringBuilder path = new StringBuilder();
        for (PathContainer.Element element : exchange.getRequest().getPath().pathWithinApplication().elements()) {
            path.append(element instanceof PathContainer.PathSegment segment ? segment.valueToMatch() : element.value());
        }
        return path.toString();
    }

    /**
     * @param name the attribute name
     * @return the exchange attribute of that name, or {@code null}
     */
    @Override
    public Object getRequestAttribute(String name) {
        return exchange.getAttribute(name);
    }

    /**
     * @param decoratorTimeout how long a decorator view may take to resolve and render
     */
    public void setDecoratorTimeout(Duration decoratorTimeout) {
        this.decoratorTimeout = decoratorTimeout;
    }

    /**
     * @return the current exchange
     */
    public ServerWebExchange getExchange() {
        return exchange;
    }

    /**
     * @return the content type of the page being decorated
     */
    public MediaType getContentType() {
        return contentType;
    }

    /**
     * @return the charset the page was rendered in
     */
    public Charset getCharset() {
        return charset;
    }

    @Override
    protected void decorate(String decoratorPath, Content content, Writer out) throws IOException {
        Map<String, Object> attributes = exchange.getAttributes();
        Object previousContent = attributes.get(CONTENT_KEY);
        Object previousContext = attributes.get(CONTEXT_KEY);
        attributes.put(CONTENT_KEY, content);
        attributes.put(CONTEXT_KEY, this);
        try {
            if (decoratorPath.startsWith("/")) {
                out.write(readStaticDecorator(decoratorPath));
            } else {
                out.write(renderDecoratorView(decoratorPath));
            }
        } finally {
            restore(attributes, CONTENT_KEY, previousContent);
            restore(attributes, CONTEXT_KEY, previousContext);
        }
    }

    /**
     * Read a static decorator file.
     *
     * @param path the decorator path, starting with {@code /}
     * @return the file's content
     * @throws IOException if no static location holds the file, or it cannot be read
     */
    protected String readStaticDecorator(String path) throws IOException {
        // Apply the checks Spring's own static resource handling applies: no
        // "..", no URL-like or encoded paths, and the resolved file must still be
        // under its location (compared as cleaned paths; a symbolic link inside a
        // location is followed). The path must also pass the check the servlet
        // integrations apply.
        if (!DecoratorViewNames.isSafePath(path)) {
            throw new FileNotFoundException("Refusing SiteMesh decorator path '" + path
                    + "': it may not contain '..' segments, '%', ';' or '\\'");
        }
        String relative = ResourceHandlerUtils.normalizeInputPath(path.substring(1));
        if (relative.isEmpty() || relative.indexOf('%') >= 0
                || ResourceHandlerUtils.shouldIgnoreInputPath(relative)
                || ResourceHandlerUtils.isInvalidPath(relative)) {
            throw new FileNotFoundException("Not a valid SiteMesh decorator path: " + path);
        }
        for (Resource location : staticLocations) {
            Resource resource = ResourceHandlerUtils.createRelativeResource(location, relative);
            if (resource.exists() && resource.isReadable()
                    && ResourceHandlerUtils.isResourceUnderLocation(location, resource)) {
                return resource.getContentAsString(charset);
            }
        }
        throw new FileNotFoundException("SiteMesh decorator " + path + " not found in " + staticLocations);
    }

    /**
     * Resolve and render a decorator view, blocking until it has written its output.
     *
     * @param viewName the decorator's view name
     * @return what the view wrote
     * @throws IOException if no view resolves for the name
     */
    protected String renderDecoratorView(String viewName) throws IOException {
        // Resolve only plain view names: no resolver prefixes
        // (redirect:, forward:) and template expressions.
        if (!DecoratorViewNames.isSafe(viewName)) {
            throw new FileNotFoundException("Refusing SiteMesh decorator name '" + viewName
                    + "': not a plain view name");
        }
        Locale locale = exchange.getLocaleContext().getLocale();
        View view = viewResolver.resolveViewName(viewName, locale != null ? locale : Locale.getDefault())
                .block(decoratorTimeout);
        if (view == null) {
            throw new FileNotFoundException("No view found for SiteMesh decorator '" + viewName + "'");
        }
        if (view.isRedirectView()) {
            throw new FileNotFoundException("SiteMesh decorator '" + viewName + "' resolved to a redirect");
        }
        CapturingServerHttpResponse capture = new CapturingServerHttpResponse(exchange.getResponse(), getSizeHint());
        ServerWebExchange decoratorExchange = exchange.mutate().response(capture).build();
        view.render(model, contentType, decoratorExchange).block(decoratorTimeout);
        return new String(capture.getBody(), charset);
    }

    private static void restore(Map<String, Object> attributes, String key, Object previous) {
        if (previous == null) {
            attributes.remove(key);
        } else {
            attributes.put(key, previous);
        }
    }
}
