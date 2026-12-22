package sk.vasek.http;

import java.net.ConnectException;

/** Android náhrada za java.net.http.HttpConnectTimeoutException. */
public class HttpConnectTimeoutException extends ConnectException {
    public HttpConnectTimeoutException(String message) {
        super(message);
    }
}
