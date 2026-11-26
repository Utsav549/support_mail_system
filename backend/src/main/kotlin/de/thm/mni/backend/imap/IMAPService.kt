package de.thm.mni.backend.imap

import de.thm.mni.backend.attachment.Attachment
import de.thm.mni.backend.externalcontact.ExternalContactService
import de.thm.mni.backend.mail.Mail
import de.thm.mni.backend.mail.MailRepository
import de.thm.mni.backend.mail.MailSourceClassifier
import de.thm.mni.backend.mail.enums.MailSource
import de.thm.mni.backend.mail.enums.MailStatus
import de.thm.mni.backend.mail.enums.MailType
import de.thm.mni.backend.mailrecord.MailRecordService
import de.thm.mni.backend.mailrecord.dto.CreateMailRecord
import de.thm.mni.backend.storage.FileStorageService
import de.thm.mni.backend.user.User
import de.thm.mni.backend.user.UserService
import jakarta.mail.Address
import jakarta.mail.Flags
import jakarta.mail.Folder
import jakarta.mail.Message
import jakarta.mail.Multipart
import jakarta.mail.Part
import jakarta.mail.Session
import jakarta.mail.Store
import jakarta.mail.UIDFolder
import jakarta.mail.internet.InternetAddress
import jakarta.mail.search.AndTerm
import jakarta.mail.search.ComparisonTerm
import jakarta.mail.search.FlagTerm
import jakarta.mail.search.ReceivedDateTerm
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.util.HtmlUtils
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.Properties
import java.util.concurrent.atomic.AtomicBoolean

