package de.thm.mni.backend.util

import de.thm.mni.backend.mail.Mail
import de.thm.mni.backend.mail.MailRepository
import de.thm.mni.backend.mail.enums.MailStatus
import de.thm.mni.backend.mail.enums.MailType
import de.thm.mni.backend.mailrecord.MailRecord
import de.thm.mni.backend.mailrecord.MailRecordRepository
import de.thm.mni.backend.user.User
import de.thm.mni.backend.user.UserRepository
import de.thm.mni.backend.util.dto.SeedData
import org.slf4j.LoggerFactory
import org.springframework.boot.CommandLineRunner
import org.springframework.core.io.ClassPathResource
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.ObjectMapper
import kotlin.collections.forEach

@Component
class DatabaseInitializer(
    private val userRepository: UserRepository,
    private val mailRepository: MailRepository,
    private val mailRecordRepository: MailRecordRepository,
    private val jdbcTemplate: JdbcTemplate,
    private val objectMapper: ObjectMapper,
) : CommandLineRunner {
    @Transactional
    override fun run(vararg args: String) {
        try {
            jdbcTemplate.execute("ALTER TABLE users DROP COLUMN IF EXISTS password")

            val resource = ClassPathResource("data.json")

            val jsonData: SeedData =
                objectMapper.readValue(
                    resource.inputStream,
                    object : TypeReference<SeedData>() {},
                )
            val usersDto = jsonData.users
            val mailsDto = jsonData.mails

            val usersToSave =
                usersDto
                    .filter { dto -> !userRepository.existsUserByEmail(dto.email) }
                    .map { dto ->
                        User(
                            firstName = dto.firstName,
                            lastName = dto.lastName,
                            email = dto.email,
                        )
                    }

            if (usersToSave.isNotEmpty()) {
                userRepository.saveAll(usersToSave)
            }

            if (mailRepository.count() > 0) {
                return
            }

            mailsDto.forEach { dto ->
                val mail =
                    Mail(
                        sender = userRepository.findUserByEmailIgnoreCase(dto.senderEmail)!!,
                        subject = dto.subject,
                        content = dto.content,
                        attachments = mutableListOf(),
                    )
                if (dto.status == MailStatus.SENT) {
                    mail.status = MailStatus.SENT
                }
                val createdMail = mailRepository.save(mail)
                this.createMailRecords(createdMail, dto.toEmails, dto.ccEmails, dto.bccEmails, dto.replyToEmails)
            }
        } catch (e: Exception) {
            logger.error("Database initialization failed", e)
            throw IllegalStateException("Database initialization failed", e)
        }
    }

    private fun createMailRecords(
        mail: Mail,
        to: List<String>,
        cc: List<String>,
        bcc: List<String>,
        replyTo: List<String>,
    ) {
        to.forEach { addr ->
            mailRecordRepository.save(
                MailRecord(
                    mail = mail,
                    user = userRepository.findUserByEmailIgnoreCase(addr)!!,
                    type = MailType.TO,
                ),
            )
        }

        cc.forEach { addr ->
            mailRecordRepository.save(
                MailRecord(
                    mail = mail,
                    user = userRepository.findUserByEmailIgnoreCase(addr)!!,
                    type = MailType.CC,
                ),
            )
        }

        bcc.forEach { addr ->
            mailRecordRepository.save(
                MailRecord(
                    mail = mail,
                    user = userRepository.findUserByEmailIgnoreCase(addr)!!,
                    type = MailType.BCC,
                ),
            )
        }

        replyTo.forEach { addr ->
            mailRecordRepository.save(
                MailRecord(
                    mail = mail,
                    user = userRepository.findUserByEmailIgnoreCase(addr)!!,
                    type = MailType.REPLY_TO,
                ),
            )
        }
    }

    private companion object {
        val logger = LoggerFactory.getLogger(DatabaseInitializer::class.java)
    }
}
