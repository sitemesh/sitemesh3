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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.FileNotFoundException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.sitemesh.SiteMeshContext;
import org.sitemesh.config.MetaTagBasedDecoratorSelector;
import org.sitemesh.content.ContentProcessor;
import org.sitemesh.content.tagrules.TagBasedContentProcessor;
import org.sitemesh.content.tagrules.decorate.DecoratorTagRuleBundle;
import org.sitemesh.content.tagrules.html.CoreHtmlTagRuleBundle;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.reactive.result.view.RedirectView;
import org.springframework.web.reactive.result.view.View;
import org.springframework.web.reactive.result.view.ViewResolver;
import org.springframework.web.reactive.result.view.freemarker.FreeMarkerConfigurer;
import org.springframework.web.reactive.result.view.freemarker.FreeMarkerViewResolver;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

public class SiteMeshReactiveViewResolverTest {

    private GenericApplicationContext applicationContext;
    private FreeMarkerViewResolver freeMarker;
    private MetaTagBasedDecoratorSelector<SiteMeshContext> selector;
    private ContentProcessor contentProcessor;
    private SiteMeshReactiveViewResolver resolver;

    @Before
    public void setUp() {
        applicationContext = new GenericApplicationContext();
        applicationContext.registerBean(FreeMarkerConfigurer.class, () -> {
            FreeMarkerConfigurer configurer = new FreeMarkerConfigurer();
            configurer.setTemplateLoaderPath("classpath:/templates/");
            Properties settings = new Properties();
            settings.setProperty("default_encoding", "UTF-8");
            configurer.setFreemarkerSettings(settings);
            return configurer;
        });
        applicationContext.registerBean(FreeMarkerViewResolver.class, () -> new FreeMarkerViewResolver("", ".ftl"));
        applicationContext.refresh();
        freeMarker = applicationContext.getBean(FreeMarkerViewResolver.class);

        selector = new MetaTagBasedDecoratorSelector<>();
        contentProcessor = new TagBasedContentProcessor(new CoreHtmlTagRuleBundle(), new DecoratorTagRuleBundle());
        resolver = new SiteMeshReactiveViewResolver(freeMarker, contentProcessor, selector);
        resolver.setStaticLocations(List.of(new ClassPathResource("site/")));
    }

    @After
    public void tearDown() {
        applicationContext.close();
    }

    @Test
    public void decoratesWithADecoratorView() {
        String body = render(resolver, "hello", model("decorator", "decorators/layout"));

        assertEquals("<html><head><title>Site: Hello Ann</title></head><body>"
                + "<header>Signed in as Ann</header><main><p>Hi Ann.</p></main></body></html>", body.trim());
    }

    @Test
    public void decoratesWithAStaticDecorator() {
        String body = render(resolver, "hello", model("decorator", "/decorators/static.html"));

        assertTrue(body, body.contains("<title>Static: Hello Ann</title>"));
        assertTrue(body, body.contains("<nav>static nav – ✓</nav><p>Hi Ann.</p>"));
    }

    @Test
    public void appliesAChainOfDecoratorsInOrder() {
        String body = render(resolver, "hello", model("decorator", "decorators/layout, decorators/outer"));

        assertTrue(body, body.contains("<title>Site: Hello Ann</title>"));
        assertTrue(body, body.contains("<div class=\"outer\"><header>Signed in as Ann</header>"));
    }

    @Test
    public void appliesThePathMappingWhenThePageNamesNoDecorator() {
        selector.put("/*", "decorators/outer");

        String body = render(resolver, "hello", model());

        assertTrue(body, body.contains("<div class=\"outer\"><p>Hi Ann.</p></div>"));
    }

    @Test
    public void leavesAPageWithNoDecoratorAsItWas() {
        String body = render(resolver, "hello", model());

        assertTrue(body, body.contains("<title>Hello Ann</title>"));
        assertTrue(body, body.contains("<body><p>Hi Ann.</p></body>"));
    }

    @Test
    public void decoratesInlineSiteMeshDecorateTags() {
        String body = render(resolver, "inline", model());

        assertTrue(body, body.contains("<section><h2>Note</h2>Panel body</section>"));
    }

    @Test
    public void keepsNonAsciiTextIntactAndSetsTheDecoratedLength() {
        MockServerWebExchange exchange = exchange();
        View view = resolver.resolveViewName("accents", Locale.ENGLISH).block();
        view.render(model("decorator", "/decorators/static.html"), MediaType.TEXT_HTML, exchange).block();

        String body = exchange.getResponse().getBodyAsString().block();
        assertTrue(body, body.contains("<title>Static: Café</title>"));
        assertTrue(body, body.contains("<nav>static nav – ✓</nav><p>Crème brûlée</p>"));
        assertEquals(body.getBytes(StandardCharsets.UTF_8).length,
                exchange.getResponse().getHeaders().getContentLength());
    }

