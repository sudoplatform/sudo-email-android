/*
 * Copyright © 2025 Anonyome Labs, Inc. All rights reserved.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.sudoplatform.sudoemail

import android.content.Context
import android.net.Uri
import android.os.StrictMode
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.amazonaws.util.Base64
import com.sudoplatform.sudoapiclient.ApiClientManager
import com.sudoplatform.sudoemail.BaseIntegrationTest.Companion.cachedEmailDomains
import com.sudoplatform.sudoemail.BaseIntegrationTest.Companion.fini
import com.sudoplatform.sudoemail.api.ApiClient
import com.sudoplatform.sudoemail.graphql.type.S3EmailObjectInput
import com.sudoplatform.sudoemail.internal.data.common.StringConstants
import com.sudoplatform.sudoemail.internal.data.common.transformers.ErrorTransformer
import com.sudoplatform.sudoemail.internal.util.DefaultEmailMessageDataProcessor
import com.sudoplatform.sudoemail.keys.DefaultServiceKeyManager
import com.sudoplatform.sudoemail.s3.DefaultS3Client
import com.sudoplatform.sudoemail.types.EmailAddress
import com.sudoplatform.sudoemail.types.EmailAlias
import com.sudoplatform.sudoemail.types.EmailAttachment
import com.sudoplatform.sudoemail.types.EmailDomain
import com.sudoplatform.sudoemail.types.EmailFolder
import com.sudoplatform.sudoemail.types.EmailMessage
import com.sudoplatform.sudoemail.types.InternetMessageFormatHeader
import com.sudoplatform.sudoemail.types.ListAPIResult
import com.sudoplatform.sudoemail.types.PartialEmailMessage
import com.sudoplatform.sudoemail.types.PartialResult
import com.sudoplatform.sudoemail.types.SendEmailMessageResult
import com.sudoplatform.sudoemail.types.SymmetricKeyEncryptionAlgorithm
import com.sudoplatform.sudoemail.types.inputs.CreateDraftEmailMessageInput
import com.sudoplatform.sudoemail.types.inputs.GetEmailAddressInput
import com.sudoplatform.sudoemail.types.inputs.GetEmailMessageInput
import com.sudoplatform.sudoemail.types.inputs.ListEmailFoldersForEmailAddressIdInput
import com.sudoplatform.sudoemail.types.inputs.ListEmailMessagesForEmailAddressIdInput
import com.sudoplatform.sudoemail.types.inputs.ListEmailMessagesForEmailFolderIdInput
import com.sudoplatform.sudoemail.types.inputs.ListEmailMessagesInput
import com.sudoplatform.sudoemail.types.inputs.ProvisionEmailAddressInput
import com.sudoplatform.sudoemail.types.inputs.ProvisionEmailAliasInput
import com.sudoplatform.sudoemail.types.inputs.ScheduleSendDraftMessageInput
import com.sudoplatform.sudoemail.types.inputs.SendEmailMessageInput
import com.sudoplatform.sudoemail.types.inputs.SendEmailMessageViaAliasInput
import com.sudoplatform.sudoentitlements.SudoEntitlementsClient
import com.sudoplatform.sudoentitlementsadmin.SudoEntitlementsAdminClient
import com.sudoplatform.sudoentitlementsadmin.types.Entitlement
import com.sudoplatform.sudokeymanager.KeyManagerFactory
import com.sudoplatform.sudologging.AndroidUtilsLogDriver
import com.sudoplatform.sudologging.LogLevel
import com.sudoplatform.sudoprofiles.Sudo
import com.sudoplatform.sudoprofiles.SudoProfilesClient
import com.sudoplatform.sudouser.SudoUserClient
import com.sudoplatform.sudouser.TESTAuthenticationProvider
import io.kotlintest.matchers.numerics.shouldBeGreaterThanOrEqual
import io.kotlintest.shouldBe
import io.kotlintest.shouldNotBe
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import org.awaitility.Awaitility
import org.awaitility.Duration
import org.awaitility.kotlin.await
import org.awaitility.kotlin.has
import org.awaitility.kotlin.untilCallTo
import org.awaitility.kotlin.withAlias
import org.junit.AfterClass
import org.junit.BeforeClass
import org.junit.Rule
import timber.log.Timber
import java.util.Date
import java.util.UUID
import java.util.logging.Logger
import com.sudoplatform.sudoemail.graphql.type.SendEmailMessageInput as SendEmailMessageGraphQlInput

data class MessageDetails(
    val fromAddress: EmailAddress,
    val toAddresses: List<EmailMessage.EmailAddress> = emptyList(),
    val ccAddresses: List<EmailMessage.EmailAddress> = emptyList(),
    val bccAddresses: List<EmailMessage.EmailAddress> = emptyList(),
    val replyToAddresses: List<EmailMessage.EmailAddress> = emptyList(),
    val body: String? = null,
    val attachments: List<EmailAttachment> = emptyList(),
    val inlineAttachments: List<EmailAttachment> = emptyList(),
    val subject: String? = null,
    val replyingMessageId: String? = null,
    val forwardingMessageId: String? = null,
)

/**
 * Test the operation of the [SudoEmailClient].
 */
