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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.sitemesh.DecoratorSelector;
import org.sitemesh.SiteMeshContext;
import org.sitemesh.content.ContentProcessor;
import org.springframework.beans.factory.BeanFactoryUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.web.reactive.result.view.View;
import org.springframework.web.reactive.result.view.ViewResolver;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * A {@link SiteMeshReactiveViewResolver} that delegates to every other
 * {@link ViewResolver} bean in the application context, in their order, and
 * decorates the first view any of them resolves.
 *
 * <p>Registered at {@code Ordered.HIGHEST_PRECEDENCE + 1}, it answers before
 * the resolvers it delegates to, so the view that would have rendered without
 * SiteMesh is the one decorated. No resolver bean is replaced or changed. This
 * is what {@code spring-boot-starter-sitemesh-webflux} registers.</p>
 */
public class SiteMeshDelegatingReactiveViewResolver extends SiteMeshReactiveViewResolver
        implements ApplicationContextAware {

    private final DelegateChain chain;

    /**
     * @param contentProcessor parses pages and decorators into content properties
     * @param decoratorSelector selects the decorators for a page
     */
    public SiteMeshDelegatingReactiveViewResolver(ContentProcessor contentProcessor,
                                                  DecoratorSelector<SiteMeshContext> decoratorSelector) {
        this(new DelegateChain(), contentProcessor, decoratorSelector);
    }

    private SiteMeshDelegatingReactiveViewResolver(DelegateChain chain,
                                                   ContentProcessor contentProcessor,
                                                   DecoratorSelector<SiteMeshContext> decoratorSelector) {
        super(chain, contentProcessor, decoratorSelector);
        this.chain = chain;
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        chain.applicationContext = applicationContext;
    }

    /**
     * @return the resolvers this one delegates to, in order
     */
    public List<ViewResolver> getDelegates() {
        return chain.delegates();
    }

    private static final class DelegateChain implements ViewResolver {

        private static final Log log = LogFactory.getLog(SiteMeshDelegatingReactiveViewResolver.class);

        private ApplicationContext applicationContext;
        private volatile List<ViewResolver> delegates;

        @Override
        public Mono<View> resolveViewName(String viewName, Locale locale) {
            return Flux.fromIterable(delegates())
                    .concatMap(resolver -> resolver.resolveViewName(viewName, locale))
                    .next();
        }

        private List<ViewResolver> delegates() {
            List<ViewResolver> resolved = delegates;
            if (resolved == null) {
                synchronized (this) {
                    resolved = delegates;
                    if (resolved == null) {
                        resolved = collectDelegates();
                        delegates = resolved;
                    }
                }
            }
            return resolved;
        }

        private List<ViewResolver> collectDelegates() {
            if (applicationContext == null) {
                throw new IllegalStateException("No ApplicationContext supplied - register "
                        + "SiteMeshDelegatingReactiveViewResolver as a Spring bean or call setApplicationContext()");
            }
            List<ViewResolver> collected = new ArrayList<>();
            for (ViewResolver candidate : BeanFactoryUtils.beansOfTypeIncludingAncestors(
                    applicationContext, ViewResolver.class, true, false).values()) {
                // Skip SiteMesh resolvers (this one included): delegating to
                // them would decorate twice or recurse.
                if (!(candidate instanceof SiteMeshReactiveViewResolver)) {
                    collected.add(candidate);
                }
            }
            AnnotationAwareOrderComparator.sort(collected);
            if (collected.isEmpty()) {
                log.warn("SiteMesh found no WebFlux ViewResolver beans to delegate to - no views will be "
                        + "decorated. Check that a template engine (Thymeleaf, FreeMarker, ...) is configured.");
            }
            return Collections.unmodifiableList(collected);
        }
    }
}
