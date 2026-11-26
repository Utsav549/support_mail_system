package de.thm.mni.backend.security

import de.thm.mni.backend.mailrecord.MailRecordService
import de.thm.mni.backend.user.User
import de.thm.mni.backend.user.UserService
import jakarta.transaction.Transactional
import org.springframework.core.convert.converter.Converter
import org.springframework.security.authentication.AbstractAuthenticationToken
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Component
import org.springframework.security.core.userdetails.User as SpringSecurityUser

@Component
class KeycloakJwtAuthenticationConverter(
    private val userService: UserService,
    private val mailRecordService: MailRecordService,
) : Converter<Jwt, AbstractAuthenticationToken> {
    @Transactional
    override fun convert(jwt: Jwt): AbstractAuthenticationToken {
        val email =
            jwt.getClaimAsString("email")?.trim()?.lowercase()
                ?: throw IllegalArgumentException("The Keycloak access token does not contain an email claim")

        val localUser =
            userService.getUserByEmail(email)
                ?: userService
                    .createUser(
                        User(
                            firstName = jwt.getClaimAsString("given_name") ?: "",
                            lastName = jwt.getClaimAsString("family_name") ?: "",
                            email = email,
                            internalUser = true,
                        ),
                    )

        if (!localUser.internalUser) {
            localUser.internalUser = true
            userService.updateUser(localUser.id!!, localUser)
        }
        mailRecordService.backfillSharedIncomingMailAccess(localUser)

        val authorities = listOf(SimpleGrantedAuthority("ROLE_USER"))
        val principal =
            SpringSecurityUser
                .withUsername(localUser.id.toString())
                .password("")
                .authorities(authorities)
                .build()

        return UsernamePasswordAuthenticationToken.authenticated(principal, jwt, authorities)
    }
}
