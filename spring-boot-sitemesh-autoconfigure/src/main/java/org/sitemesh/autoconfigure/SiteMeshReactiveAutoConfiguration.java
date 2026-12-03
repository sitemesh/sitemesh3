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
package org.sitemesh.autoconfigure;

import java.util.ArrayList;
import java.util.List;

import org.sitemesh.DecoratorSelector;
import org.sitemesh.SiteMeshContext;
import org.sitemesh.content.ContentProcessor;
import org.sitemesh.webflux.SiteMeshDelegatingReactiveViewResolver;
import org.sitemesh.webflux.SiteMeshReactiveViewResolver;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.web.WebProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

/**
 * Auto-configuration for Spring WebFlux applications: registers a
 * {@link SiteMeshDelegatingReactiveViewResolver} that decorates the HTML views
 * every other view resolver resolves.
 *
 * <p>WebFlux has only the view-resolver integration, so this applies unless
 * {@code sitemesh.integration} selects the servlet filter. Decorator paths
 * starting with {@code /} are read from Spring Boot's static resource locations
 * ({@code spring.web.resources.static-locations}, {@code classpath:/static/}
 * and its siblings by default), so the default {@code /decorators/} prefix finds
 * {@code src/main/resources/static/decorators/}, as it does in a Spring MVC
 * application. Other decorator names resolve as views.</p>
 *
 * <p>The {@code contentProcessor} and {@code decoratorSelector} beans can be
 * replaced by defining beans of the same names, and the resolver by defining a
 * {@link SiteMeshReactiveViewResolver} bean.</p>
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
@ConditionalOnSiteMeshIntegration(SiteMeshProperties.Integration.VIEW_RESOLVER)
@ConditionalOnClass(SiteMeshDelegatingReactiveViewResolver.class)
@EnableConfigurationProperties({ SiteMeshProperties.class, WebProperties.class })
public class SiteMeshReactiveAutoConfiguration {

    private final SiteMeshProperties properties;

    /**
     * @param properties the bound {@code sitemesh.*} properties
     */
    public SiteMeshReactiveAutoConfiguration(SiteMeshProperties properties) {
        this.properties = properties;
    }

    /**
     * @return the content processor built from {@code sitemesh.decorator.*}
     */
    @Bean
    @ConditionalOnMissingBean(name = "contentProcessor")
    public ContentProcessor contentProcessor() {
        return new DecoratorComponentsFactory(properties.getDecorator()).buildContentProcessor();
    }

    /**
     * @return the decorator selector built from {@code sitemesh.decorator.*}
     */
    @Bean
    @ConditionalOnMissingBean(name = "decoratorSelector")
    public DecoratorSelector<SiteMeshContext> decoratorSelector() {
        return new DecoratorComponentsFactory(properties.getDecorator())
                .<SiteMeshContext>buildDecoratorSelector();
    }

    /**
     * @param contentProcessor the content processor
     * @param decoratorSelector the decorator selector
     * @param webProperties Spring Boot's web properties, for the static resource locations
     * @param resourceLoader resolves the static resource locations
     * @return the resolver that decorates WebFlux views
     */
    @Bean
    @ConditionalOnMissingBean(SiteMeshReactiveViewResolver.class)
    public SiteMeshDelegatingReactiveViewResolver siteMeshReactiveViewResolver(
            ContentProcessor contentProcessor,
            DecoratorSelector<SiteMeshContext> decoratorSelector,
            WebProperties webProperties,
            ResourceLoader resourceLoader) {
        SiteMeshDelegatingReactiveViewResolver resolver =
                new SiteMeshDelegatingReactiveViewResolver(contentProcessor, decoratorSelector);
        resolver.setIncludeErrorPages(properties.isIncludeErrorPages());
        resolver.setDecoratableMediaTypes(properties.getViewResolver().getDecoratableMediaTypes());
        if (properties.getDecorator().getExclusions() != null) {
            resolver.setExcludedPaths(properties.getDecorator().getExclusions());
        }
        List<Resource> locations = new ArrayList<>();
        for (String location : webProperties.getResources().getStaticLocations()) {
            locations.add(resourceLoader.getResource(location.endsWith("/") ? location : location + "/"));
        }
        resolver.setStaticLocations(locations);
        return resolver;
    }
}
