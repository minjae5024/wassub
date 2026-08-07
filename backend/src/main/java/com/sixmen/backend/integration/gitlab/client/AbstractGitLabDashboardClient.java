package com.sixmen.backend.integration.gitlab.client;

import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardApiException;
import java.net.URI;
import java.util.List;
import java.util.function.Function;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriBuilder;

abstract class AbstractGitLabDashboardClient {

    private final RestClient client;

    protected AbstractGitLabDashboardClient(RestClient.Builder builder, String apiBaseUrl) {
        this.client = builder.clone().baseUrl(apiBaseUrl).build();
    }

    /**
     * Executes an authenticated GET request and converts a non-empty body to the requested type.
     */
    protected <T> T getBody(
            String accessToken,
            Function<UriBuilder, URI> uriFunction,
            Class<T> bodyType
    ) {
        try {
            return request(accessToken, uriFunction).exchangeForRequiredValue((request, response) -> {
                assertSuccess(response.getStatusCode());
                T body = response.bodyTo(bodyType);
                if (body == null) {
                    throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.INVALID_RESPONSE);
                }
                return body;
            });
        } catch (GitLabDashboardApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.UNAVAILABLE, exception);
        } catch (RestClientException exception) {
            throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.INVALID_RESPONSE, exception);
        }
    }

    /**
     * Executes an authenticated GET request and converts a non-empty generic body to the requested type.
     */
    protected <T> T getBody(
            String accessToken,
            Function<UriBuilder, URI> uriFunction,
            ParameterizedTypeReference<T> bodyType
    ) {
        try {
            return request(accessToken, uriFunction).exchangeForRequiredValue((request, response) -> {
                assertSuccess(response.getStatusCode());
                T body = response.bodyTo(bodyType);
                if (body == null) {
                    throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.INVALID_RESPONSE);
                }
                return body;
            });
        } catch (GitLabDashboardApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.UNAVAILABLE, exception);
        } catch (RestClientException exception) {
            throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.INVALID_RESPONSE, exception);
        }
    }

    /**
     * Executes an authenticated GET request and returns both converted items and GitLab pagination headers.
     */
    protected <T> GitLabPageResult<T> getPage(
            String accessToken,
            Function<UriBuilder, URI> uriFunction,
            ParameterizedTypeReference<List<T>> bodyType,
            int requestedPage,
            int requestedSize
    ) {
        try {
            return request(accessToken, uriFunction).exchangeForRequiredValue((request, response) -> {
                assertSuccess(response.getStatusCode());
                List<T> body = response.bodyTo(bodyType);
                if (body == null) {
                    throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.INVALID_RESPONSE);
                }
                HttpHeaders headers = response.getHeaders();
                return new GitLabPageResult<>(
                        body,
                        headerInt(headers, "X-Page", requestedPage),
                        headerInt(headers, "X-Per-Page", requestedSize),
                        headerLong(headers, "X-Total"),
                        headerInteger(headers, "X-Total-Pages"),
                        hasNext(headers)
                );
            });
        } catch (GitLabDashboardApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.UNAVAILABLE, exception);
        } catch (RestClientException exception) {
            throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.INVALID_RESPONSE, exception);
        }
    }

    protected <T> T postBody(String accessToken, Function<UriBuilder, URI> uriFunction, Object requestBody, Class<T> bodyType) {
        return writeBody(HttpMethod.POST, accessToken, uriFunction, requestBody, bodyType);
    }

    protected <T> T putBody(String accessToken, Function<UriBuilder, URI> uriFunction, Object requestBody, Class<T> bodyType) {
        return writeBody(HttpMethod.PUT, accessToken, uriFunction, requestBody, bodyType);
    }

    protected <T> T patchBody(String accessToken, Function<UriBuilder, URI> uriFunction, Object requestBody, Class<T> bodyType) {
        return writeBody(HttpMethod.PATCH, accessToken, uriFunction, requestBody, bodyType);
    }

    protected void delete(String accessToken, Function<UriBuilder, URI> uriFunction) {
        try {
            client.delete().uri(uriFunction::apply).header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .exchange((request, response) -> {
                        assertSuccess(response.getStatusCode());
                        return null;
                    });
        } catch (GitLabDashboardApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.UNAVAILABLE, exception);
        } catch (RestClientException exception) {
            throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.INVALID_RESPONSE, exception);
        }
    }

    private <T> T writeBody(
            HttpMethod method, String accessToken, Function<UriBuilder, URI> uriFunction, Object requestBody, Class<T> bodyType
    ) {
        try {
            return client.method(method).uri(uriFunction::apply)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .exchange((request, response) -> {
                        assertSuccess(response.getStatusCode());
                        T body = response.bodyTo(bodyType);
                        if (body == null) {
                            throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.INVALID_RESPONSE);
                        }
                        return body;
                    });
        } catch (GitLabDashboardApiException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.UNAVAILABLE, exception);
        } catch (RestClientException exception) {
            throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.INVALID_RESPONSE, exception);
        }
    }

    private RestClient.RequestHeadersSpec<?> request(
            String accessToken,
            Function<UriBuilder, URI> uriFunction
    ) {
        return client.get()
                .uri(uriFunction::apply)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }

    private void assertSuccess(HttpStatusCode statusCode) {
        if (statusCode.isError()) {
            throw new GitLabDashboardApiException(mapFailure(statusCode));
        }
    }

    private GitLabDashboardApiException.Reason mapFailure(HttpStatusCode statusCode) {
        int value = statusCode.value();
        if (value == 403) {
            return GitLabDashboardApiException.Reason.FORBIDDEN;
        }
        if (value == 404) {
            return GitLabDashboardApiException.Reason.NOT_FOUND;
        }
        if (value == 429) {
            return GitLabDashboardApiException.Reason.RATE_LIMITED;
        }
        if (statusCode.is5xxServerError()) {
            return GitLabDashboardApiException.Reason.UNAVAILABLE;
        }
        return GitLabDashboardApiException.Reason.INVALID_RESPONSE;
    }

    private int headerInt(HttpHeaders headers, String name, int defaultValue) {
        Integer value = headerInteger(headers, name);
        return value == null ? defaultValue : value;
    }

    private Integer headerInteger(HttpHeaders headers, String name) {
        String value = headers.getFirst(name);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.INVALID_RESPONSE, exception);
        }
    }

    private Long headerLong(HttpHeaders headers, String name) {
        String value = headers.getFirst(name);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            throw new GitLabDashboardApiException(GitLabDashboardApiException.Reason.INVALID_RESPONSE, exception);
        }
    }

    private boolean hasNext(HttpHeaders headers) {
        String nextPage = headers.getFirst("X-Next-Page");
        return nextPage != null && !nextPage.isBlank();
    }
}
