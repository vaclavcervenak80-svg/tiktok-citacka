package sk.vasek.http;

import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Flow;

/** Android náhrada za java.net.http.HttpRequest (len API použité knižnicou). */
public abstract class HttpRequest {

    public interface BodyPublisher extends Flow.Publisher<ByteBuffer> {
        default long contentLength() { return -1; }
        /** Telo ako bajty pre náš transport. */
        byte[] bytes();
    }

    public static final class BodyPublishers {
        private BodyPublishers() {}

        public static BodyPublisher ofString(String body) {
            byte[] data = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
            return new BodyPublisher() {
                @Override public long contentLength() { return data.length; }
                @Override public byte[] bytes() { return data; }
                @Override public void subscribe(Flow.Subscriber<? super ByteBuffer> subscriber) {
                    subscriber.onSubscribe(new Flow.Subscription() {
                        private boolean done;
                        @Override public void request(long n) {
                            if (done) return;
                            done = true;
                            subscriber.onNext(ByteBuffer.wrap(data));
                            subscriber.onComplete();
                        }
                        @Override public void cancel() { done = true; }
                    });
                }
                @Override public String toString() {
                    return new String(data, StandardCharsets.UTF_8);
                }
            };
        }

        public static BodyPublisher noBody() {
            return ofString("");
        }
    }

    public interface Builder {
        Builder uri(URI uri);
        Builder timeout(Duration duration);
        Builder header(String name, String value);
        Builder setHeader(String name, String value);
        Builder GET();
        Builder POST(BodyPublisher bodyPublisher);
        Builder method(String method, BodyPublisher bodyPublisher);
        HttpRequest build();
    }

    public static Builder newBuilder() {
        return new BuilderImpl();
    }

    public abstract Optional<BodyPublisher> bodyPublisher();
    public abstract String method();
    public abstract Optional<Duration> timeout();
    public abstract boolean expectContinue();
    public abstract URI uri();
    public abstract Optional<HttpClient.Version> version();
    public abstract HttpHeaders headers();

    static final class BuilderImpl implements Builder {
        private URI uri;
        private Duration timeout;
        private String method = "GET";
        private BodyPublisher body;
        private final Map<String, List<String>> headers = new LinkedHashMap<>();

        @Override public Builder uri(URI uri) { this.uri = uri; return this; }
        @Override public Builder timeout(Duration duration) { this.timeout = duration; return this; }
        @Override public Builder header(String name, String value) {
            headers.computeIfAbsent(name, k -> new ArrayList<>()).add(value);
            return this;
        }
        @Override public Builder setHeader(String name, String value) {
            List<String> values = new ArrayList<>();
            values.add(value);
            headers.put(name, values);
            return this;
        }
        @Override public Builder GET() { method = "GET"; body = null; return this; }
        @Override public Builder POST(BodyPublisher bodyPublisher) {
            method = "POST"; body = bodyPublisher; return this;
        }
        @Override public Builder method(String method, BodyPublisher bodyPublisher) {
            this.method = method; this.body = bodyPublisher; return this;
        }
        @Override public HttpRequest build() {
            if (uri == null) throw new IllegalStateException("URI is null");
            return new Impl(uri, timeout, method, body,
                    HttpHeaders.of(headers, (n, v) -> true));
        }
    }

    static final class Impl extends HttpRequest {
        private final URI uri;
        private final Duration timeout;
        private final String method;
        private final BodyPublisher body;
        private final HttpHeaders headers;

        Impl(URI uri, Duration timeout, String method, BodyPublisher body, HttpHeaders headers) {
            this.uri = uri; this.timeout = timeout; this.method = method;
            this.body = body; this.headers = headers;
        }

        @Override public Optional<BodyPublisher> bodyPublisher() { return Optional.ofNullable(body); }
        @Override public String method() { return method; }
        @Override public Optional<Duration> timeout() { return Optional.ofNullable(timeout); }
        @Override public boolean expectContinue() { return false; }
        @Override public URI uri() { return uri; }
        @Override public Optional<HttpClient.Version> version() { return Optional.empty(); }
        @Override public HttpHeaders headers() { return headers; }
    }
}
