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

import java.io.ByteArrayOutputStream;

import org.reactivestreams.Publisher;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.http.server.reactive.ServerHttpResponseDecorator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * A response that keeps the body a view writes in memory instead of sending it.
 *
 * <p>Status, headers and cookies still go to the real response, so whatever the
 * view sets there (content type, status, cache headers) survives; only the body
 * is held back, for SiteMesh to parse and decorate. Completing the response is a
 * no-op for the same reason: the decorated body has yet to be written.</p>
 */
class CapturingServerHttpResponse extends ServerHttpResponseDecorator {

    private final ByteArrayOutputStream body;

    CapturingServerHttpResponse(ServerHttpResponse delegate, int initialCapacity) {
        super(delegate);
        this.body = new ByteArrayOutputStream(Math.max(initialCapacity, 256));
    }

    @Override
    public Mono<Void> writeWith(Publisher<? extends DataBuffer> body) {
        // Buffers dropped on cancel or error, never reaching append(), are released too, as
        // Spring's own responses do.
        return Flux.from(body).doOnNext(this::append)
                .doOnDiscard(DataBuffer.class, DataBufferUtils::release)
                .then();
    }

    @Override
    public Mono<Void> writeAndFlushWith(Publisher<? extends Publisher<? extends DataBuffer>> body) {
        return writeWith(Flux.from(body).concatMap(Flux::from));
    }

    @Override
    public Mono<Void> setComplete() {
        return Mono.empty();
    }

    private void append(DataBuffer buffer) {
        try {
            byte[] bytes = new byte[buffer.readableByteCount()];
            buffer.read(bytes);
            synchronized (body) {
                body.write(bytes, 0, bytes.length);
            }
        } finally {
            DataBufferUtils.release(buffer);
        }
    }

    /**
     * @return the bytes written so far
     */
    byte[] getBody() {
        synchronized (body) {
            return body.toByteArray();
        }
    }
}