    @Test
    public void decoratesErrorPagesByDefault() {
        MockServerWebExchange exchange = exchange();
        exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
        View view = resolver.resolveViewName("hello", Locale.ENGLISH).block();
        view.render(model("decorator", "decorators/outer"), MediaType.TEXT_HTML, exchange).block();

        assertTrue(exchange.getResponse().getBodyAsString().block().contains("class=\"outer\""));
        assertEquals(HttpStatus.NOT_FOUND, exchange.getResponse().getStatusCode());
    }

    @Test
    public void leavesErrorPagesUndecoratedWhenAskedTo() {
        resolver.setIncludeErrorPages(false);
        MockServerWebExchange exchange = exchange();
        exchange.getResponse().setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR);
        View view = resolver.resolveViewName("hello", Locale.ENGLISH).block();
        view.render(model("decorator", "decorators/outer"), MediaType.TEXT_HTML, exchange).block();

        String body = exchange.getResponse().getBodyAsString().block();
        assertFalse(body, body.contains("class=\"outer\""));
        assertTrue(body, body.contains("<meta name=\"decorator\""));
    }

    @Test
    public void passesANonHtmlRenderThrough() {
        MockServerWebExchange exchange = exchange();
        View view = resolver.resolveViewName("hello", Locale.ENGLISH).block();
        view.render(model("decorator", "decorators/outer"), MediaType.TEXT_EVENT_STREAM, exchange).block();

        assertFalse(exchange.getResponse().getBodyAsString().block().contains("class=\"outer\""));
    }

    @Test
    public void failsWhenTheDecoratorDoesNotExist() {
        View view = resolver.resolveViewName("hello", Locale.ENGLISH).block();
        try {
            view.render(model("decorator", "/decorators/missing.html"), MediaType.TEXT_HTML, exchange()).block();
            fail("expected the missing decorator to fail the render");
        } catch (RuntimeException e) {
            assertTrue(String.valueOf(e), hasCause(e, FileNotFoundException.class));
        }
    }

    @Test
    public void refusesStaticDecoratorPathsThatLeaveTheLocation() {
        for (String path : List.of("/../templates/hello.ftl", "/decorators/../../templates/hello.ftl",
                "/%2e%2e/templates/hello.ftl", "/..%2ftemplates/hello.ftl", "/..\\templates\\hello.ftl",
                "/file:/tmp/page.html", "//tmp/page.html", "/")) {
            View view = resolver.resolveViewName("hello", Locale.ENGLISH).block();
            try {
                view.render(model("decorator", path), MediaType.TEXT_HTML, exchange()).block();
                fail("expected " + path + " to be refused");
            } catch (RuntimeException e) {
                assertTrue(path + ": " + e, hasCause(e, FileNotFoundException.class));
            }
        }
    }

    @Test
    public void refusesStaticDecoratorPathsAsTheServletIntegrationsDo() {
        // The path check refuses these before Spring's own checks or the file lookup see them.
        for (String path : List.of("/decorators\\static.html", "/decorators/../decorators/static.html",
                "/decorators/static.html;x")) {
            View view = resolver.resolveViewName("hello", Locale.ENGLISH).block();
            try {
                view.render(model("decorator", path), MediaType.TEXT_HTML, exchange()).block();
                fail("expected " + path + " to be refused");
            } catch (RuntimeException e) {
                Throwable cause = e;
                while (cause != null && !(cause instanceof FileNotFoundException)) {
                    cause = cause.getCause();
                }
                assertTrue(path + ": " + e, cause != null && cause.getMessage().startsWith("Refusing"));
            }
        }
    }

    @Test
    public void refusesDecoratorNamesThatAreNotPlainViewNames() {
        // Records the decorator names that reach the view resolver: none of these may.
        final List<String> resolved = new java.util.concurrent.CopyOnWriteArrayList<>();
        SiteMeshReactiveViewResolver guarded = new SiteMeshReactiveViewResolver(freeMarker, contentProcessor, selector) {
            @Override
            protected ViewResolver getDecoratorViewResolver() {
                return (viewName, locale) -> {
                    resolved.add(viewName);
                    return freeMarker.resolveViewName(viewName, locale);
                };
            }
        };
        for (String name : List.of("redirect:/elsewhere", "decorators/layout :: main", "__${x}__",
                "../templates/hello", "decorators/%2e%2e/hello")) {
            View view = guarded.resolveViewName("hello", Locale.ENGLISH).block();
            try {
                view.render(model("decorator", name), MediaType.TEXT_HTML, exchange()).block();
                fail("expected " + name + " to be refused");
            } catch (RuntimeException e) {
                assertTrue(name + ": " + e, hasCause(e, FileNotFoundException.class));
            }
        }
        assertEquals("refused names never reach the view resolver", List.of(), resolved);
    }

    @Test
    public void readsStaticDecoratorsInSubdirectoriesWithRedundantSlashes() {
        String body = render(resolver, "hello", model("decorator", "/decorators//static.html"));

        assertTrue(body, body.contains("<title>Static: Hello Ann</title>"));
    }

    @Test
    public void mergesOffTheCallingThread() {
        AtomicReference<String> mergeThread = new AtomicReference<>();
        SiteMeshReactiveViewResolver recording = new SiteMeshReactiveViewResolver(freeMarker, contentProcessor, selector) {
            @Override
            protected SiteMeshReactiveContext createContext(ServerWebExchange exchange, Map<String, ?> model,
                                                            MediaType contentType, java.nio.charset.Charset charset) {
                mergeThread.set(Thread.currentThread().getName());
                return super.createContext(exchange, model, contentType, charset);
            }
        };
        render(recording, "hello", model("decorator", "decorators/outer"));

        assertNotNull(mergeThread.get());
        assertTrue(mergeThread.get(), mergeThread.get().startsWith("boundedElastic"));
    }

    @Test
    public void doesNotWrapRedirectsNonHtmlViewsOrDecoratedViews() {
        View redirect = new RedirectView("/elsewhere");
        assertSame(redirect, resolver.decorate(redirect));

        View json = new View() {
            @Override
            public List<MediaType> getSupportedMediaTypes() {
                return List.of(MediaType.APPLICATION_JSON);
            }

            @Override
            public Mono<Void> render(Map<String, ?> model, MediaType contentType, ServerWebExchange exchange) {
                return Mono.empty();
            }
        };
        assertSame(json, resolver.decorate(json));

        View decorated = resolver.resolveViewName("hello", Locale.ENGLISH).block();
        assertTrue(decorated instanceof SiteMeshReactiveView);
        assertSame(decorated, resolver.decorate(decorated));
    }

    @Test
    public void delegatingResolverDecoratesWhatTheOtherResolversResolve() {
        applicationContext.close();
        applicationContext = new GenericApplicationContext();
        applicationContext.registerBean(FreeMarkerConfigurer.class, () -> {
            FreeMarkerConfigurer configurer = new FreeMarkerConfigurer();
            configurer.setTemplateLoaderPath("classpath:/templates/");
            return configurer;
        });
        applicationContext.registerBean(FreeMarkerViewResolver.class, () -> new FreeMarkerViewResolver("", ".ftl"));
        applicationContext.registerBean(SiteMeshDelegatingReactiveViewResolver.class,
                () -> new SiteMeshDelegatingReactiveViewResolver(contentProcessor, selector));
        applicationContext.refresh();
        SiteMeshDelegatingReactiveViewResolver delegating =
                applicationContext.getBean(SiteMeshDelegatingReactiveViewResolver.class);

        List<ViewResolver> delegates = delegating.getDelegates();
        assertEquals(1, delegates.size());
        assertTrue(delegates.get(0) instanceof FreeMarkerViewResolver);

        String body = render(delegating, "hello", model("decorator", "decorators/layout"));
        assertTrue(body, body.contains("<header>Signed in as Ann</header><main><p>Hi Ann.</p></main>"));
        assertEquals(null, delegating.resolveViewName("no-such-view", Locale.ENGLISH).block());
    }

    @Test
    public void requestAttributeSelectorReadsTheExchangeAttribute() {
        SiteMeshReactiveViewResolver byAttribute = new SiteMeshReactiveViewResolver(freeMarker, contentProcessor,
                new org.sitemesh.config.RequestAttributeDecoratorSelector<SiteMeshContext>()
                        .setDecoratorAttribute("layout"));
        MockServerWebExchange exchange = exchange();
        exchange.getAttributes().put("layout", "decorators/outer");
        View view = byAttribute.resolveViewName("hello", Locale.ENGLISH).block();
        view.render(model(), MediaType.TEXT_HTML, exchange).block();

        String body = exchange.getResponse().getBodyAsString().block();
        assertTrue(body, body.contains("<div class=\"outer\"><p>Hi Ann.</p></div>"));
    }

    @Test
    public void subscribesToAsyncModelAttributesOnceForThePageAndAllItsDecorators() {
        java.util.concurrent.atomic.AtomicInteger subscriptions = new java.util.concurrent.atomic.AtomicInteger();
        Map<String, Object> model = model("decorator", "decorators/layout, decorators/outer");
        model.put("date", Mono.fromCallable(subscriptions::incrementAndGet));
        model.put("items", reactor.core.publisher.Flux.defer(() -> {
            subscriptions.incrementAndGet();
            return reactor.core.publisher.Flux.just("a", "b");
        }));

        String body = render(resolver, "hello", model);

        assertTrue(body, body.contains("<div class=\"outer\"><header>Signed in as Ann</header>"));
        assertEquals(2, subscriptions.get());
    }

    @Test
    public void asyncModelAttributesResolveAsTheyWouldWithoutSiteMesh() {
        Map<String, Object> model = model("name", "Ann");
        model.put("date", Mono.just("today"));
        model.put("items", reactor.core.publisher.Flux.just("a", "b"));
        model.put("missing", Mono.empty());

        String body = render(resolver, "async", model);

        assertTrue(body, body.contains("class=\"outer\""));
        assertTrue("a Mono resolves to its value, a Flux to a list, an empty Mono to nothing: " + body,
                body.contains("<p>today|a,b|absent</p>"));
    }

    @Test
    public void cancellingTheRenderCancelsAsyncModelAttributes() throws Exception {
        java.util.concurrent.CountDownLatch subscribed = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch cancelled = new java.util.concurrent.CountDownLatch(1);
        Map<String, Object> model = model("name", "Ann");
        model.put("date", Mono.never().doOnSubscribe(s -> subscribed.countDown()).doOnCancel(cancelled::countDown));

        View view = resolver.resolveViewName("async", Locale.ENGLISH).block();
        reactor.core.Disposable render = view.render(model, MediaType.TEXT_HTML, exchange()).subscribe();
        assertTrue(subscribed.await(5, java.util.concurrent.TimeUnit.SECONDS));
        render.dispose(); // the client went away

        assertTrue("the attribute's work is cancelled with the render",
                cancelled.await(5, java.util.concurrent.TimeUnit.SECONDS));
    }

    @Test
    public void leavesExcludedPathsUndecorated() {
        resolver.setExcludedPaths(List.of("/hel*"));

        String body = render(resolver, "hello", model("decorator", "decorators/outer"));

        assertFalse(body, body.contains("class=\"outer\""));
    }

    @Test
    public void matchesExcludedPathsDecoded() {
        resolver.setExcludedPaths(List.of("/stream/*"));

        assertTrue(resolver.isExcluded(MockServerWebExchange.from(MockServerHttpRequest.method(org.springframework.http.HttpMethod.GET, java.net.URI.create("/str%65am/news")))));
        assertTrue(resolver.isExcluded(MockServerWebExchange.from(MockServerHttpRequest.method(org.springframework.http.HttpMethod.GET, java.net.URI.create("/stream;v=1/news")))));
        assertFalse(resolver.isExcluded(MockServerWebExchange.from(MockServerHttpRequest.get("/news"))));
    }

    @Test
    public void matchesDecoratorMappingsDecoded() {
        selector.put("/admin/*", "decorators/outer");
        for (String path : List.of("/admin/x", "/adm%69n/x", "/admin;v=1/x")) {
            MockServerWebExchange exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.method(org.springframework.http.HttpMethod.GET, java.net.URI.create(path)));
            View view = resolver.resolveViewName("hello", Locale.ENGLISH).block();
            view.render(model(), MediaType.TEXT_HTML, exchange).block();

            assertTrue(path, exchange.getResponse().getBodyAsString().block().contains("class=\"outer\""));
        }
    }

    @Test
    public void leavesTheFragmentsOfAFragmentsRenderingUndecorated() throws Exception {
        selector.put("/*", "decorators/outer");
        org.springframework.web.reactive.result.view.ViewResolutionResultHandler handler =
                new org.springframework.web.reactive.result.view.ViewResolutionResultHandler(List.of(resolver),
                        new org.springframework.web.reactive.accept.HeaderContentTypeResolver());
        org.springframework.web.reactive.result.view.FragmentsRendering fragments =
                org.springframework.web.reactive.result.view.FragmentsRendering
                        .fragment("hello", Map.of("name", "One"))
                        .fragment("hello", Map.of("name", "Two"))
                        .build();
        java.lang.reflect.Method method = getClass().getDeclaredMethod("fragmentsHandler");
        org.springframework.web.reactive.HandlerResult result = new org.springframework.web.reactive.HandlerResult(
                this, fragments, new org.springframework.core.MethodParameter(method, -1),
                new org.springframework.web.reactive.BindingContext());
        MockServerWebExchange exchange = exchange();

        handler.handleResult(exchange, result).block();

        String body = exchange.getResponse().getBodyAsString().block();
        assertFalse(body, body.contains("class=\"outer\""));
        assertTrue(body, body.contains("Hi One.") && body.contains("Hi Two."));
        long contentLength = exchange.getResponse().getHeaders().getContentLength();
        assertTrue("Content-Length " + contentLength + " for " + body.length() + " chars",
                contentLength == -1 || contentLength == body.getBytes(StandardCharsets.UTF_8).length);
    }

    @SuppressWarnings("unused")
    private org.springframework.web.reactive.result.view.FragmentsRendering fragmentsHandler() {
        return null;
    }

    @Test
    public void failsADecoratorViewThatDoesNotFinishInTime() {
        resolver.setDecoratorTimeout(java.time.Duration.ofMillis(200));
        View never = new View() {
            @Override
            public Mono<Void> render(Map<String, ?> model, MediaType contentType, ServerWebExchange exchange) {
                return Mono.never();
            }
        };
        SiteMeshReactiveViewResolver slow = new SiteMeshReactiveViewResolver(
                (name, locale) -> name.startsWith("decorators/") ? Mono.just(never) : freeMarker.resolveViewName(name, locale),
                contentProcessor, selector);
        slow.setDecoratorTimeout(java.time.Duration.ofMillis(200));
        View view = slow.resolveViewName("hello", Locale.ENGLISH).block();
        long start = System.nanoTime();
        try {
            view.render(model("decorator", "decorators/stuck"), MediaType.TEXT_HTML, exchange())
                    .block(java.time.Duration.ofSeconds(10));
            fail("expected the stuck decorator to time out");
        } catch (IllegalStateException e) {
            assertTrue(String.valueOf(e), e.getMessage().contains("Timeout"));
        }
        assertTrue(System.nanoTime() - start < java.time.Duration.ofSeconds(5).toNanos());
    }

    @Test
    public void capturesBodiesWrittenWithWriteAndFlushWith() {
        org.springframework.mock.http.server.reactive.MockServerHttpResponse real =
                new org.springframework.mock.http.server.reactive.MockServerHttpResponse();
        CapturingServerHttpResponse capture = new CapturingServerHttpResponse(real, 16);
        org.springframework.core.io.buffer.DefaultDataBufferFactory factory =
                org.springframework.core.io.buffer.DefaultDataBufferFactory.sharedInstance;

        capture.writeAndFlushWith(reactor.core.publisher.Flux.just(
                reactor.core.publisher.Flux.just(factory.wrap("<p>one".getBytes(StandardCharsets.UTF_8))),
                reactor.core.publisher.Flux.just(factory.wrap(" two</p>".getBytes(StandardCharsets.UTF_8)))))
                .block();
        capture.setComplete().block();

        assertEquals("<p>one two</p>", new String(capture.getBody(), StandardCharsets.UTF_8));
        assertFalse(real.isCommitted());
    }

    @Test
    public void decoratableMediaTypesIgnoreParameters() {
        resolver.setDecoratableMediaTypes(List.of("text/html;charset=UTF-8"));
        assertTrue(resolver.isDecoratable(MediaType.parseMediaType("TEXT/HTML; charset=ISO-8859-1")));
        assertFalse(resolver.isDecoratable(MediaType.APPLICATION_XHTML_XML));
    }

    private String render(ViewResolver viewResolver, String viewName, Map<String, Object> model) {
        MockServerWebExchange exchange = exchange();
        View view = viewResolver.resolveViewName(viewName, Locale.ENGLISH).block();
        assertNotNull("no view for " + viewName, view);
        view.render(model, MediaType.TEXT_HTML, exchange).block();
        String contentType = exchange.getResponse().getHeaders().getFirst(HttpHeaders.CONTENT_TYPE);
        assertNotNull(contentType);
        return exchange.getResponse().getBodyAsString().block();
    }

    private static MockServerWebExchange exchange() {
        return MockServerWebExchange.from(MockServerHttpRequest.get("/hello"));
    }

    private static Map<String, Object> model(String... keysAndValues) {
        Map<String, Object> model = new HashMap<>();
        model.put("name", "Ann");
        for (int i = 0; i < keysAndValues.length; i += 2) {
            model.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return model;
    }

    private static boolean hasCause(Throwable e, Class<? extends Throwable> type) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
        }
        return false;
    }
}
