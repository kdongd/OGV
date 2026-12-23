package com.ogv.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;

@Component
public class ProviderClient {
    private final RestClient client;

    public ProviderClient(RestClient client) {
        this.client = client;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ProviderClient(@Value("${ogv.provider.url:}") String url, @Value("${ogv.provider.token:}") String token) {
        if (url.isBlank() || token.isBlank()) {
            client = null;
            return;
        }
        if (!"https".equals(URI.create(url).getScheme())) throw new IllegalArgumentException("HTTPS required");
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        client = RestClient.builder().baseUrl(url).requestFactory(factory)
                .defaultHeaders(headers -> headers.setBearerAuth(token)).build();
    }

    public boolean configured() { return client != null; }

    public static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PROVIDER_UNAVAILABLE", "외부 서비스 연결을 확인해 주세요.");
    }

    public <T> T post(String path, Object request, Class<T> type) {
        if (!configured()) throw unavailable();
        try {
            T response = client.post().uri(path).body(request).retrieve().body(type);
            if (response == null) throw unavailable();
            return response;
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    public static String redirect(String url) {
        if (url == null || !url.startsWith("https://") || URI.create(url).getHost() == null) throw unavailable();
        return url;
    }
}