abstract class BaseIntegrationTest {
    /**
     * Retries a failing integration test before reporting it as failed, to mitigate
     * flakiness in the on-device test suite. Inherited by every subclass, so all
     * integration tests get retry behaviour without per-class configuration.
     */
    @get:Rule
    val retryRule = RetryRule(0)

    protected val toSimulatorAddress = "ooto@simulator.amazonses.com"
    protected val successSimulatorAddress = "success@simulator.amazonses.com"
    protected val ootoResponseSubjectPrefix = "Out of the Office: "
    protected val fromSimulatorAddress = "MAILER-DAEMON@amazonses.com"
    protected val oneClickUnsubscribe = "https://example.com/u?id=123abc"
    protected val mailtoUnsubscribe = "mailto:unsub@example.com"
    protected val landingPageUnsubscribe = "https://example.com/u"
    protected val listUnsubscribePostHeader = "List-Unsubscribe-Post: List-Unsubscribe=One-Click"
    protected val uuidRegex =
        Regex("[0-9a-fA-F]{8}\\b-[0-9a-fA-F]{4}\\b-[0-9a-fA-F]{4}\\b-[0-9a-fA-F]{4}\\b-[0-9a-fA-F]{12}\$")
    protected val serviceQuotaExceededErrorMessage = "Daily message quota exceeded."

