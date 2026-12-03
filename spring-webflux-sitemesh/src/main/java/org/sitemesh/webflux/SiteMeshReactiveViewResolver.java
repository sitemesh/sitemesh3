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

import java.nio.charset.Charset;
import java.time.Duration;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.sitemesh.DecoratorSelector;
import org.sitemesh.SiteMeshContext;
import org.sitemesh.config.PathMapper;
import org.sitemesh.content.ContentProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.server.PathContainer;
import org.springframework.web.reactive.result.view.View;
import org.springframework.web.reactive.result.view.ViewResolver;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

/**
 * A WebFlux {@link ViewResolver} that wraps another resolver and decorates the
 * HTML views it resolves with SiteMesh.
 *
 * <p>Register it with the views it should decorate:</p>
 *
 * <pre>
 * public void configureViewResolvers(ViewResolverRegistry registry) {
 *     FreeMarkerViewResolver freeMarker = new FreeMarkerViewResolver("", ".ftl");
 *     registry.viewResolver(new SiteMeshReactiveViewResolver(freeMarker, contentProcessor, decoratorSelector));
 * }
 * </pre>
 *
 * <p>The wrapped resolver also resolves decorator names that do not start with
 * {@code /}; see {@link SiteMeshReactiveContext} for how decorators are found.
 * With Spring Boot, use {@code spring-boot-starter-sitemesh-webflux}, which
 * registers a {@link SiteMeshDelegatingReactiveViewResolver} in front of every
 * view resolver instead.</p>
 *
 * <p>A resolved view is decorated when it supports an HTML media type (by
 * default {@code text/html} or {@code application/xhtml+xml}) or declares no
 * media type at all. Redirect views and every other representation pass through
 * untouched.</p>
 */
public class SiteMeshReactiveViewResolver implements ViewResolver, Ordered {

    private static final Set<String> DEFAULT_DECORATABLE_MEDIA_TYPES = Set.of("text/html", "application/xhtml+xml");

    private final ViewResolver delegate;
    private final ContentProcessor contentProcessor;
    private final DecoratorSelector<SiteMeshContext> decoratorSelector;

    private Set<String> decoratableMediaTypes = DEFAULT_DECORATABLE_MEDIA_TYPES;
    private boolean includeErrorPages = true;
    private List<Resource> staticLocations = List.of(new ClassPathResource("static/"));
    private Scheduler scheduler = Schedulers.boundedElastic();
    private int initialBufferSize = 8 * 1024;
    private int order = Ordered.HIGHEST_PRECEDENCE + 1;
    private PathMapper<Boolean> excludedPaths = new PathMapper<>();
    private Duration decoratorTimeout = Duration.ofSeconds(30);

    /**
     * @param delegate resolves the views to decorate, and decorator view names
     * @param contentProcessor parses pages and decorators into content properties
     * @param decoratorSelector selects the decorators for a page
     */
    public SiteMeshReactiveViewResolver(ViewResolver delegate,
                                        ContentProcessor contentProcessor,
                                        DecoratorSelector<SiteMeshContext> decoratorSelector) {
        this.delegate = delegate;
        this.contentProcessor = contentProcessor;
        this.decoratorSelector = decoratorSelector;
    }

    @Override
    public Mono<View> resolveViewName(String viewName, Locale locale) {
        return delegate.resolveViewName(viewName, locale).map(this::decorate);
    }

    /**
     * Wrap a view so that its output is decorated, unless it is a redirect,
     * already decorated, or not HTML.
     *
     * @param view the view to wrap
     * @return the decorating view, or {@code view} itself if it is not decorated
     */
    public View decorate(View view) {
        if (view == null || view instanceof SiteMeshReactiveView || view.isRedirectView() || !isDecoratable(view)) {
            return view;
        }
        return new SiteMeshReactiveView(view, this);
    }

