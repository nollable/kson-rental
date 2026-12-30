package com.kson.rental.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.util.StringUtils;

import java.util.function.Supplier;

/**
 * CSRF-hantering för en SPA, enligt Spring Securitys dokumentation.
 *
 * Frontenden läser token ur cookien XSRF-TOKEN och skickar tillbaka den i headern X-XSRF-TOKEN.
 * Där ligger token i klartext, medan Spring Security 6 som standard väntar sig en XOR-maskad token.
 */
final class SpaCsrfTokenRequestHandler implements CsrfTokenRequestHandler {

    private final CsrfTokenRequestHandler plain = new CsrfTokenRequestAttributeHandler();
    private final CsrfTokenRequestHandler xor = new XorCsrfTokenRequestAttributeHandler();

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
        xor.handle(request, response, csrfToken);
        // Token laddas annars först när någon läser den. Här tvingas den fram så att cookien alltid sätts.
        csrfToken.get();
    }

    @Override
    public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
        boolean sentAsHeader = StringUtils.hasText(request.getHeader(csrfToken.getHeaderName()));
        return (sentAsHeader ? plain : xor).resolveCsrfTokenValue(request, csrfToken);
    }
}