    companion object {
        val context: Context = ApplicationProvider.getApplicationContext()

        private const val VERBOSE = false
        private val logLevel = if (VERBOSE) LogLevel.VERBOSE else LogLevel.INFO
        val logger =
            com.sudoplatform.sudologging.Logger("email-test", AndroidUtilsLogDriver(logLevel))

        @JvmStatic
        protected var testSentEmailBucket: String? = null

        @JvmStatic
        protected var region: String? = null

        /**
         * Cache of the supported email domain list, populated on first use within a
         * class run and cleared in [fini]. [provisionEmailAddress] is called hundreds
         * of times across the suite and the domain list is identical for the lifetime
         * of a class, so fetching it once per class avoids a redundant network round
         * trip on every provision. Scoped per-class (cleared in @AfterClass) so it
         * cannot leak stale data across configs/classes.
         */
        @JvmStatic
        private var cachedEmailDomains: List<EmailDomain>? = null

        /**
         * Optional shared [Sudo] for the currently-running test class, created on
         * first use via [sharedSudo] and deleted in [fini]. Integration test classes
         * run sequentially in a single process, so only one class's shared sudo is
         * live at a time. Null for classes that never call [sharedSudo].
         */
        @JvmStatic
        private var sharedSudoInstance: Sudo? = null

        @JvmStatic
        private val clientConfig = SudoEmailClient.readConfiguration(context, logger)

        @JvmStatic
        protected val entitlements =
            listOf(
                Entitlement("sudoplatform.sudo.max", "test", 3),
                Entitlement("sudoplatform.email.emailAddressUserEntitled", "test", 1),
                Entitlement("sudoplatform.email.emailStorageMaxPerUser", "test", 500000),
                Entitlement("sudoplatform.email.emailAddressMaxPerSudo", "test", 3),
                Entitlement("sudoplatform.email.emailStorageMaxPerEmailAddress", "test", 500000),
                Entitlement("sudoplatform.email.emailMessageSendUserEntitled", "test", 1),
                Entitlement("sudoplatform.email.emailMessageReceiveUserEntitled", "test", 1),
                Entitlement("sudoplatform.email.emailAddressMaxProvisionsExpendable", "test", 60),
                Entitlement("sudoplatform.email.emailMaskUserEntitled", "test", 1),
                Entitlement("sudoplatform.email.emailMaskMaxPerUser", "test", 50),
                Entitlement("sudoplatform.email.emailMaskMaxProvisionsExpendable", "test", 100),
            )

        @JvmStatic
        protected val userClient by lazy {
            SudoUserClient
                .builder(context)
                .setNamespace("eml-client-test")
                .build()
        }

        @JvmStatic
        protected val sudoClient by lazy {
            val containerURI = Uri.fromFile(context.cacheDir)
            SudoProfilesClient
                .builder(context, userClient, containerURI)
                .build()
        }

        @JvmStatic
        protected val entitlementsClient by lazy {
            SudoEntitlementsClient
                .builder()
                .setContext(context)
                .setSudoUserClient(userClient)
                .build()
        }

        @JvmStatic
        protected val apiClient by lazy {
            ApiClient(
                ApiClientManager.getClient(
                    context,
                    userClient,
                    SudoEmailClient.CONFIG_EMAIL_SERVICE,
                ),
                logger,
            )
        }

        @JvmStatic
        protected val s3TransientClient by lazy {
            DefaultS3Client(context, userClient, clientConfig.region, clientConfig.transientBucket, logger)
        }

        /**
         * S3 client for the email bucket where drafts (among other things) are stored. Used by
         * [overwriteDraftAsLegacyFormat] to write a draft's S3 object directly, bypassing the
         * normal create/get/update draft use cases, e.g. to simulate a legacy (pre-per-draft-key)
         * draft. Private because its type ([DefaultS3Client]) is fine to expose, but it is kept
         * alongside [serviceKeyManager] (which cannot be exposed - see below) for symmetry.
         */
        @JvmStatic
        private val s3EmailClient by lazy {
            DefaultS3Client(context, userClient, clientConfig.region, clientConfig.emailBucket, logger)
        }

        /**
         * A [DefaultServiceKeyManager] using the same key namespace and database as [emailClient]'s
         * internal key manager (see [SudoEmailClient.DEFAULT_KEY_NAMESPACE] /
         * [SudoEmailClient.DEFAULT_KEYRING_SERVICE_NAME]), so it reads and seals with the same
         * on-device symmetric key the client itself uses. Used by [overwriteDraftAsLegacyFormat]
         * to seal data exactly as the client would, e.g. to simulate a legacy
         * (pre-per-draft-key) draft. Private (rather than protected) because [DefaultServiceKeyManager]
         * is an `internal` type in the `main` source set, which cannot be exposed in a
         * `protected`/public property signature from `androidTest`.
         */
        @JvmStatic
        private val serviceKeyManager by lazy {
            DefaultServiceKeyManager(
                keyRingServiceName = SudoEmailClient.DEFAULT_KEYRING_SERVICE_NAME,
                userClient = userClient,
                keyManager =
                    KeyManagerFactory(context).createAndroidKeyManager(
                        SudoEmailClient.DEFAULT_KEY_NAMESPACE,
                    ),
            )
        }

        @JvmStatic
        protected val entitlementsAdminClient by lazy {
            val adminApiKey = readArgument("ADMIN_API_KEY", "api.key")
            SudoEntitlementsAdminClient.builder(context, adminApiKey).build()
        }

        @JvmStatic
        protected val keyManager by lazy {
            KeyManagerFactory(context).createAndroidKeyManager("eml-client-test")
        }

        @JvmStatic
        protected lateinit var emailClient: SudoEmailClient

        private fun readTextFile(fileName: String): String =
            context.assets.open(fileName).bufferedReader().use {
                it.readText().trim()
            }

        @JvmStatic
        protected fun readArgument(
            argumentName: String,
            fallbackFileName: String?,
        ): String {
            val argumentValue =
                InstrumentationRegistry.getArguments().getString(argumentName)?.trim()
            if (argumentValue != null) {
                return argumentValue
            }
            if (fallbackFileName != null) {
                return readTextFile(fallbackFileName)
            }
            throw IllegalArgumentException("$argumentName property not found")
        }

        private suspend fun register() {
            userClient.isRegistered() shouldBe false

            val privateKey = readArgument("REGISTER_KEY", "register_key.private")
            val keyId = readArgument("REGISTER_KEY_ID", "register_key.id")

            val authProvider =
                TESTAuthenticationProvider(
                    name = "eml-client-test",
                    privateKey = privateKey,
                    publicKey = null,
                    keyManager = keyManager,
                    keyId = keyId,
                )

            userClient.registerWithAuthenticationProvider(authProvider, "eml-client-test")
        }

        @JvmStatic
        protected suspend fun deregister() {
            userClient.deregister()
        }

        private suspend fun signIn() {
            userClient.signInWithKey()
        }

        private suspend fun registerAndSignIn() {
            userClient.isRegistered() shouldBe false
            register()
            userClient.isRegistered() shouldBe true
            signIn()
            userClient.isSignedIn() shouldBe true
        }

        @JvmStatic
        protected suspend fun registerSignInAndEntitle() {
            registerAndSignIn()
            val externalId = entitlementsClient.getExternalId()
            entitlementsAdminClient.applyEntitlementsToUser(externalId, entitlements)
            entitlementsClient.redeemEntitlements()
        }

        @BeforeClass
        @JvmStatic
        fun init() {
            Timber.plant(Timber.DebugTree())
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy
                    .Builder()
                    .detectLeakedClosableObjects()
                    .penaltyLog()
                    .build(),
            )
            if (VERBOSE) {
                Logger.getLogger("com.amazonaws").level = java.util.logging.Level.FINEST
                Logger.getLogger("org.apache.http").level = java.util.logging.Level.FINEST
            }

            runTest {
                sudoClient.reset()
                userClient.reset()
            }

            sudoClient.generateEncryptionKey()
            emailClient =
                SudoEmailClient
                    .builder()
                    .setContext(context)
                    .setSudoUserClient(userClient)
                    .setApiClient(apiClient)
                    .setS3TransientClient(s3TransientClient)
                    .setLogger(logger)
                    .build()

            testSentEmailBucket = clientConfig.testSentEmailBucket
            region = clientConfig.region

            runTest {
                registerSignInAndEntitle()
            }
        }

