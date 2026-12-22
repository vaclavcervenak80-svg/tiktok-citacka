package sk.vasek.http;

import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import javax.net.ssl.SSLSession;

/** Android náhrada za java.net.http.HttpResponse (len API použité knižnicou). */
public interface HttpResponse<T> {
    int statusCode();
    HttpRequest request();
    Optional<HttpResponse<T>> previousResponse();
    HttpHeaders headers();
    T body();
    Optional<SSLSession> sslSession();
    URI uri();
    HttpClient.Version version();

    interface ResponseInfo {
        int statusCode();
        HttpHeaders headers();
        HttpClient.Version version();
    }

    interface BodyHandler<T> {
        BodySubscriber<T> apply(ResponseInfo responseInfo);
    }

    interface BodySubscriber<T> extends Flow.Subscriber<List<ByteBuffer>> {
        CompletionStage<T> getBody();
    }

    final class BodyHandlers {
        private BodyHandlers() {}

        public static BodyHandler<String> ofString() {
            return info -> new CollectingSubscriber<>() {
                @Override String convert(byte[] data) {
                    return new String(data, StandardCharsets.UTF_8);
                }
            };
        }

        public static BodyHandler<byte[]> ofByteArray() {
            return info -> new CollectingSubscriber<>() {
                @Override byte[] convert(byte[] data) { return data; }
            };
        }
    }

    abstract class CollectingSubscriber<T> implements BodySubscriber<T> {
        private final CompletableFuture<T> future = new CompletableFuture<>();
        private java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();

        abstract T convert(byte[] data);

        @Override public void onSubscribe(Flow.Subscription subscription) {
            subscription.request(Long.MAX_VALUE);
        }

        @Override public void onNext(List<ByteBuffer> item) {
            if (item == null) return;
            for (ByteBuffer buf : item) {
                if (buf == null) continue;
                byte[] chunk = new byte[buf.remaining()];
                buf.get(chunk);
                out.write(chunk, 0, chunk.length);
            }
        }

        @Override public void onError(Throwable throwable) {
            future.completeExceptionally(throwable);
        }

        @Override public void onComplete() {
            future.complete(convert(out.toByteArray()));
        }

        @Override public CompletionStage<T> getBody() {
            return future;
        }
    }
}
