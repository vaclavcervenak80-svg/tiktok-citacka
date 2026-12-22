package sk.vasek.http;

import java.io.IOException;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLSession;

import okhttp3.Cookie;
import okhttp3.CookieJar;
import okhttp3.Headers;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Android náhrada za java.net.http.HttpClient, ktorá na Androide neexistuje.
 * Implementuje len API, ktoré používa knižnica TikTokLiveJava, nad OkHttp
 * (HTTP/2, gzip, cookies a presmerovania ako v prehliadači).
 * Knižnica je pri balení prepísaná z java/net/http na sk/vasek/http,
 * takže na telefóne sa java.net.http vôbec nehľadá.
 */
public abstract class HttpClient {

    public enum Version { HTTP_1_1, HTTP_2 }
    public enum Redirect { NEVER, ALWAYS, NORMAL }

    public interface Builder {
        Builder connectTimeout(Duration duration);
        Builder followRedirects(Redirect redirect);
        Builder cookieHandler(CookieHandler cookieHandler);
        Builder proxy(ProxySelector proxySelector);
        Builder version(Version version);
        HttpClient build();
    }

    public static Builder newBuilder() {
        return new BuilderImpl();
    }

    public abstract <T> HttpResponse<T> send(HttpRequest request,
                                             HttpResponse.BodyHandler<T> handler)
            throws IOException, InterruptedException;

    /** Hlavičky, ktoré nesmú ísť von ako obyčajné hlavičky (HTTP/2 pseudo
     *  hlavička authority z knižnice mala navyše vždy hodnotu www.tiktok.com,
     *  aj pre Euler a webcast servery). OkHttp si ich nastaví sám. */
    static boolean isForbiddenHeader(String name) {
        if (name == null) return true;
        switch (name.toLowerCase(Locale.ROOT)) {
            case "authority":
            case ":authority":
            case ":method":
            case ":path":
            case ":scheme":
            case "host":
            case "content-length":
            case "connection":
            case "accept-encoding":
            case "te":
            case "trailer":
            case "transfer-encoding":
            case "upgrade":
                return true;
            default:
                return false;
        }
    }

    static final class BuilderImpl implements Builder {
        private Duration connectTimeout = Duration.ofSeconds(15);
        private Redirect redirect = Redirect.NORMAL;
        private CookieHandler cookieHandler;
        private ProxySelector proxySelector;

        @Override public Builder connectTimeout(Duration d) {
            if (d != null) connectTimeout = d;
            return this;
        }
        @Override public Builder followRedirects(Redirect r) {
            if (r != null) redirect = r;
            return this;
        }
        @Override public Builder cookieHandler(CookieHandler c) { cookieHandler = c; return this; }
        @Override public Builder proxy(ProxySelector p) { proxySelector = p; return this; }
        @Override public Builder version(Version v) { return this; }
        @Override public HttpClient build() {
            return new Impl(connectTimeout, redirect, cookieHandler, proxySelector);
        }
    }

    static final class Impl extends HttpClient {
        private final Duration connectTimeout;
        private final Redirect redirect;
        private final CookieHandler cookieHandler;
        private final ProxySelector proxySelector;
        private volatile OkHttpClient ok;

        Impl(Duration connectTimeout, Redirect redirect,
             CookieHandler cookieHandler, ProxySelector proxySelector) {
            this.connectTimeout = connectTimeout;
            this.redirect = redirect;
            this.cookieHandler = cookieHandler;
            this.proxySelector = proxySelector;
        }

        private OkHttpClient okClient() {
            OkHttpClient c = ok;
            if (c == null) {
                synchronized (this) {
                    c = ok;
                    if (c == null) {
                        OkHttpClient.Builder b = new OkHttpClient.Builder()
                                .connectTimeout(connectTimeout.toMillis(), TimeUnit.MILLISECONDS)
                                .readTimeout(30, TimeUnit.SECONDS)
                                .writeTimeout(30, TimeUnit.SECONDS)
                                .followRedirects(redirect != Redirect.NEVER)
                                .followSslRedirects(redirect != Redirect.NEVER)
                                .retryOnConnectionFailure(true);
                        if (proxySelector != null) b.proxySelector(proxySelector);
                        if (cookieHandler != null) b.cookieJar(new HandlerCookieJar(cookieHandler));
                        c = b.build();
                        ok = c;
                    }
                }
            }
            return c;
        }

