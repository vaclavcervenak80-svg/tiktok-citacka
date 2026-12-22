package sk.vasek.http;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;

/** Android náhrada za java.net.http.HttpHeaders (len API použité knižnicou). */
public final class HttpHeaders {
    private final Map<String, List<String>> map;

    private HttpHeaders(Map<String, List<String>> map) {
        this.map = Collections.unmodifiableMap(map);
    }

    public static HttpHeaders of(Map<String, List<String>> headerMap,
                                 BiPredicate<String, String> filter) {
        Map<String, List<String>> copy = new LinkedHashMap<>();
        if (headerMap != null) {
            for (Map.Entry<String, List<String>> e : headerMap.entrySet()) {
                if (e.getKey() == null || e.getValue() == null) continue;
                List<String> values = new ArrayList<>();
                for (String v : e.getValue()) {
                    if (v != null && (filter == null || filter.test(e.getKey(), v))) values.add(v);
                }
                if (!values.isEmpty()) copy.put(e.getKey(), Collections.unmodifiableList(values));
            }
        }
        return new HttpHeaders(copy);
    }

    public Optional<String> firstValue(String name) {
        for (Map.Entry<String, List<String>> e : map.entrySet()) {
            if (e.getKey().equalsIgnoreCase(name) && !e.getValue().isEmpty()) {
                return Optional.of(e.getValue().get(0));
            }
        }
        return Optional.empty();
    }

    public Map<String, List<String>> map() {
        return map;
    }
}