@Service
class IMAPService(
    private val mailRepository: MailRepository,
    private val userService: UserService,
    private val mailRecordService: MailRecordService,
    private val fileStorageService: FileStorageService,
    private val externalContactService: ExternalContactService,
    private val mailSourceClassifier: MailSourceClassifier,
    private val transactionTemplate: TransactionTemplate,
) {
    @Value("\${mail.imap.host:}")
    private lateinit var imapHost: String

    @Value("\${mail.imap.port:993}")
    private lateinit var imapPort: String

    @Value("\${mail.imap.username:}")
    private lateinit var imapUsername: String

    @Value("\${mail.imap.password:}")
    private lateinit var imapPassword: String

    @Value("\${mail.imap.import-from:2026-06-17}")
    private lateinit var importFrom: String

    @Value("\${mail.imap.protocol:imaps}")
    private lateinit var imapProtocol: String

    @Value("\${mail.imap.ssl-enable:true}")
    private var imapSslEnabled: Boolean = true

    @Value("\${mail.imap.starttls-enable:false}")
    private var imapStartTlsEnabled: Boolean = false

    @Value("\${mail.imap.starttls-required:false}")
    private var imapStartTlsRequired: Boolean = false

    private val importInProgress = AtomicBoolean(false)

    @Scheduled(fixedDelayString = "\${mail.imap.poll-delay-ms:10000}")
    fun scheduledFetchUnreadMails() {
        try {
            val stored = fetchAndStoreUnreadMails()

            if (stored > 0) {
                logger.info("IMAP scheduled import stored {} new mails", stored)
            }
        } catch (e: Exception) {
            logger.error("IMAP scheduled import failed", e)
        }
    }

    fun fetchUnreadSubjects(): List<String> {
        val store = createStore()
        var inbox: Folder? = null

        return try {
            val openedInbox = store.getFolder("INBOX")
            inbox = openedInbox
            openedInbox.open(Folder.READ_ONLY)

            searchUnreadMessagesFromImportDate(openedInbox)
                .take(10)
                .map { message -> message.subject ?: "(No subject)" }
        } finally {
            closeMailResources(inbox, store)
        }
    }

    fun fetchAndStoreUnreadMails(): Int {
        if (!importInProgress.compareAndSet(false, true)) {
            logger.info("Skipping IMAP import because another import is already running")
            return 0
        }

        return try {
            fetchAndStoreNewMails()
        } finally {
            importInProgress.set(false)
        }
    }

    private fun fetchAndStoreNewMails(): Int {
        val store = createStore()
        var inbox: Folder? = null
        var storedCount = 0

        try {
            val openedInbox = store.getFolder("INBOX")
            inbox = openedInbox
            openedInbox.open(Folder.READ_WRITE)

            searchUnreadMessagesFromImportDate(openedInbox).forEach { message ->
                try {
                    val externalMessageId = getExternalMessageId(openedInbox, message)

                    if (externalMessageId != null && mailRepository.existsByExternalMessageId(externalMessageId)) {
                        message.setFlag(Flags.Flag.SEEN, true)
                        return@forEach
                    }

                    transactionTemplate.executeWithoutResult {
                        storeMessage(message, externalMessageId)
                    }
                    storedCount++
                    message.setFlag(Flags.Flag.SEEN, true)
                } catch (e: Exception) {
                    logger.error(
                        "Failed to import IMAP message {}; it was not marked as processed",
                        message.messageNumber,
                        e,
                    )
                }
            }
        } finally {
            closeMailResources(inbox, store)
        }

        return storedCount
    }

    private fun storeMessage(
        message: Message,
        externalMessageId: String?,
    ) {
        val sender = extractSender(message.from)
        val senderEmail =
            sender
                ?.email
                ?.let { email -> mailSourceClassifier.normalizeSenderEmail(email) }
                ?.takeIf { email -> email.isNotBlank() }
                ?: "unknown.sender@example.com"
        val senderSource = mailSourceClassifier.classify(senderEmail)
        val senderUser = getOrCreateExternalUser(senderEmail)

        if (sender != null && senderSource == MailSource.EXTERN) {
            externalContactService.recordExternalSender(senderEmail, sender.displayName)
        }

        val mail =
            Mail(
                sender = senderUser,
                subject = message.subject ?: "(No subject)",
                content = extractText(message),
                attachments = mutableListOf(),
            )

        mail.status = MailStatus.SENT
        mail.externalMessageId = externalMessageId

        val savedMail = mailRepository.save(mail)

        saveAttachmentsFromMessage(message, savedMail)
        mailRepository.save(savedMail)

        userService
            .getAllUsers()
            .filter { user ->
                user.id != senderUser.id &&
                    user.internalUser
            }.forEach { receiver ->
                mailRecordService.createMailRecord(
                    CreateMailRecord(
                        mail = savedMail,
                        receiver = receiver,
                        mailType = MailType.TO,
                        read = false,
                    ),
                )
            }
    }

    private fun createStore(): Store {
        val protocol = imapProtocol.trim().lowercase(Locale.ROOT)
        require(protocol == "imap" || protocol == "imaps") {
            "mail.imap.protocol must be either imap or imaps"
        }

        val properties =
            Properties().apply {
                put("mail.store.protocol", protocol)
                put("mail.$protocol.host", imapHost)
                put("mail.$protocol.port", imapPort)
                put("mail.$protocol.ssl.enable", imapSslEnabled.toString())
                put("mail.$protocol.starttls.enable", imapStartTlsEnabled.toString())
                put("mail.$protocol.starttls.required", imapStartTlsRequired.toString())
                put("mail.$protocol.peek", "true")
            }

        val session = Session.getInstance(properties)
        val store = session.getStore(protocol)
        store.connect(imapHost, imapUsername, imapPassword)

        return store
    }

    private fun searchUnreadMessagesFromImportDate(inbox: Folder): Array<Message> {
        val fromDate =
            LocalDate
                .parse(importFrom)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .let { java.util.Date.from(it) }

        return inbox.search(
            AndTerm(
                FlagTerm(Flags(Flags.Flag.SEEN), false),
                ReceivedDateTerm(ComparisonTerm.GE, fromDate),
            ),
        )
    }

    private fun getExternalMessageId(
        inbox: Folder,
        message: Message,
    ): String? {
        val messageId =
            message
                .getHeader("Message-ID")
                ?.firstOrNull()
                ?.trim()
                ?.takeIf { value -> value.isNotBlank() }

        if (messageId != null) {
            return messageId
        }

        val uidFolder = inbox as? UIDFolder ?: return null
        val uidValidity = uidFolder.uidValidity
        val uid = uidFolder.getUID(message)

        if (uidValidity <= 0 || uid <= 0) {
            return null
        }

        return "imap-uid:$imapHost:$imapUsername:$uidValidity:$uid"
    }

    private fun extractSender(addresses: Array<Address>?): ParsedSender? {
        if (addresses == null || addresses.isEmpty()) {
            return null
        }

        val address = addresses.first()

        return if (address is InternetAddress) {
            ParsedSender(
                email = address.address,
                displayName = address.personal,
            )
        } else {
            ParsedSender(
                email = address.toString(),
                displayName = null,
            )
        }
    }

    private data class ParsedSender(
        val email: String,
        val displayName: String?,
    )

    private fun getOrCreateExternalUser(email: String): User {
        val existingUser = userService.getUserByEmail(email)

        if (existingUser != null) {
            return existingUser
        }

        return userService.createUser(
            User(
                firstName = "External",
                lastName = "Sender",
                email = email,
                internalUser = false,
            ),
        )
    }

    private fun extractText(part: Part): String {
        val plainText = extractTextPart(part, "text/plain")

        if (!plainText.isNullOrBlank()) {
            return plainText.trim()
        }

        val html = extractTextPart(part, "text/html") ?: return ""
        return htmlToPlainText(html)
    }

    private fun extractTextPart(
        part: Part,
        mimeType: String,
    ): String? {
        if (Part.ATTACHMENT.equals(part.disposition, ignoreCase = true)) {
            return null
        }

        if (part.fileName != null) {
            return null
        }

        if (part.isMimeType(mimeType)) {
            return part.content?.toString()
        }

        if (part.isMimeType("multipart/*")) {
            val multipart = part.content as? Multipart ?: return null

            for (i in 0 until multipart.count) {
                val result = extractTextPart(multipart.getBodyPart(i), mimeType)

                if (!result.isNullOrBlank()) {
                    return result
                }
            }
        }

        return null
    }

    private fun htmlToPlainText(html: String): String {
        val withoutIgnoredContent = HTML_IGNORED_CONTENT_PATTERN.replace(html, "")
        val withLineBreaks = HTML_LINE_BREAK_PATTERN.replace(withoutIgnoredContent, "\n")
        val withoutTags = HTML_TAG_PATTERN.replace(withLineBreaks, "")

        return HtmlUtils
            .htmlUnescape(withoutTags)
            .replace('\u00A0', ' ')
            .trim()
    }

    private fun saveAttachmentsFromMessage(
        part: Part,
        mail: Mail,
    ) {
        if (part.isMimeType("multipart/*")) {
            val multipart = part.content as? Multipart ?: return

            for (i in 0 until multipart.count) {
                saveAttachmentsFromMessage(multipart.getBodyPart(i), mail)
            }

            return
        }

        val fileName = part.fileName ?: return

        val isAttachment =
            Part.ATTACHMENT.equals(part.disposition, ignoreCase = true) ||
                Part.INLINE.equals(part.disposition, ignoreCase = true) ||
                fileName.isNotBlank()

        if (!isAttachment) {
            return
        }

        val bytes = part.inputStream.readBytes()

        val savedAttachment =
            fileStorageService.saveBytes(
                bytes = bytes,
                originalFilename = fileName,
                contentType = part.contentType,
            )

        val attachment =
            Attachment(
                fileName = savedAttachment.fileName ?: fileName,
                size = savedAttachment.size,
                mimeType = savedAttachment.mimeType ?: part.contentType,
                path = savedAttachment.path,
                mail = mail,
            )

        mail.addAttachment(attachment)
    }

    private fun closeMailResources(
        inbox: Folder?,
        store: Store,
    ) {
        try {
            if (inbox?.isOpen == true) {
                inbox.close(false)
            }
        } catch (e: Exception) {
            logger.warn("Failed to close IMAP inbox", e)
        }

        try {
            if (store.isConnected) {
                store.close()
            }
        } catch (e: Exception) {
            logger.warn("Failed to close IMAP store", e)
        }
    }

    private companion object {
        val logger = LoggerFactory.getLogger(IMAPService::class.java)
        val HTML_IGNORED_CONTENT_PATTERN = Regex("(?is)<(script|style)\\b[^>]*>.*?</\\1>")
        val HTML_LINE_BREAK_PATTERN = Regex("(?i)<br\\s*/?>|</(?:p|div|li|tr)\\s*>")
        val HTML_TAG_PATTERN = Regex("(?s)<[^>]+>")
    }
}