        @Override
        public <T> HttpResponse<T> send(HttpRequest request,
                                        HttpResponse.BodyHandler<T> handler)
                throws IOException, InterruptedException {
            URI uri = request.uri();
            String method = request.method();
            byte[] body = request.bodyPublisher().map(p -> p.bytes()).orElse(null);
            long timeoutMs = request.timeout().orElse(connectTimeout).toMillis();
            if (timeoutMs <= 0) timeoutMs = 15000;

            Request.Builder rb = new Request.Builder().url(uri.toString());
            String contentType = null;
            List<String> cookieValues = new ArrayList<>();
            for (Map.Entry<String, List<String>> e : request.headers().map().entrySet()) {
                String name = e.getKey();
                if (isForbiddenHeader(name)) continue;
                for (String v : e.getValue()) {
                    if (v == null) continue;
                    if (name.equalsIgnoreCase("cookie")) {
                        cookieValues.add(v);
                    } else if (name.equalsIgnoreCase("content-type")) {
                        contentType = v;
                        rb.header(name, v);
                    } else {
                        rb.addHeader(name, v);
                    }
                }
            }
            // Jedna spojená Cookie hlavička namiesto viacerých.
            if (!cookieValues.isEmpty()) {
                rb.header("Cookie", String.join("; ", cookieValues));
            }

            RequestBody requestBody = null;
            if (body != null && !"GET".equals(method) && !"HEAD".equals(method)) {
                MediaType mt = contentType != null ? MediaType.parse(contentType) : null;
                requestBody = RequestBody.create(body, mt);
            } else if ("POST".equals(method) || "PUT".equals(method) || "PATCH".equals(method)) {
                requestBody = RequestBody.create(new byte[0], null);
            }
            rb.method(method, requestBody);

            OkHttpClient client = okClient().newBuilder()
                    .callTimeout(timeoutMs + 15000, TimeUnit.MILLISECONDS)
                    .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .build();

            final int code;
            final byte[] data;
            final Map<String, List<String>> rawHeaders;
            final URI finalUri;
            try (Response resp = client.newCall(rb.build()).execute()) {
                code = resp.code();
                rawHeaders = new LinkedHashMap<>(resp.headers().toMultimap());
                data = resp.body() != null ? resp.body().bytes() : new byte[0];
                finalUri = resp.request().url().uri();
            } catch (SocketTimeoutException e) {
                throw new HttpConnectTimeoutException(String.valueOf(e.getMessage()));
            }

            HttpHeaders headers = HttpHeaders.of(rawHeaders, (n, v) -> true);
            HttpResponse.ResponseInfo info = new HttpResponse.ResponseInfo() {
                @Override public int statusCode() { return code; }
                @Override public HttpHeaders headers() { return headers; }
                @Override public Version version() { return Version.HTTP_2; }
            };
            HttpResponse.BodySubscriber<T> subscriber = handler.apply(info);
            subscriber.onSubscribe(new Flow.Subscription() {
                @Override public void request(long n) {}
                @Override public void cancel() {}
            });
            if (data.length > 0) {
                subscriber.onNext(Collections.singletonList(ByteBuffer.wrap(data)));
            }
            subscriber.onComplete();
            T result = subscriber.getBody().toCompletableFuture().join();
            return new HttpResponse<T>() {
                @Override public int statusCode() { return code; }
                @Override public HttpRequest request() { return request; }
                @Override public Optional<HttpResponse<T>> previousResponse() {
                    return Optional.empty();
                }
                @Override public HttpHeaders headers() { return headers; }
                @Override public T body() { return result; }
                @Override public Optional<SSLSession> sslSession() { return Optional.empty(); }
                @Override public URI uri() { return finalUri; }
                @Override public Version version() { return Version.HTTP_2; }
            };
        }
    }

    /** Most medzi java.net.CookieManager knižnice a OkHttp CookieJar. */
    static final class HandlerCookieJar implements CookieJar {
        private final CookieHandler handler;

        HandlerCookieJar(CookieHandler handler) { this.handler = handler; }

        @Override
        public void saveFromResponse(HttpUrl url, List<Cookie> cookies) {
            if (cookies.isEmpty()) return;
            Map<String, List<String>> map = new LinkedHashMap<>();
            List<String> values = new ArrayList<>();
            for (Cookie c : cookies) values.add(c.toString());
            map.put("Set-Cookie", values);
            try { handler.put(url.uri(), map); } catch (Exception ignored) {}
        }

        @Override
        public List<Cookie> loadForRequest(HttpUrl url) {
            List<Cookie> out = new ArrayList<>();
            try {
                Map<String, List<String>> map = handler.get(url.uri(), Collections.emptyMap());
                if (map != null) {
                    for (Map.Entry<String, List<String>> e : map.entrySet()) {
                        if (!e.getKey().equalsIgnoreCase("cookie")) continue;
                        for (String v : e.getValue()) {
                            if (v == null) continue;
                            for (String part : v.split(";")) {
                                String p = part.trim();
                                int eq = p.indexOf('=');
                                if (eq <= 0) continue;
                                try {
                                    out.add(new Cookie.Builder()
                                            .name(p.substring(0, eq).trim())
                                            .value(p.substring(eq + 1).trim())
                                            .domain(url.host())
                                            .path("/")
                                            .build());
                                } catch (Exception ignored) {}
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}
            return out;
        }
    }
}
