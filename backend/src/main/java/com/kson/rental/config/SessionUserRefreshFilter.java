package com.kson.rental.config;

import com.kson.rental.dao.UserRepo;
import com.kson.rental.entities.User;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Objects;
import java.util.Optional;

/**
 * Läser om den inloggade användaren från databasen vid varje anrop.
 *
 * Sessionen innehåller en kopia av användaren från inloggningen. Utan filtret skulle en borttagen
 * användare, eller en admin som blivit av med sin roll, behålla sin behörighet tills sessionen går ut.
 * Sessionen avslutas om användaren är borttagen eller har bytt lösenord.
 *
 * Är med flit ingen @Component: då skulle Spring Boot även registrera filtret utanför säkerhetskedjan.
 */
class SessionUserRefreshFilter extends OncePerRequestFilter {

    private final UserRepo userRepo;

    SessionUserRefreshFilter(UserRepo userRepo) {
        this.userRepo = userRepo;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof User sessionUser) {
            Optional<User> current = userRepo.findById(sessionUser.getId())
                    .filter(user -> Objects.equals(user.getPassword(), sessionUser.getPassword()));

            if (current.isPresent()) {
                User user = current.get();
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(
                        UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
                SecurityContextHolder.setContext(context);
            } else {
                SecurityContextHolder.clearContext();
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
            }
        }

        chain.doFilter(request, response);
    }
}
