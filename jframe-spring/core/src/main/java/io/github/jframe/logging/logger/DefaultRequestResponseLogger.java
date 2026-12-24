package io.github.jframe.logging.logger;

import io.github.jframe.logging.ecs.EcsFieldNames;
import io.github.jframe.logging.ecs.EcsFields;
import io.github.jframe.logging.ecs.LogTypeNames;
import io.github.jframe.logging.masker.type.PasswordMasker;
import io.github.jframe.logging.util.HttpUriMasker;
import io.github.jframe.logging.voter.MediaTypeVoter;
import io.github.jframe.logging.wrapper.BufferedClientHttpResponse;
import io.github.jframe.logging.wrapper.ResettableHttpServletRequest;
import io.github.jframe.logging.wrapper.WrappedContentCachingResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.util.function.Predicate;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.*;

import static io.github.jframe.logging.ecs.CallResultTypes.FAILURE;
import static io.github.jframe.logging.ecs.CallResultTypes.SUCCESS;
import static io.github.jframe.logging.ecs.EcsFieldNames.*;

/** General logger. */
@Slf4j
@RequiredArgsConstructor
public class DefaultRequestResponseLogger implements RequestResponseLogger {

    /** The util to use for generating request / response headers log statements. */
    private final HttpRequestResponseHeadersLogger headersLogUtil;

    /** The util to use for generating request / response body log statements. */
    private final HttpRequestResponseBodyLogger bodyLogUtil;

    /** The util to use for generating request / response debug log statements. */
    private final HttpRequestResponseDebugLogger debugLogUtil;

    /** The media type voter to allow request calls to be logged. */
    private final MediaTypeVoter mediaTypeVoter;

    /** The media type voter to suppress body contents for. */
    private final MediaTypeVoter bodyExcludedMediaTypeVoter;

    /** The masker to remove credentials from outbound request URIs. */
    private final PasswordMasker passwordMasker;

    @Override
    public boolean isDebugEnabled() {
        return log.isDebugEnabled();
    }

    @Override
    public void logRequest(final ResettableHttpServletRequest wrappedRequest) throws IOException {
        final String method = wrappedRequest.getMethod();
        final String requestUri = wrappedRequest.getRequestURI();
        final int contentLength = wrappedRequest.getContentLength();
        // contentType can be null (a GET for example, doesn't have a Content-Type header usually)
        final String contentType = wrappedRequest.getContentType();
        final boolean contentTypeCanBeLogged = contentTypeCanBeLogged(voter -> voter.mediaTypeMatches(contentType));
        String requestHeaders = "";
        String requestBody = "";
        try {
            // This might force the request to be read, hence in the try, so the request can be reset.
            requestHeaders = headersLogUtil.getTxRequestHeaders(wrappedRequest);

            EcsFields.tag(LOG_TYPE, LogTypeNames.REQUEST_BODY);
            EcsFields.tag(TX_REQUEST_METHOD, method);
            EcsFields.tag(TX_REQUEST_URI, requestUri);
            EcsFields.tag(TX_REQUEST_SIZE, contentLength);
            EcsFields.tag(TX_REQUEST_HEADERS, requestHeaders);
            if (contentTypeCanBeLogged) {
                requestBody = bodyLogUtil.getTxRequestBody(wrappedRequest);
            }
            addBodyTag(contentTypeCanBeLogged, TX_REQUEST_BODY, requestBody);
        } catch (final Throwable throwable) {
            log.error("Error getting payload for request.", throwable);
            throw throwable;
        } finally {
            log.debug(
                "Invoked '{} {}' with content type '{}' and size of '{}' bytes.",
                method,
                requestUri,
                contentType,
                contentLength
            );
            if (contentTypeCanBeLogged && log.isDebugEnabled()) {
                log.debug("Request is:\n{}", debugLogUtil.getTxRequestDebugOutput(wrappedRequest, requestHeaders, requestBody));
            }

            // Keep request uri in all other logging!
            EcsFields.clear(LOG_TYPE, TX_REQUEST_METHOD, TX_REQUEST_SIZE, TX_REQUEST_HEADERS, TX_REQUEST_BODY);
            wrappedRequest.reset();
        }
    }

    @Override
    public void logRequest(final HttpRequest request, final byte[] body) {
        try {
            EcsFields.tag(LOG_TYPE, LogTypeNames.CALL_REQUEST_BODY);

            final HttpMethod method = request.getMethod();
            EcsFields.tag(CALL_REQUEST_METHOD, method.name());

            final String requestUri = HttpUriMasker.mask(request.getURI(), passwordMasker);
            EcsFields.tag(CALL_REQUEST_URI, requestUri);

            final int contentLength = body.length;
            EcsFields.tag(CALL_REQUEST_SIZE, contentLength);

            final String requestHeaders = headersLogUtil.getCallRequestHeaders(request);
            EcsFields.tag(CALL_REQUEST_HEADERS, requestHeaders);

            // contentType can be null (a GET for example, doesn't have a Content-Type header usually)
            final MediaType contentType = request.getHeaders().getContentType();
            final boolean contentTypeCanBeLogged = contentTypeCanBeLogged(voter -> voter.mediaTypeMatches(contentType));
            final String requestBody = bodyLogUtil.getCallRequestBody(body);
            addBodyTag(contentTypeCanBeLogged, CALL_REQUEST_BODY, requestBody);

            log.debug(
                "Calling '{} {}' with content type '{}' and size of '{}' bytes.",
                method,
                requestUri,
                contentType,
                contentLength
            );
            if (contentTypeCanBeLogged) {
                log.atDebug()
                    .addArgument(() -> debugLogUtil.getCallRequestDebugOutput(method, requestUri, requestHeaders, requestBody))
                    .log("Call is:\n{}");
            }
        } finally {
            EcsFields.clear(
                LOG_TYPE,
                CALL_REQUEST_METHOD,
                CALL_REQUEST_URI,
                CALL_REQUEST_SIZE,
                CALL_REQUEST_HEADERS,
                CALL_REQUEST_BODY
            );
        }
    }

