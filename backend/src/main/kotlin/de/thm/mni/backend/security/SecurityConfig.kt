package de.thm.mni.backend.security

import de.thm.mni.backend.error.AuthErrorHandler
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.web.cors.CorsConfiguration

@Configuration
class SecurityConfig(
    @Value("\${security.cors.allowed-origins:https://localhost:8443,http://localhost:4200}") allowedOrigins: String,
) {
    private val configuredCorsOrigins =
        allowedOrigins
            .split(',')
            .map { origin -> origin.trim() }
            .filter { origin -> origin.isNotEmpty() }

    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
        keycloakJwtAuthenticationConverter: KeycloakJwtAuthenticationConverter,
    ): SecurityFilterChain =
        http
            // API authentication uses bearer tokens in the Authorization header, not browser cookies.
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .cors {
                it.configurationSource {
                    CorsConfiguration().apply {
                        allowedOrigins = configuredCorsOrigins
                        allowedMethods = listOf("GET", "POST", "PUT", "DELETE", "OPTIONS")
                        allowedHeaders = listOf("Authorization", "Content-Type", "Accept")
                        allowCredentials = false
                        maxAge = 3600L
                    }
                }
            }.authorizeHttpRequests {
                it
                    .requestMatchers(
                        "/v3/api-docs",
                        "/v3/api-docs/**",
                        "/swagger-ui",
                        "/swagger-ui/**",
                        "/swagger-ui.html",
                        "/api/v3/api-docs",
                        "/api/v3/api-docs/**",
                        "/api/swagger-ui",
                        "/api/swagger-ui/**",
                        "/api/swagger-ui.html",
                    ).permitAll()
                it.anyRequest().authenticated()
            }.exceptionHandling {
                it.authenticationEntryPoint(AuthErrorHandler())
            }.oauth2ResourceServer {
                it.jwt { jwt ->
                    jwt.jwtAuthenticationConverter(keycloakJwtAuthenticationConverter)
                }
            }.formLogin { it.disable() }
            .httpBasic { it.disable() }
            .build()
}