    /**
     * @param view a resolved view
     * @return whether the view declares no media type, or a decoratable one
     */
    protected boolean isDecoratable(View view) {
        List<MediaType> types = view.getSupportedMediaTypes();
        if (types == null || types.isEmpty()) {
            return true;
        }
        for (MediaType type : types) {
            if (isDecoratable(type)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param mediaType a content type
     * @return whether a page of this type is decorated
     */
    public boolean isDecoratable(MediaType mediaType) {
        String type = (mediaType.getType() + "/" + mediaType.getSubtype()).toLowerCase(Locale.ROOT);
        return decoratableMediaTypes.contains(type);
    }

    /**
     * Create the context a page is merged in. Override to supply a custom context.
     *
     * @param exchange the current exchange
     * @param model the page's model
     * @param contentType the page's content type
     * @param charset the page's charset
     * @return the context
     */
    protected SiteMeshReactiveContext createContext(ServerWebExchange exchange, Map<String, ?> model,
                                                    MediaType contentType, Charset charset) {
        SiteMeshReactiveContext context = new SiteMeshReactiveContext(exchange, model, contentType, charset,
                contentProcessor, getDecoratorViewResolver(), staticLocations);
        context.setDecoratorTimeout(decoratorTimeout);
        return context;
    }

    /**
     * @return the resolver decorator view names are resolved through: the wrapped resolver
     */
    protected ViewResolver getDecoratorViewResolver() {
        return delegate;
    }

    /**
     * @return the content processor
     */
    public ContentProcessor getContentProcessor() {
        return contentProcessor;
    }

    /**
     * @return the decorator selector
     */
    public DecoratorSelector<SiteMeshContext> getDecoratorSelector() {
        return decoratorSelector;
    }

    /**
     * @return the media types (type/subtype, lower case) whose pages are decorated
     */
    public Set<String> getDecoratableMediaTypes() {
        return decoratableMediaTypes;
    }

    /**
     * Set the media types whose pages are decorated. Parameters such as
     * {@code charset} are ignored.
     *
     * @param decoratableMediaTypes the media types; must not be empty
     */
    public void setDecoratableMediaTypes(Collection<String> decoratableMediaTypes) {
        if (decoratableMediaTypes == null || decoratableMediaTypes.isEmpty()) {
            throw new IllegalArgumentException("decoratableMediaTypes must not be null or empty");
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String mediaType : decoratableMediaTypes) {
            MediaType parsed = MediaType.parseMediaType(mediaType);
            normalized.add((parsed.getType() + "/" + parsed.getSubtype()).toLowerCase(Locale.ROOT));
        }
        this.decoratableMediaTypes = Collections.unmodifiableSet(normalized);
    }

    /**
     * @return whether pages that set an error status (400 or above) are decorated
     */
    public boolean isIncludeErrorPages() {
        return includeErrorPages;
    }

    /**
     * @param includeErrorPages whether pages that set an error status (400 or
     *                          above) are decorated; {@code true} by default
     */
    public void setIncludeErrorPages(boolean includeErrorPages) {
        this.includeErrorPages = includeErrorPages;
    }

    /**
     * @return where decorator paths starting with {@code /} are looked up
     */
    public List<Resource> getStaticLocations() {
        return staticLocations;
    }

    /**
     * Set where decorator paths starting with {@code /} are looked up, in
     * order. Each location is a directory resource, e.g.
     * {@code new ClassPathResource("static/")}; the default is
     * {@code classpath:/static/}.
     *
     * @param staticLocations the locations
     */
    public void setStaticLocations(List<Resource> staticLocations) {
        this.staticLocations = List.copyOf(staticLocations);
    }

    /**
     * @return the scheduler pages are merged into their decorators on
     */
    public Scheduler getScheduler() {
        return scheduler;
    }

    /**
     * Set the scheduler pages are merged into their decorators on. It must
     * allow blocking, since rendering a decorator view blocks; the default is
     * {@link Schedulers#boundedElastic()}.
     *
     * @param scheduler the scheduler
     */
    public void setScheduler(Scheduler scheduler) {
        this.scheduler = scheduler;
    }

    /**
     * @return the initial size, in bytes, of the buffer a page is rendered into
     */
    public int getInitialBufferSize() {
        return initialBufferSize;
    }

    /**
     * @param initialBufferSize the initial size, in bytes, of the buffer a page
     *                          is rendered into; it grows as needed
     */
    public void setInitialBufferSize(int initialBufferSize) {
        this.initialBufferSize = initialBufferSize;
    }

    /**
     * Set request paths whose pages are never decorated, in the patterns
     * {@link PathMapper} accepts (e.g. {@code /stream/*}). A decorated HTML
     * page is held in memory until its render completes, so exclude any page
     * that streams HTML.
     *
     * @param paths the excluded paths, matched against the decoded path within
     *              the application, without {@code ;} parameters
     */
    public void setExcludedPaths(Collection<String> paths) {
        PathMapper<Boolean> mapper = new PathMapper<>();
        for (String path : paths) {
            mapper.put(path, Boolean.TRUE);
        }
        this.excludedPaths = mapper;
    }

    /**
     * @param exchange the current exchange
     * @return whether the request path is excluded from decoration
     */
    public boolean isExcluded(ServerWebExchange exchange) {
        // Decoded, as the servlet filter matches it and as routing sees it: /str%65am is /stream.
        StringBuilder path = new StringBuilder();
        for (PathContainer.Element element : exchange.getRequest().getPath().pathWithinApplication().elements()) {
            path.append(element instanceof PathContainer.PathSegment segment ? segment.valueToMatch() : element.value());
        }
        return excludedPaths.get(path.toString()) != null;
    }

    /**
     * @return how long a decorator view may take to render
     */
    public Duration getDecoratorTimeout() {
        return decoratorTimeout;
    }

    /**
     * Set how long a decorator view may take to render before the request
     * fails; a merge holds a scheduler thread while it waits. 30 seconds by default.
     *
     * @param decoratorTimeout the timeout
     */
    public void setDecoratorTimeout(Duration decoratorTimeout) {
        this.decoratorTimeout = decoratorTimeout;
    }

    @Override
    public int getOrder() {
        return order;
    }

    /**
     * @param order this resolver's order; {@code Ordered.HIGHEST_PRECEDENCE + 1} by default
     */
    public void setOrder(int order) {
        this.order = order;
    }
}
