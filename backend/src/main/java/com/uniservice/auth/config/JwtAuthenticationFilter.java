package com.uniservice.auth.config;

import com.uniservice.auth.service.JwtService;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter{

    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;

    @Override
    protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)
            throws ServletException, IOException{

        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            if (jwtService.isTokenValid(token) && SecurityContextHolder.getContext().getAuthentication() == null) {
                UserDetails userDetails = loadActiveUser(jwtService.extractUsername(token));
                if (userDetails != null) {
                    UsernamePasswordAuthenticationToken authToken =
                            new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
                    authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                }
            }
        }

        chain.doFilter(request,response);
    }

    /**
     * The user behind a still-valid token, or null if they no longer exist or their account was disabled since the
     * token was issued (e.g. after an exit was completed). Leaving the request unauthenticated makes protected
     * endpoints answer 401 instead of honouring the token until it expires.
     */
    private UserDetails loadActiveUser(String username) {
        try {
            UserDetails userDetails = userDetailsService.loadUserByUsername(username);
            boolean active = userDetails.isEnabled() && userDetails.isAccountNonLocked() && userDetails.isAccountNonExpired();
            return active ? userDetails : null;
        } catch (UsernameNotFoundException e) {
            return null;
        }
    }
}
