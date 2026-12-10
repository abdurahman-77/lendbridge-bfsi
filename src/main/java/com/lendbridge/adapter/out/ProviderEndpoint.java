package com.lendbridge.adapter.out;

import com.lendbridge.config.ProvidersProperties;
import org.springframework.core.env.Environment;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.http.HttpClient;

/** A provider base URL plus a RestClient with explicit connect/read timeouts (NFR-03, C-2). */
public final class ProviderEndpoint {

    private final String baseUrl;
    private final Environment environment;
    private final RestClient client;

    public ProviderEndpoint(ProvidersProperties.Endpoint config, RestClient.Builder builder, Environment environment) {
        this.baseUrl = config.baseUrl();
        this.environment = environment;
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(config.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(config.readTimeout());
        this.client = builder.requestFactory(factory).build();
    }

    public RestClient client() {
        return client;
    }

    public URI uri(String path) {
        String base = baseUrl;
        if (base.contains("{self}")) {
            String port = environment.getProperty("local.server.port", environment.getProperty("server.port", "8080"));
            base = base.replace("{self}", "http://localhost:" + port);
        }
        return URI.create(base + path);
    }
}
