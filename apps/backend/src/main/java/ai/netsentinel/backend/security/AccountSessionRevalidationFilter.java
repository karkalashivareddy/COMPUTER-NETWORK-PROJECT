package ai.netsentinel.backend.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.filter.OncePerRequestFilter;

import tools.jackson.databind.ObjectMapper;

import ai.netsentinel.backend.common.ApiError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Revalidates session account status and authorities against the current user record. */
final class AccountSessionRevalidationFilter extends OncePerRequestFilter {

    private final UserDetailsService users;
    private final ObjectMapper objectMapper;

    AccountSessionRevalidationFilter(UserDetailsService users, ObjectMapper objectMapper) {
        this.users = users;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        if (current == null || !current.isAuthenticated() || current instanceof AnonymousAuthenticationToken) {
            chain.doFilter(request, response);
            return;
        }

        UserDetails currentUser;
        try {
            currentUser = users.loadUserByUsername(current.getName());
        } catch (UsernameNotFoundException ex) {
            rejectRevokedAccount(request, response);
            return;
        }
        if (!currentUser.isEnabled() || !currentUser.isAccountNonExpired() || !currentUser.isAccountNonLocked()
                || !currentUser.isCredentialsNonExpired()) {
            rejectRevokedAccount(request, response);
            return;
        }

        UsernamePasswordAuthenticationToken refreshed = UsernamePasswordAuthenticationToken.authenticated(
                currentUser, null, currentUser.getAuthorities());
        refreshed.setDetails(current.getDetails());
        SecurityContextHolder.getContext().setAuthentication(refreshed);
        chain.doFilter(request, response);
    }

    private void rejectRevokedAccount(HttpServletRequest request, HttpServletResponse response) throws IOException {
        SecurityContextHolder.clearContext();
        var session = request.getSession(false);
        if (session != null) {
            try {
                session.invalidate();
            } catch (IllegalStateException ignored) {
                // A concurrent logout may already have invalidated this session.
            }
        }
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        objectMapper.writeValue(response.getWriter(), ApiError.of("UNAUTHENTICATED",
                "Authentication is required.", request.getHeader("X-Correlation-Id"), Map.of()));
    }
}
