package com.kson.rental.config;

import com.kson.rental.dao.UserRepo;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;

import java.util.List;

import static org.springframework.security.config.Customizer.withDefaults;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * UserDetailsService bean som hämtar användardata från databasen via UserRepository.
     */
    @Bean
    public UserDetailsService userDetailsService(UserRepo userRepo) {
        return username -> userRepo.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("Användare med namn " + username + " hittades inte."));
    }

    /** Används av LoginController för att kontrollera användarnamn och lösenord. */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    /** Sparar inloggningen i HTTP-sessionen. Webbläsaren får bara ett sessions-id i en HttpOnly-cookie. */
    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /**
     * CSRF-token i en cookie som frontenden får läsa (därför inte HttpOnly). En annan sajt kan få
     * webbläsaren att skicka cookien, men inte läsa den och därmed inte sätta headern X-XSRF-TOKEN.
     */
    @Bean
    public CsrfTokenRepository csrfTokenRepository(
            @Value("${server.servlet.session.cookie.secure}") boolean secureCookies) {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> cookie.secure(secureCookies).sameSite("Lax").path("/"));
        return repository;
    }

    /** Vid inloggning byts både sessions-id (skydd mot session fixation) och CSRF-token. */
    @Bean
    public SessionAuthenticationStrategy sessionAuthenticationStrategy(CsrfTokenRepository csrfTokenRepository) {
        CsrfAuthenticationStrategy csrfStrategy = new CsrfAuthenticationStrategy(csrfTokenRepository);
        csrfStrategy.setRequestHandler(new SpaCsrfTokenRequestHandler());
        return new CompositeSessionAuthenticationStrategy(
                List.of(new ChangeSessionIdAuthenticationStrategy(), csrfStrategy));
    }

    /**
     * Konfigurerar säkerhetsfilterkedjan.
     * Inkluderar:
     * - Öppen åtkomst till landingssidan ("/")
     * - Inloggning via sessionscookie (själva inloggningen sker i LoginController)
     * - CSRF-skydd, eftersom webbläsaren skickar med cookien automatiskt
     * - CORS-konfiguration (endast i profilen dev)
     * - Specifika regler för API-endpoints
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   SecurityContextRepository securityContextRepository,
                                                   CsrfTokenRepository csrfTokenRepository,
                                                   UserRepo userRepo) throws Exception {
        http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
                .securityContext(context -> context.securityContextRepository(securityContextRepository))
                // Sparar annars nekade anrop i en ny session, för en omdirigering som ett API aldrig gör
                .requestCache(AbstractHttpConfigurer::disable)
                // Använder bönan corsConfigurationSource om den finns (bara i profilen dev, se DevCorsConfig).
                // I produktion ligger frontend och backend på samma origin bakom nginx, så ingen CORS behövs.
                .cors(withDefaults())
                .authorizeHttpRequests(authorize -> authorize
                        // Låt Spring Boots felsida svara, annars blir t.ex. 403 (saknad CSRF-token) till 401
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()

                        // Öppna endpoints eller endpoints som har metodkontroll
                        .requestMatchers(HttpMethod.GET, "/api/v1/").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/cars").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/users").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/bookings/**").authenticated()

                        // Bilrelaterade endpoints
                        .requestMatchers(HttpMethod.GET, "/api/v1/cars/**").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/cars").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/cars/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/cars/**").hasRole("ADMIN")

                        // Användarrelaterade endpoints
                        // GET-endpoints för att hämta användare är begränsade (ex. admin eller inloggad användare)
                        .requestMatchers(HttpMethod.GET, "/api/v1/users").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/users/**").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/users/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/users/**").authenticated()

                        // Bokningsrelaterade endpoints
                        .requestMatchers(HttpMethod.POST, "/api/v1/bookings").hasRole("USER")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/bookings/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/bookings/**").hasRole("ADMIN")


                        // Alla övriga endpoints kräver autentisering
                        .anyRequest().authenticated()
                )
                .logout(logout -> logout
                        .logoutUrl("/api/v1/auth/logout")
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(
                        (request, response, authException) -> response.sendError(401, "Unauthorized")))
                .addFilterBefore(new SessionUserRefreshFilter(userRepo), AnonymousAuthenticationFilter.class);

        return http.build();
    }
}