        @AfterClass
        @JvmStatic
        fun fini() =
            runTest {
                if (userClient.isRegistered()) {
                    deregister()
                }
                // Delete the class's shared sudo (if any) before resetting the clients.
                // Best-effort: it may already be gone if a test deleted it.
                sharedSudoInstance?.let { sudo -> runCatching { sudoClient.deleteSudo(sudo) } }
                sharedSudoInstance = null
                emailClient.reset()
                sudoClient.reset()
                userClient.reset()
                cachedEmailDomains = null
                Timber.uprootAll()
            }

        /**
         * Returns the supported email domain list, fetching it from the service at
         * most once per class run and caching the result. See [cachedEmailDomains].
         */
        @JvmStatic
        private suspend fun getCachedEmailDomains(client: SudoEmailClient): List<EmailDomain> =
            cachedEmailDomains ?: client.listEmailDomains().also { cachedEmailDomains = it }
    }

    protected suspend fun createSudo(sudoInput: Sudo): Sudo = sudoClient.createSudo(sudoInput)

    protected suspend fun getOwnershipProof(sudo: Sudo): String = sudoClient.getOwnershipProof(sudo, "sudoplatform.email.email-address")

    /**
     * Returns a [Sudo] shared across this test class, created once on first use and
     * deleted in [fini]. Lets a class provision per-test addresses without paying for
     * a fresh sudo each test.
     *
     * Created from a dedicated [Sudo] instance so its identity is distinct from any
     * per-test sudos a class also creates and deletes from [TestData.sudo].
     *
     * Constraints for classes that use this:
     * - Do NOT reset `sudoClient` / regenerate its key per test; that invalidates the
     *   shared sudo and its key material.
     * - A single test must stay within the `emailAddressMaxPerSudo` entitlement for
     *   concurrently-provisioned addresses, since they all live under this sudo.
     */
    private val sharedSudoMutex = Mutex()

    protected suspend fun sharedSudo(): Sudo =
        sharedSudoMutex.withLock {
            sharedSudoInstance ?: createSudo(
                Sudo(
                    "Mr",
                    "Theodore",
                    "Bear",
                    "Shopping",
                    null,
                    null,
                ),
            ).also { sharedSudoInstance = it }
        }

    /** Returns a fresh ownership proof for this class's [sharedSudo]. */
    protected suspend fun sharedOwnershipProof(): String = getOwnershipProof(sharedSudo())

    protected suspend fun getEmailDomains(client: SudoEmailClient): List<String> =
        client.listEmailDomains().filter { !it.isAliasDomain }.map { it.domain }

    protected suspend fun getAliasDomains(client: SudoEmailClient): List<String> =
        client.listEmailDomains().filter { it.isAliasDomain }.map { it.domain }

    /**
     * Overwrites an existing draft's S3 object in place so it looks like a draft that was sealed
     * directly with the device symmetric key, the way drafts were sealed before per-draft keys
     * were introduced. The object is left with no `wrapped-key` metadata, matching what a
     * pre-upgrade draft would have.
     *
     * Used by integration tests to exercise the legacy-draft-upgrade path against a live backend
     * without needing a dedicated legacy fixture.
     */
    protected suspend fun overwriteDraftAsLegacyFormat(
        emailAddressId: String,
        draftId: String,
        rfc822Data: ByteArray,
        emailAliasId: String? = null,
    ) {
        val keyId =
            serviceKeyManager.getCurrentSymmetricKeyId()
                ?: throw IllegalStateException("No current device symmetric key found")
        val sealed = serviceKeyManager.encryptWithSymmetricKeyId(keyId, rfc822Data)
        val uploadData = Base64.encode(sealed)

        val key = DefaultS3Client.constructS3KeyForDraftEmailMessage(emailAddressId, draftId, emailAliasId)
        s3EmailClient.upload(
            uploadData,
            key,
            mapOf(
                StringConstants.DRAFT_METADATA_KEY_ID_NAME to keyId,
                StringConstants.DRAFT_METADATA_ALGORITHM_NAME to SymmetricKeyEncryptionAlgorithm.AES_CBC_PKCS7PADDING.toString(),
            ),
        )
    }

    protected suspend fun sendRawEmailMessage(
        emailAddressId: String,
        rawRfc822Data: ByteArray,
    ): String {
        val objectId = "${DefaultS3Client.constructS3PrefixForEmailAddress(emailAddressId)}/${UUID.randomUUID()}"
        val key = s3TransientClient.upload(rawRfc822Data, objectId)
        val mutationResponse =
            apiClient.sendEmailMessageMutation(
                SendEmailMessageGraphQlInput(
                    emailAddressId = emailAddressId,
                    message =
                        S3EmailObjectInput(
                            key = key,
                            region = region!!,
                            bucket = clientConfig.transientBucket,
                        ),
                ),
            )

        if (mutationResponse.hasErrors()) {
            logger.error("errors = ${mutationResponse.errors}")
            throw ErrorTransformer.interpretEmailMessageError(mutationResponse.errors.first())
        }
        return mutationResponse.data.sendEmailMessageV2.sendEmailMessageResult.id
    }

    protected fun generateSafeLocalPart(prefix: String? = null): String {
        val safePrefix = prefix ?: "safe-"
        val safeMap =
            mapOf(
                "-" to "-",
                "0" to "0",
                "1" to "1",
                "2" to "2",
                "3" to "3",
                "4" to "4",
                "5" to "5",
                "6" to "6",
                "7" to "7",
                "8" to "8",
                "9" to "9",
                "a" to "10",
                "b" to "11",
                "c" to "12",
                "d" to "13",
                "e" to "14",
                "f" to "15",
            )
        val pref = if (safePrefix.endsWith("-")) safePrefix else "$safePrefix-"
        val uuid = UUID.randomUUID().toString().map { it.toString() }
        val localPart = (pref + uuid.map { safeMap[it] }.joinToString(""))
        if (localPart.length > 64) {
            return localPart.substring(0, 63)
        }
        return localPart
    }

    protected suspend fun provisionEmailAddress(
        client: SudoEmailClient,
        ownershipProofToken: String,
        address: String? = null,
        alias: String? = null,
        keyId: String? = null,
        prefix: String? = null,
        mixedCaseEmail: Boolean? = false,
        waitForConsistency: Boolean = true,
    ): EmailAddress {
        val emailDomains = getCachedEmailDomains(client)
        emailDomains.size shouldBeGreaterThanOrEqual 1

        val localPart = generateSafeLocalPart(prefix)
        val emailAddress = address ?: (localPart + "@" + emailDomains.first { !it.isAliasDomain }.domain)
        val provisionInput =
            ProvisionEmailAddressInput(
                emailAddress = emailAddress,
                ownershipProofToken = ownershipProofToken,
                displayName = alias,
                keyId = keyId,
            )
        val provisionedEmailAddress = client.provisionEmailAddress(provisionInput)
        if (waitForConsistency) {
            waitForEmailAddress(provisionedEmailAddress.id)
        }
        if (mixedCaseEmail != true) {
            return provisionedEmailAddress
        }
        return EmailAddress(
            provisionedEmailAddress.id,
            provisionedEmailAddress.owner,
            provisionedEmailAddress.owners,
            everySecondCharToUpper(provisionedEmailAddress.emailAddress),
            provisionedEmailAddress.size,
            provisionedEmailAddress.numberOfEmailMessages,
            provisionedEmailAddress.version,
            provisionedEmailAddress.createdAt,
            provisionedEmailAddress.updatedAt,
            provisionedEmailAddress.lastReceivedAt,
            provisionedEmailAddress.displayName,
            provisionedEmailAddress.folders,
        )
    }

    // Helper method to provision an email alias
    protected suspend fun provisionEmailAlias(
        aliasAddress: String,
        realAddress: String,
        ownershipProofToken: String,
        metadata: Map<String, String>? = null,
        expiresAt: Date? = null,
        keyId: String? = null,
    ): EmailAlias {
        val provisionInput =
            ProvisionEmailAliasInput(
                aliasAddress = aliasAddress,
                realAddress = realAddress,
                ownershipProofToken = ownershipProofToken,
                metadata = metadata,
                expiresAt = expiresAt,
                keyId = keyId,
            )
        return emailClient.provisionEmailAlias(provisionInput)
    }

    protected suspend fun sendEmailMessage(
        client: SudoEmailClient,
        fromAddress: EmailAddress,
        toAddresses: List<EmailMessage.EmailAddress> =
            listOf(
                EmailMessage.EmailAddress(
                    successSimulatorAddress,
                ),
            ),
        ccAddresses: List<EmailMessage.EmailAddress> = emptyList(),
        bccAddresses: List<EmailMessage.EmailAddress> = emptyList(),
        replyToAddresses: List<EmailMessage.EmailAddress> = emptyList(),
        body: String? = null,
        attachments: List<EmailAttachment> = emptyList(),
        inlineAttachments: List<EmailAttachment> = emptyList(),
        subject: String? = null,
        replyingMessageId: String? = null,
        forwardingMessageId: String? = null,
    ): SendEmailMessageResult {
        val messageSubject = subject ?: "Hello ${UUID.randomUUID()}"
        val emailBody =
            body ?: buildString {
                for (i in 0 until 500) {
                    appendLine("Body of message ${UUID.randomUUID()}")
                }
            }
        val emailMessageHeader =
            InternetMessageFormatHeader(
                EmailMessage.EmailAddress(fromAddress.emailAddress, fromAddress.displayName),
                toAddresses,
                ccAddresses,
                bccAddresses,
                replyToAddresses,
                messageSubject,
            )
        val sendEmailMessageInput =
            SendEmailMessageInput(
                fromAddress.id,
                emailMessageHeader,
                emailBody,
                attachments,
                inlineAttachments,
                replyingMessageId,
                forwardingMessageId,
            )
        return client.sendEmailMessage(sendEmailMessageInput)
    }

    protected suspend fun sendAliasedEmailMessage(
        client: SudoEmailClient,
        fromAlias: EmailAlias,
        toAddresses: List<EmailMessage.EmailAddress> =
            listOf(
                EmailMessage.EmailAddress(
                    successSimulatorAddress,
                ),
            ),
        ccAddresses: List<EmailMessage.EmailAddress> = emptyList(),
        bccAddresses: List<EmailMessage.EmailAddress> = emptyList(),
        replyToAddresses: List<EmailMessage.EmailAddress> = emptyList(),
        body: String? = null,
        attachments: List<EmailAttachment> = emptyList(),
        inlineAttachments: List<EmailAttachment> = emptyList(),
        subject: String? = null,
        replyingMessageId: String? = null,
        forwardingMessageId: String? = null,
    ): SendEmailMessageResult {
        val messageSubject = subject ?: "Hello ${UUID.randomUUID()}"
        val emailBody =
            body ?: buildString {
                for (i in 0 until 500) {
                    appendLine("Body of message ${UUID.randomUUID()}")
                }
            }
        val emailMessageHeader =
            InternetMessageFormatHeader(
                EmailMessage.EmailAddress(fromAlias.aliasAddress),
                toAddresses,
                ccAddresses,
                bccAddresses,
                replyToAddresses,
                messageSubject,
            )
        val sendEmailMessageInput =
            SendEmailMessageViaAliasInput(
                fromAlias.id,
                emailMessageHeader,
                emailBody,
                attachments,
                inlineAttachments,
                replyingMessageId,
                forwardingMessageId,
            )
        return client.sendEmailMessageViaAlias(sendEmailMessageInput)
    }

    private suspend fun checkForMatchingMessage(
        client: SudoEmailClient,
        folderId: String,
        subjectToFind: String,
    ): Boolean {
        var responseFound = false
        val listResult =
            client.listEmailMessagesForEmailFolderId(
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = folderId,
                ),
            )
        val messagesList =
            when (listResult) {
                is ListAPIResult.Success -> {
                    listResult.result.items
                }

                is ListAPIResult.Partial -> {
                    listResult.result.items
                }
            }
        var listIndex = 0
        while (!responseFound && listIndex < messagesList.size) {
            val message = messagesList[listIndex]
            val subject = message.subject
            responseFound =
                subject == ootoResponseSubjectPrefix + subjectToFind
            listIndex++
        }
        return responseFound
    }

    protected suspend fun getFolderByName(
        client: SudoEmailClient,
        emailAddressId: String,
        folderName: String,
    ): EmailFolder? {
        val listFoldersInput = ListEmailFoldersForEmailAddressIdInput(emailAddressId)
        return client.listEmailFoldersForEmailAddressId(listFoldersInput).items.find { it.folderName == folderName }
    }

    /**
     * Wait for a provisioned email address to become queryable.
     *
     * Provisioning can be eventually consistent: [SudoEmailClient.provisionEmailAddress]
     * may return before the address is retrievable by id, which causes downstream calls
     * (e.g. provisioning a mask against it) to fail with `EmailAddressNotFoundException`.
     * Poll until the address is visible before proceeding.
     */
    protected fun waitForEmailAddress(
        id: String,
        timeout: Duration = Duration.TEN_SECONDS,
    ) {
        Awaitility
            .await("email address $id to be queryable")
            .atMost(timeout)
            .pollInterval(Duration.ONE_SECOND)
            .until {
                runBlocking {
                    emailClient.getEmailAddress(GetEmailAddressInput(id)) != null
                }
            }
    }

    /** Wait for single message to arrive. */
    protected fun waitForMessage(id: String) {
        Awaitility
            .await()
            .atMost(Duration.TEN_SECONDS)
            .pollInterval(Duration.ONE_SECOND)
            .until {
                runBlocking {
                    with(emailClient) {
                        getEmailMessage(GetEmailMessageInput(id)) != null
                    }
                }
            }
    }

    /** Wait for multiple messages matching a condition to arrive. */
    protected fun waitForMessages(
        count: Int,
        listInput: ListEmailMessagesInput = ListEmailMessagesInput(),
        timeout: Duration = Duration.ONE_MINUTE,
        traceId: String? = "",
        predicate: (EmailMessage) -> Boolean = { true },
    ): ListAPIResult<EmailMessage, PartialEmailMessage> {
        val items = mutableListOf<EmailMessage>()
        val failed = mutableListOf<PartialResult<PartialEmailMessage>>()

        await
            .atMost(timeout)
            .pollInterval(Duration.TWO_HUNDRED_MILLISECONDS)
            .withAlias("wait for $count messages with $listInput $traceId")
            .untilCallTo {
                runBlocking {
                    with(emailClient) {
                        items.removeAll { true }
                        failed.removeAll { true }
                        var nextToken: String? = null
                        do {
                            val input =
                                ListEmailMessagesInput(
                                    dateRange = listInput.dateRange,
                                    sortOrder = listInput.sortOrder,
                                    includeDeletedMessages = listInput.includeDeletedMessages,
                                    limit = listInput.limit,
                                    nextToken = nextToken,
                                )

                            when (val listEmailMessages = listEmailMessages(input)) {
                                is ListAPIResult.Success -> {
                                    logger.info(
                                        "Received ${listEmailMessages.result.items.size} messages, nextToken=${listEmailMessages.result.nextToken}",
                                    )
                                    items.addAll(listEmailMessages.result.items)
                                    nextToken = listEmailMessages.result.nextToken
                                }

                                is ListAPIResult.Partial -> {
                                    logger.info(
                                        "Received ${listEmailMessages.result.items.size} messages with ${listEmailMessages.result.failed.size} failures, nextToken=${listEmailMessages.result.nextToken}",
                                    )
                                    items.addAll(listEmailMessages.result.items)
                                    failed.addAll(listEmailMessages.result.failed)
                                    nextToken = listEmailMessages.result.nextToken
                                }
                            }
                        } while (nextToken != null)
                    }
                }
            } has { items.filter(predicate).size == count }
        logger.info("Finished waiting, received ${items.size} messages with ${failed.size} failures")
        if (failed.size > 0) {
            return ListAPIResult.Partial(
                result =
                    ListAPIResult.ListPartialResult(
                        items = items.filter(predicate),
                        failed = failed,
                        nextToken = null,
                    ),
            )
        } else {
            return ListAPIResult.Success(
                result =
                    ListAPIResult.ListSuccessResult(
                        items = items.filter(predicate),
                        nextToken = null,
                    ),
            )
        }
    }

    /** Wait for multiple messages to arrive for a folder */
    protected fun waitForMessagesByFolder(
        count: Int,
        listInput: ListEmailMessagesForEmailFolderIdInput,
        atMost: Duration? = Duration.ONE_MINUTE,
        pollInterval: Duration? = Duration.TWO_HUNDRED_MILLISECONDS,
        traceId: String? = "",
    ): ListAPIResult<EmailMessage, PartialEmailMessage> {
        val items = mutableListOf<EmailMessage>()
        val failed = mutableListOf<PartialResult<PartialEmailMessage>>()

        await
            .atMost(atMost)
            .pollInterval(pollInterval)
            .withAlias("wait for $count messages in folder ${listInput.folderId} $traceId")
            .untilCallTo {
                runBlocking {
                    with(emailClient) {
                        items.removeAll { true }
                        failed.removeAll { true }
                        var nextToken: String? = null
                        do {
                            val input =
                                ListEmailMessagesForEmailFolderIdInput(
                                    folderId = listInput.folderId,
                                    filter = listInput.filter,
                                    dateRange = listInput.dateRange,
                                    sortOrder = listInput.sortOrder,
                                    includeDeletedMessages = listInput.includeDeletedMessages,
                                    limit = listInput.limit,
                                    nextToken = nextToken,
                                )

                            when (val listEmailMessages = listEmailMessagesForEmailFolderId(input)) {
                                is ListAPIResult.Success -> {
                                    items.addAll(listEmailMessages.result.items)
                                    nextToken = listEmailMessages.result.nextToken
                                }

                                is ListAPIResult.Partial -> {
                                    items.addAll(listEmailMessages.result.items)
                                    failed.addAll(listEmailMessages.result.failed)
                                    nextToken = listEmailMessages.result.nextToken
                                }
                            }
                        } while (nextToken != null)
                    }
                }
            } has { items.size == count }

        if (failed.size > 0) {
            return ListAPIResult.Partial(
                result =
                    ListAPIResult.ListPartialResult(
                        items = items,
                        failed = failed,
                        nextToken = null,
                    ),
            )
        } else {
            return ListAPIResult.Success(
                result =
                    ListAPIResult.ListSuccessResult(
                        items = items,
                        nextToken = null,
                    ),
            )
        }
    }

    /** Wait for multiple messages to arrive for an address */
    protected fun waitForMessagesByAddress(
        count: Int,
        listInput: ListEmailMessagesForEmailAddressIdInput,
        traceId: String? = "",
    ): ListAPIResult<EmailMessage, PartialEmailMessage> {
        val items = mutableListOf<EmailMessage>()
        val failed = mutableListOf<PartialResult<PartialEmailMessage>>()

        await
            .atMost(Duration.ONE_MINUTE)
            .pollInterval(Duration.TWO_HUNDRED_MILLISECONDS)
            .withAlias("wait for $count messages with for email address ${listInput.emailAddressId} $traceId")
            .untilCallTo {
                runBlocking {
                    with(emailClient) {
                        items.removeAll { true }
                        failed.removeAll { true }
                        var nextToken: String? = null
                        do {
                            val input =
                                ListEmailMessagesForEmailAddressIdInput(
                                    emailAddressId = listInput.emailAddressId,
                                    dateRange = listInput.dateRange,
                                    sortOrder = listInput.sortOrder,
                                    includeDeletedMessages = listInput.includeDeletedMessages,
                                    limit = listInput.limit,
                                    nextToken = nextToken,
                                )

                            when (val listEmailMessages = listEmailMessagesForEmailAddressId(input)) {
                                is ListAPIResult.Success -> {
                                    items.addAll(listEmailMessages.result.items)
                                    nextToken = listEmailMessages.result.nextToken
                                }

                                is ListAPIResult.Partial -> {
                                    items.addAll(listEmailMessages.result.items)
                                    failed.addAll(listEmailMessages.result.failed)
                                    nextToken = listEmailMessages.result.nextToken
                                }
                            }
                        } while (nextToken != null)
                    }
                }
            } has { items.size == count }

        if (failed.size > 0) {
            return ListAPIResult.Partial(
                result =
                    ListAPIResult.ListPartialResult(
                        items = items,
                        failed = failed,
                        nextToken = null,
                    ),
            )
        } else {
            return ListAPIResult.Success(
                result =
                    ListAPIResult.ListSuccessResult(
                        items = items,
                        nextToken = null,
                    ),
            )
        }
    }

    protected suspend fun scheduleSendDraftMessage(
        senderAddress: EmailAddress,
        to: List<String>? = null,
        emailAliasId: String? = null,
        sendAt: Date =
            Date(
                Date().time +
                    java.time.Duration
                        .ofDays(1)
                        .toMillis(),
            ),
    ): String {
        val rfc822Data =
            DefaultEmailMessageDataProcessor(context).encodeToInternetMessageData(
                from = senderAddress.emailAddress,
                to = to ?: listOf(senderAddress.emailAddress),
            )
        val createDraftEmailMessageInput =
            CreateDraftEmailMessageInput(
                rfc822Data,
                senderAddress.id,
                emailAliasId,
            )
        val draftId = emailClient.createDraftEmailMessage(createDraftEmailMessageInput)

        draftId shouldNotBe null

        val input =
            ScheduleSendDraftMessageInput(
                id = draftId,
                emailAddressId = senderAddress.id,
                emailAliasId = emailAliasId,
                sendAt = sendAt,
            )

        val response = emailClient.scheduleSendDraftMessage(input)
        response shouldNotBe null
        response.id shouldBe draftId
        return draftId
    }

    protected fun everySecondCharToUpper(s: String): String =
        s.mapIndexed { i, c -> if (i % 2 == 1) c.uppercaseChar() else c }.joinToString("")
}
