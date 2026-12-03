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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.Test;
import org.sitemesh.webflux.SiteMeshDelegatingReactiveViewResolver;
import org.sitemesh.webflux.SiteMeshReactiveViewResolver;
import org.sitemesh.webmvc.SiteMeshDelegatingViewResolver;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;

public class SiteMeshReactiveAutoConfigurationTest {

    private static final AutoConfigurations ALL = AutoConfigurations.of(
            SiteMeshAutoConfiguration.class,
            SiteMeshViewResolverAutoConfiguration.class,
            SiteMeshReactiveAutoConfiguration.class);

    private final ReactiveWebApplicationContextRunner reactive = new ReactiveWebApplicationContextRunner()
            .withConfiguration(ALL)
            // A WebFlux application has neither the servlet API nor Spring MVC.
            .withClassLoader(new FilteredClassLoader("jakarta.servlet.", "org.springframework.web.servlet."));

    @Test
    public void registersTheDelegatingReactiveResolverInAWebFluxApplication() {
        reactive.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(SiteMeshDelegatingReactiveViewResolver.class);
            assertThat(context).hasBean("contentProcessor").hasBean("decoratorSelector");
            assertThat(context).doesNotHaveBean("sitemesh");

            SiteMeshDelegatingReactiveViewResolver resolver =
                    context.getBean(SiteMeshDelegatingReactiveViewResolver.class);
            assertThat(resolver.isIncludeErrorPages()).isTrue();
            assertThat(resolver.isDecoratable(MediaType.TEXT_HTML)).isTrue();
            assertThat(resolver.getStaticLocations()).extracting(Resource::getDescription)
                    .contains(new ClassPathResource("static/").getDescription());
        });
    }

    @Test
    public void appliesTheSiteMeshProperties() {
        reactive.withPropertyValues(
                        "sitemesh.include-error-pages=false",
                        "sitemesh.view-resolver.decoratable-media-types=application/xhtml+xml",
                        "spring.web.resources.static-locations=classpath:/public-site",
                        "sitemesh.decorator.exclusions=/stream/*")
                .run(context -> {
                    SiteMeshReactiveViewResolver resolver = context.getBean(SiteMeshReactiveViewResolver.class);
                    assertThat(resolver.isIncludeErrorPages()).isFalse();
                    assertThat(resolver.isDecoratable(MediaType.TEXT_HTML)).isFalse();
                    assertThat(resolver.isDecoratable(MediaType.APPLICATION_XHTML_XML)).isTrue();
                    assertThat(resolver.getStaticLocations()).extracting(Resource::getDescription)
                            .containsExactly(new ClassPathResource("public-site/").getDescription());
                    assertThat(resolver.isExcluded(org.springframework.mock.web.server.MockServerWebExchange.from(
                            org.springframework.mock.http.server.reactive.MockServerHttpRequest.get("/stream/news"))))
                            .isTrue();
                    assertThat(resolver.isExcluded(org.springframework.mock.web.server.MockServerWebExchange.from(
                            org.springframework.mock.http.server.reactive.MockServerHttpRequest.get("/news"))))
                            .isFalse();
                });
    }

    @Test
    public void selectsDecoratorsByExchangeAttributeWhenConfigured() {
        reactive.withPropertyValues("sitemesh.decorator.attribute=layout")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean("decoratorSelector"))
                            .isInstanceOf(org.sitemesh.config.RequestAttributeDecoratorSelector.class);
                });
    }

    @Test
    public void backsOffForAResolverTheApplicationDefines() {
        reactive.withBean("myResolver", SiteMeshReactiveViewResolver.class,
                        () -> new SiteMeshReactiveViewResolver((name, locale) -> reactor.core.publisher.Mono.empty(),
                                null, null))
                .run(context -> {
                    assertThat(context).hasSingleBean(SiteMeshReactiveViewResolver.class);
                    assertThat(context).doesNotHaveBean(SiteMeshDelegatingReactiveViewResolver.class);
                });
    }

    @Test
    public void staysOutWhenTheFilterIntegrationIsSelected() {
        reactive.withPropertyValues("sitemesh.integration=filter")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(SiteMeshReactiveViewResolver.class);
                    assertThat(context).doesNotHaveBean("sitemesh");
                });
    }

    @Test
    public void staysOutOfASpringMvcApplication() {
        new WebApplicationContextRunner()
                .withConfiguration(ALL)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(SiteMeshDelegatingViewResolver.class);
                    assertThat(context).doesNotHaveBean(SiteMeshReactiveViewResolver.class);
                });
    }

    @Test
    public void decoratableMediaTypesDefaultToTheHtmlFamily() {
        reactive.run(context -> assertThat(context.getBean(SiteMeshReactiveViewResolver.class)
                .getDecoratableMediaTypes()).isEqualTo(java.util.Set.copyOf(
                        List.of("text/html", "application/xhtml+xml"))));
    }
}
