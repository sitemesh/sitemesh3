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

import java.io.IOException;
import java.io.StringWriter;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.sitemesh.content.Content;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.reactive.result.view.View;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * A WebFlux {@link View} that renders an inner view into memory, merges the
 * result into its decorators, and writes the decorated page.
 *
 * <p>The inner view renders exactly as it would without SiteMesh, on whatever
 * thread it chooses; only its body is held back. Parsing the page and rendering
 * its decorators then runs on the resolver's
 * {@linkplain SiteMeshReactiveViewResolver#setScheduler scheduler}
 * (bounded-elastic by default), since decorator rendering blocks; see
 * {@link SiteMeshReactiveContext}.</p>
 *
 * <p>The page goes out undecorated when the render is not HTML (its content
 * type is not one of the resolver's decoratable media types, e.g. a
 * {@code text/event-stream} render of a Thymeleaf view), or when it sets an
 * error status and error pages are not decorated.</p>
 */
public class SiteMeshReactiveView implements View {

    private final View innerView;
    private final SiteMeshReactiveViewResolver resolver;

    /**
     * @param innerView the view whose output is decorated
     * @param resolver supplies the content processor, decorator selector and
     *                 settings, and resolves decorator views
     */
    public SiteMeshReactiveView(View innerView, SiteMeshReactiveViewResolver resolver) {
        this.innerView = innerView;
        this.resolver = resolver;
    }

    /**
     * @return the wrapped view
     */
    public View getInnerView() {
        return innerView;
    }

    @Override
    public List<MediaType> getSupportedMediaTypes() {
        return innerView.getSupportedMediaTypes();
    }

    @Override
    public boolean isRedirectView() {
        return innerView.isRedirectView();
    }

    @Override
    public Mono<Void> render(Map<String, ?> model, MediaType contentType, ServerWebExchange exchange) {
        if (contentType != null && !resolver.isDecoratable(contentType)) {
            return innerView.render(model, contentType, exchange);
        }
        ServerHttpResponse response = exchange.getResponse();
        CapturingServerHttpResponse capture =
                new CapturingServerHttpResponse(response, resolver.getInitialBufferSize());
        ServerWebExchange capturing = exchange.mutate().response(capture).build();
        return innerView.render(model, contentType, capturing)
                .then(Mono.defer(() -> finish(model, contentType, exchange, capture.getBody())));
    }

    private Mono<Void> finish(Map<String, ?> model, MediaType requested, ServerWebExchange exchange, byte[] page) {
        ServerHttpResponse response = exchange.getResponse();
        MediaType contentType = response.getHeaders().getContentType();
        if (contentType == null) {
            contentType = requested != null ? requested : MediaType.TEXT_HTML;
        }
        if (!shouldDecorate(response, contentType)) {
            return write(response, page);
        }
        MediaType pageType = contentType;
        Charset charset = contentType.getCharset() != null ? contentType.getCharset() : StandardCharsets.UTF_8;
        return Mono.fromCallable(() -> merge(model, pageType, charset, exchange, page))
                .subscribeOn(resolver.getScheduler())
                .flatMap(decorated -> write(response, decorated));
    }

    private boolean shouldDecorate(ServerHttpResponse response, MediaType contentType) {
        HttpStatusCode status = response.getStatusCode();
        if (status != null && status.value() >= 400 && !resolver.isIncludeErrorPages()) {
            return false;
        }
        return resolver.isDecoratable(contentType);
    }

    /**
     * Parse the page, merge it into each selected decorator in turn, and
     * return the bytes to send.
     */
    private byte[] merge(Map<String, ?> model, MediaType contentType, Charset charset,
                         ServerWebExchange exchange, byte[] page) throws IOException {
        SiteMeshReactiveContext context = resolver.createContext(exchange, model, contentType, charset);
        context.setSizeHint(page.length + page.length / 2);

        Content content = resolver.getContentProcessor().build(CharBuffer.wrap(new String(page, charset)), context);
        if (content == null) {
            return page;
        }
        Content result = content;
        String[] paths = resolver.getDecoratorSelector().selectDecoratorPaths(content, context);
        if (paths != null) {
            Content decorated = content;
            for (String path : paths) {
                if (path == null) {
                    continue;
                }
                decorated = context.decorate(path, decorated);
                if (decorated == null) {
                    break;
                }
            }
            if (decorated != null) {
                result = decorated;
            }
        }
        StringWriter out = new StringWriter(Math.max(context.getLastDecoratedLength(), page.length));
        result.getData().writeValueTo(out);
        return out.toString().getBytes(charset);
    }

    private static Mono<Void> write(ServerHttpResponse response, byte[] body) {
        response.getHeaders().setContentLength(body.length);
        return response.writeWith(Mono.fromSupplier(() -> response.bufferFactory().wrap(body)));
    }
}
