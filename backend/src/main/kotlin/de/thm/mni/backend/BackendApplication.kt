package de.thm.mni.backend

import io.swagger.v3.oas.annotations.OpenAPIDefinition
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType
import io.swagger.v3.oas.annotations.info.Contact
import io.swagger.v3.oas.annotations.info.Info
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.security.SecurityScheme
import io.swagger.v3.oas.annotations.servers.Server
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.scheduling.annotation.EnableScheduling

@OpenAPIDefinition(
    info =
        Info(
            title = "Mail System API",
            version = "1.0.0",
            description =
                "API for mail management, attachments and IMAP mail fetching. Authentication is handled by Keycloak OpenID Connect.",
            contact =
                Contact(
                    name = "Mail System Team",
                    email = "support@example.com",
                ),
        ),
    security = [
        SecurityRequirement(name = "bearerAuth"),
    ],
    servers = [
        Server(
            url = "/",
            description = "Current reverse-proxy origin",
        ),
    ],
)
@SecurityScheme(
    name = "bearerAuth",
    type = SecuritySchemeType.HTTP,
    scheme = "bearer",
    bearerFormat = "JWT",
)
@SpringBootApplication
@EnableScheduling
class BackendApplication

fun main(args: Array<String>) {
    runApplication<BackendApplication>(*args)
}
