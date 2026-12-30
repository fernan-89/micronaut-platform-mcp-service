package com.thinklab.access;

import com.thinklab.domain.exception.AccessKeyRejectedException;
import com.thinklab.kit.security.SecurityProperties;
import com.thinklab.kit.telemetry.RequestTrace;
import com.thinklab.kit.web.ProblemDocument;
import io.micronaut.http.HttpHeaders;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.MutableHttpResponse;
import io.micronaut.http.annotation.Filter;
import io.micronaut.http.filter.HttpServerFilter;
import io.micronaut.http.filter.ServerFilterChain;
import io.micronaut.http.filter.ServerFilterPhase;
import org.reactivestreams.Publisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.util.Locale;
import java.util.Map;

/**
 * The door of the MCP endpoint (ADR-001). Nothing behind it runs without the owner of a valid key, who is left in the request for the
 * tools ({@link Caller#of}):
 * <ul>
 *   <li>with the security of the platform off, nobody is answered (503): there is no key to tell one company from another;</li>
 *   <li>a request with an {@code Origin} comes from a page in a browser, which no assistant is, and is refused (403), as the protocol
 *       asks against DNS rebinding;</li>
 *   <li>a key that is missing, unknown, expired or cancelled is the same 401.</li>
 * </ul>
 */
@Filter("/platform-mcp/**")
public class AccessKeyFilter implements HttpServerFilter {

    private static final Logger log = LoggerFactory.getLogger(AccessKeyFilter.class);
    private static final String BEARER = "bearer ";

    private final AccessKeyExchange exchange;
    private final SecurityProperties security;

    public AccessKeyFilter(AccessKeyExchange exchange, SecurityProperties security) {
        this.exchange = exchange;
        this.security = security;
    }

    @Override
    public int getOrder() {
        return ServerFilterPhase.SECURITY.order() + 1;
    }

    @Override
    public Publisher<MutableHttpResponse<?>> doFilter(HttpRequest<?> request, ServerFilterChain chain) {
        if (!security.isEnabled()) {
            log.error("[ACTION: AUTHENTICATE] - Refused: the MCP server only works with THINKLAB_SECURITY_ENABLED=true.");
            return Mono.just(problem(request, HttpStatus.SERVICE_UNAVAILABLE, "ERR-MCP-00503", "The MCP server only works with the security of the platform turned on."));
        }
        if (request.getHeaders().contains(HttpHeaders.ORIGIN)) {
            return Mono.just(problem(request, HttpStatus.FORBIDDEN, "ERR-MCP-00403", "The MCP server does not answer to pages in a browser."));
        }
        return exchange.callerOf(bearerOf(request))
                .doOnNext(request::setUserPrincipal)
                .flatMap(caller -> Mono.<MutableHttpResponse<?>>from(chain.proceed(request)))
                .doOnError(AccessKeyRejectedException.class, rejected -> log.warn("[ACTION: AUTHENTICATE] - Rejected: the access key is missing or opens nothing."))
                .onErrorResume(AccessKeyRejectedException.class, rejected -> Mono.just(
                        problem(request, HttpStatus.UNAUTHORIZED, rejected.getErrorCode(), rejected.getMessage()).header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")));
    }

    private static String bearerOf(HttpRequest<?> request) {
        String authorization = request.getHeaders().get(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.toLowerCase(Locale.ROOT).startsWith(BEARER)) {
            return null;
        }
        return authorization.substring(BEARER.length()).trim();
    }

    private static MutableHttpResponse<?> problem(HttpRequest<?> request, HttpStatus status, String code, String detail) {
        Map<String, Object> body = ProblemDocument.of(status, code, detail, request.getPath(), RequestTrace.idOf(request));
        return HttpResponse.<Map<String, Object>>status(status).body(body);
    }
}
