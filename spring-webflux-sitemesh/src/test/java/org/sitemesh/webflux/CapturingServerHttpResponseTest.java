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
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;
import org.reactivestreams.Subscription;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferWrapper;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.core.io.buffer.PooledDataBuffer;
import org.springframework.mock.http.server.reactive.MockServerHttpResponse;
import reactor.core.publisher.BaseSubscriber;
import reactor.core.publisher.Flux;

public class CapturingServerHttpResponseTest {

    /** A buffer that records whether it was released, as a pooled (e.g. Netty) one must be. */
    private static final class TrackedBuffer extends DataBufferWrapper implements PooledDataBuffer {
        private final AtomicBoolean released = new AtomicBoolean();

        TrackedBuffer(String text) {
            super(DefaultDataBufferFactory.sharedInstance.wrap(text.getBytes(StandardCharsets.UTF_8)));
        }

        @Override
        public boolean isAllocated() {
            return !released.get();
        }

        @Override
        public PooledDataBuffer retain() {
            return this;
        }

        @Override
        public PooledDataBuffer touch(Object hint) {
            return this;
        }

        @Override
        public boolean release() {
            return released.compareAndSet(false, true);
        }
    }

    @Test
    public void keepsAndReleasesEveryBufferWritten() {
        List<TrackedBuffer> buffers = List.of(new TrackedBuffer("a"), new TrackedBuffer("b"), new TrackedBuffer("c"));
        CapturingServerHttpResponse response = new CapturingServerHttpResponse(new MockServerHttpResponse(), 0);

        response.writeWith(Flux.fromIterable(buffers)).block();

        assertEquals("abc", new String(response.getBody(), StandardCharsets.UTF_8));
        for (TrackedBuffer buffer : buffers) {
            assertFalse(buffer.isAllocated());
        }
    }

    @Test
    public void releasesBuffersLeftUnwrittenWhenTheWriteIsCancelled() {
        List<TrackedBuffer> buffers = List.of(new TrackedBuffer("a"), new TrackedBuffer("b"), new TrackedBuffer("c"));
        CapturingServerHttpResponse response = new CapturingServerHttpResponse(new MockServerHttpResponse(), 0);
        AtomicReference<Subscription> subscription = new AtomicReference<>();

        // Cancel the write, as a client going away does, while the first buffer is on its way.
        Flux<DataBuffer> body = Flux.<DataBuffer>fromIterable(buffers)
                .doOnNext(buffer -> subscription.get().cancel());
        response.writeWith(body).subscribe(new BaseSubscriber<Void>() {
            @Override
            protected void hookOnSubscribe(Subscription s) {
                subscription.set(s);
                s.request(Long.MAX_VALUE);
            }
        });

        for (TrackedBuffer buffer : buffers) {
            assertFalse("a buffer was not released", buffer.isAllocated());
        }
        assertTrue(response.getBody().length <= 1);
    }
}
