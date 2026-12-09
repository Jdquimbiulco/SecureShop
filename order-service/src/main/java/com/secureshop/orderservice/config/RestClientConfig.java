package com.secureshop.orderservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
public class RestClientConfig {

    @Bean("userServiceRestClient")
    public RestClient userServiceRestClient(AppProperties properties) {
        AppProperties.UserServiceProperties userProps = properties.services().userService();
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(userProps.connectTimeoutMs()))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(userProps.readTimeoutMs()));

        return RestClient.builder()
                .baseUrl(stripTrailingSlash(userProps.baseUrl()))
                .requestFactory(requestFactory)
                .build();
    }

    @Bean("productServiceRestClient")
    public RestClient productServiceRestClient(AppProperties properties) {
        AppProperties.ProductServiceProperties productProps = properties.services().productService();
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(productProps.connectTimeoutMs()))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(productProps.readTimeoutMs()));

        return RestClient.builder()
                .baseUrl(stripTrailingSlash(productProps.baseUrl()))
                .requestFactory(requestFactory)
                .build();
    }

    private String stripTrailingSlash(String url) {
        if (url != null && url.endsWith("/")) {
            return url.substring(0, url.length() - 1);
        }
        return url;
    }
}