    private boolean contentTypeCanBeLogged(final Predicate<MediaTypeVoter> matches) {
        return matches.test(mediaTypeVoter) && !matches.test(bodyExcludedMediaTypeVoter);
    }

    @Override
    public void logResponse(final HttpServletRequest servletRequest, final WrappedContentCachingResponse wrappedResponse) {
        try {
            EcsFields.tag(LOG_TYPE, LogTypeNames.RESPONSE_BODY);

            final HttpStatus httpStatus = HttpStatus.valueOf(wrappedResponse.getStatus());
            EcsFields.tag(HTTP_STATUS, httpStatus.value());

            if (EcsFields.get(TX_STATUS) == null) {
                EcsFields.tag(TX_STATUS, httpStatus);
            }

            final int contentLength = wrappedResponse.getContentSize();
            EcsFields.tag(TX_RESPONSE_SIZE, contentLength);

            final String responseHeaders = headersLogUtil.getTxResponseHeaders(wrappedResponse);
            EcsFields.tag(TX_RESPONSE_HEADERS, responseHeaders);

            final String contentType = wrappedResponse.getContentType();
            final boolean contentTypeCanBeLogged = contentTypeCanBeLogged(voter -> voter.mediaTypeMatches(contentType));
            final String responseBody = bodyLogUtil.getTxResponseBody(wrappedResponse);
            addBodyTag(contentTypeCanBeLogged, TX_RESPONSE_BODY, responseBody);

            final String requestUri = servletRequest.getRequestURI();

            log.debug(
                "Response '{}' is '{}' with content type '{}' and size of '{}' bytes.",
                requestUri,
                httpStatus,
                contentType,
                contentLength
            );
            if (contentTypeCanBeLogged) {
                log.atDebug()
                    .addArgument(
                        () -> debugLogUtil.getTxResponseDebugOutput(
                            servletRequest.getProtocol(),
                            httpStatus,
                            responseHeaders,
                            responseBody
                        )
                    )
                    .log("Response is:\n{}");
            }
        } finally {
            EcsFields.clear(LOG_TYPE, TX_RESPONSE_SIZE, TX_RESPONSE_HEADERS, TX_RESPONSE_BODY);
        }
    }

    @Override
    public void logResponse(final BufferedClientHttpResponse response) throws IOException {
        try {
            EcsFields.tag(LOG_TYPE, LogTypeNames.CALL_RESPONSE_BODY);

            final MediaType contentType = response.getHeaders().getContentType();
            final boolean contentTypeCanBeLogged = contentTypeCanBeLogged(voter -> voter.mediaTypeMatches(contentType));
            final String responseBody = bodyLogUtil.getCallResponseBody(response);
            addBodyTag(contentTypeCanBeLogged, CALL_RESPONSE_BODY, responseBody);

            final int contentLength = responseBody.length();
            EcsFields.tag(CALL_RESPONSE_SIZE, contentLength);

            final String responseHeaders = headersLogUtil.getCallResponseHeaders(response);
            EcsFields.tag(CALL_RESPONSE_HEADERS, responseHeaders);

            final HttpStatusCode httpStatus = response.getStatusCode();
            EcsFields.tag(CALL_STATUS, httpStatus.is2xxSuccessful() || httpStatus.is3xxRedirection() ? SUCCESS : FAILURE);

            log.debug(
                "Got response '{}' with content type '{}' and size of '{}' bytes.",
                httpStatus,
                contentType,
                contentLength
            );
            if (contentTypeCanBeLogged) {
                log.atDebug()
                    .addArgument(httpStatus)
                    .addArgument(() -> debugLogUtil.getCallResponseDebugOutput(responseHeaders, responseBody))
                    .log("Got response '{}':\n{}");
            }
        } finally {
            EcsFields.clear(
                LOG_TYPE,
                CALL_RESPONSE_SIZE,
                CALL_RESPONSE_HEADERS,
                CALL_RESPONSE_BODY
            );
        }
    }

    private static void addBodyTag(final boolean contentTypeCanBeLogged, final EcsFieldNames tag, final String body) {
        EcsFields.tag(tag, contentTypeCanBeLogged ? body : "invalid mime type for logging");
    }
}
