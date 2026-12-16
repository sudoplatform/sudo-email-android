/*
 * Copyright © 2025 Anonyome Labs, Inc. All rights reserved.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.sudoplatform.sudoemail.internal.domain.useCases.draftMessage

import com.sudoplatform.sudoemail.BaseTests
import com.sudoplatform.sudoemail.SudoEmailClient
import com.sudoplatform.sudoemail.data.DataFactory
import com.sudoplatform.sudoemail.data.EntityDataFactory
import com.sudoplatform.sudoemail.internal.data.common.StringConstants
import com.sudoplatform.sudoemail.internal.domain.entities.configuration.ConfigurationDataService
import com.sudoplatform.sudoemail.internal.domain.entities.draftMessage.DraftEmailMessageService
import com.sudoplatform.sudoemail.internal.domain.entities.emailAddress.EmailAddressService
import com.sudoplatform.sudoemail.internal.domain.entities.emailMessage.EmailAttachmentEntity
import com.sudoplatform.sudoemail.internal.domain.entities.emailMessage.SimplifiedEmailMessageEntity
import com.sudoplatform.sudoemail.internal.domain.useCases.emailAddress.LookupEmailAddressesPublicInfoUseCase
import com.sudoplatform.sudoemail.internal.util.EmailMessageDataProcessor
import com.sudoplatform.sudoemail.keys.ServiceKeyManager
import com.sudoplatform.sudoemail.secure.EmailCryptoService
import com.sudoplatform.sudoemail.secure.types.SecurePackage
import com.sudoplatform.sudokeymanager.KeyNotFoundException
import io.kotlintest.shouldBe
import io.kotlintest.shouldThrow
import kotlinx.coroutines.test.runTest
import org.apache.commons.codec.binary.Base64
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyString
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.check
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.robolectric.RobolectricTestRunner

/**
 * Test the correct operation of [SaveDraftEmailMessageUseCase]
 * using mocks and spies.
 */
@RunWith(RobolectricTestRunner::class)
class SaveDraftEmailMessageUseCaseTest : BaseTests() {
    private val rfc822Data = DataFactory.unsealedHeaderDetailsString.toByteArray()
    private val mockSealedData = mockSeal(DataFactory.unsealedHeaderDetailsString).toByteArray()

    private val mockConfigurationData by before {
        EntityDataFactory.getConfigurationDataEntity()
    }

    private val mockExternalSimplifiedEmailMessage by before {
        SimplifiedEmailMessageEntity(
            from = listOf(mockSenderAddress),
            to = listOf(mockExternalRecipientAddress),
            cc = emptyList(),
            bcc = emptyList(),
            subject = "Test Subject",
            body = "Test Body",
            isHtml = false,
            attachments = emptyList(),
            inlineAttachments = emptyList(),
        )
    }

    private val mockInternalSimplifiedEmailMessage by before {
        SimplifiedEmailMessageEntity(
            from = listOf(mockSenderAddress),
            to = listOf(mockInternalRecipientAddress),
            cc = emptyList(),
            bcc = emptyList(),
            subject = "Test Subject",
            body = "Test Body",
            isHtml = false,
            attachments = emptyList(),
            inlineAttachments = emptyList(),
        )
    }
    private val mockInternalMixedCaseEmailMessage by before {
        SimplifiedEmailMessageEntity(
            from = listOf(mockSenderAddress),
            to = listOf(mockMixedCaseInternalRecipientAddress),
            cc = emptyList(),
            bcc = emptyList(),
            subject = "Test Subject",
            body = "Test Body",
            isHtml = false,
            attachments = emptyList(),
            inlineAttachments = emptyList(),
        )
    }

    private val publicInfoEntities by before {
        listOf(
            EntityDataFactory.getEmailAddressPublicInfoEntity(
                emailAddress = mockSenderAddress,
            ),
            EntityDataFactory.getEmailAddressPublicInfoEntity(
                emailAddress = mockInternalRecipientAddress,
            ),
        )
    }

    private val emailAttachment =
        EmailAttachmentEntity(
            "fileName.jpg",
            "contentId",
            "mimeType",
            false,
            ByteArray(1),
        )

    private val mockEmailMessageDataProcessor by before {
        mock<EmailMessageDataProcessor>().stub {
            on { parseInternetMessageData(any()) } doReturn mockExternalSimplifiedEmailMessage
            on {
                encodeToInternetMessageData(
                    anyString(),
                    any(),
                    any(),
                    any(),
                    anyString(),
                    anyString(),
                    any(),
                    any(),
                    any(),
                    any(),
                    anyOrNull(),
                    anyOrNull(),
                )
            } doReturn rfc822Data
        }
    }

    private val mockDraftEmailMessageService by before {
        mock<DraftEmailMessageService>().stub {
            onBlocking { save(any()) } doReturn "s3Key"
        }
    }

    private val mockEmailAddressService by before {
        mock<EmailAddressService>()
    }

    private val mockLookupEmailAddressesPublicInfoUseCase by before {
        mock<LookupEmailAddressesPublicInfoUseCase>().stub {
            onBlocking {
                execute(
                    any(),
                )
            } doAnswer {
                publicInfoEntities
            }
        }
    }

    private val mockConfigurationDataService by before {
        mock<ConfigurationDataService>().stub {
            onBlocking { getConfigurationData() } doReturn mockConfigurationData
            onBlocking { getConfiguredEmailDomains() } doReturn listOf(mockInternalDomain)
        }
    }

    private val mockEmailCryptoService by before {
        mock<EmailCryptoService>().stub {
            onBlocking { encrypt(any<ByteArray>(), any()) } doReturn
                SecurePackage(
                    setOf(
                        emailAttachment,
                    ),
                    emailAttachment,
                )
        }
    }

    private val mockPerDraftKey = ByteArray(32) { it.toByte() }
    private val mockWrappedPerDraftKeyBytes = "wrapped-per-draft-key".toByteArray()

    private val mockServiceKeyManager by before {
        mock<ServiceKeyManager>().stub {
            on { createRandomData(any<Int>()) } doReturn mockPerDraftKey
            on { getCurrentSymmetricKeyId() } doReturn mockSymmetricKeyId
            on { getSymmetricKeyData(any()) } doReturn ByteArray(32)
            on { encryptWithSymmetricKeyId(any(), any(), anyOrNull()) } doReturn mockWrappedPerDraftKeyBytes
            on { encryptWithSymmetricKey(any(), any(), anyOrNull()) } doReturn mockSealedData
            on { decryptWithSymmetricKeyId(any(), any()) } doReturn mockPerDraftKey
        }
    }

    private val useCase by before {
        SaveDraftEmailMessageUseCase(
            draftEmailMessageService = mockDraftEmailMessageService,
            emailAddressService = mockEmailAddressService,
            emailMessageDataProcessor = mockEmailMessageDataProcessor,
            configurationDataService = mockConfigurationDataService,
            serviceKeyManager = mockServiceKeyManager,
            logger = mockLogger,
            lookupEmailAddressesPublicInfoUseCase = mockLookupEmailAddressesPublicInfoUseCase,
        )
    }

    @After
    fun fini() {
        verifyNoMoreInteractionsOnBaseMocks()
        verifyNoMoreInteractions(
            mockDraftEmailMessageService,
            mockEmailAddressService,
            mockLookupEmailAddressesPublicInfoUseCase,
            mockConfigurationDataService,
            mockEmailMessageDataProcessor,
            mockEmailCryptoService,
            mockServiceKeyManager,
        )
    }

    @Test
    fun `execute() should save external draft and return s3Key`() =
        runTest {
            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            val result = useCase.execute(input)

            result.s3Key shouldBe "s3Key"

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockServiceKeyManager).getCurrentSymmetricKeyId()
            verify(mockServiceKeyManager).createRandomData(any<Int>())
            verify(mockServiceKeyManager).encryptWithSymmetricKeyId(any(), any(), anyOrNull())
            verify(mockServiceKeyManager).encryptWithSymmetricKey(any(), any(), anyOrNull())
            verify(mockDraftEmailMessageService).save(
                check {
                    it.uploadData shouldBe Base64.encodeBase64(mockSealedData)
                    it.s3Key shouldBe "s3Key"
                    it.metadataObject[StringConstants.DRAFT_METADATA_KEY_ID_NAME] shouldBe mockSymmetricKeyId
                    it.metadataObject[StringConstants.DRAFT_METADATA_WRAPPED_KEY_NAME] shouldBe
                        String(Base64.encodeBase64(mockWrappedPerDraftKeyBytes))
                },
            )
        }

    @Test
    fun `execute() should save internal draft with encryption and return s3Key`() =
        runTest {
            mockEmailMessageDataProcessor.stub {
                on { parseInternetMessageData(any()) } doReturn mockInternalSimplifiedEmailMessage
                onBlocking {
                    processMessageData(
                        any(),
                        any(),
                        any(),
                    )
                } doReturn rfc822Data
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            val result = useCase.execute(input)

            result.s3Key shouldBe "s3Key"

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockLookupEmailAddressesPublicInfoUseCase).execute(any())
            verify(mockEmailMessageDataProcessor).processMessageData(any(), any(), any())
            verify(mockServiceKeyManager).getCurrentSymmetricKeyId()
            verify(mockServiceKeyManager).createRandomData(any<Int>())
            verify(mockServiceKeyManager).encryptWithSymmetricKeyId(any(), any(), anyOrNull())
            verify(mockServiceKeyManager).encryptWithSymmetricKey(any(), any(), anyOrNull())
            verify(mockDraftEmailMessageService).save(
                check {
                    it.uploadData shouldBe Base64.encodeBase64(mockSealedData)
                    it.s3Key shouldBe "s3Key"
                    it.metadataObject[StringConstants.DRAFT_METADATA_KEY_ID_NAME] shouldBe mockSymmetricKeyId
                    it.metadataObject[StringConstants.DRAFT_METADATA_WRAPPED_KEY_NAME] shouldBe
                        String(Base64.encodeBase64(mockWrappedPerDraftKeyBytes))
                },
            )
        }

    @Test
    fun `execute() should treat mixed-case internal recipients as internal and save internal draft with encryption and return s3Key`() =
        runTest {
            mockEmailMessageDataProcessor.stub {
                on { parseInternetMessageData(any()) } doReturn mockInternalMixedCaseEmailMessage
                onBlocking {
                    processMessageData(
                        any(),
                        any(),
                        any(),
                    )
                } doReturn rfc822Data
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            val result = useCase.execute(input)

            result.s3Key shouldBe "s3Key"

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockLookupEmailAddressesPublicInfoUseCase).execute(any())
            verify(mockEmailMessageDataProcessor).processMessageData(any(), any(), any())
            verify(mockServiceKeyManager).getCurrentSymmetricKeyId()
            verify(mockServiceKeyManager).createRandomData(any<Int>())
            verify(mockServiceKeyManager).encryptWithSymmetricKeyId(any(), any(), anyOrNull())
            verify(mockServiceKeyManager).encryptWithSymmetricKey(any(), any(), anyOrNull())
            verify(mockDraftEmailMessageService).save(
                check {
                    it.uploadData shouldBe Base64.encodeBase64(mockSealedData)
                    it.s3Key shouldBe "s3Key"
                    it.metadataObject[StringConstants.DRAFT_METADATA_KEY_ID_NAME] shouldBe mockSymmetricKeyId
                    it.metadataObject[StringConstants.DRAFT_METADATA_WRAPPED_KEY_NAME] shouldBe
                        String(Base64.encodeBase64(mockWrappedPerDraftKeyBytes))
                },
            )
        }

    @Test
    fun `execute() should throw when internal recipient limit exceeded`() =
        runTest {
            val tooManyRecipients =
                (1..11).map { "recipient$it@$mockInternalDomain" }
            val mockMessageWithTooManyRecipients =
                SimplifiedEmailMessageEntity(
                    from = listOf(mockSenderAddress),
                    to = tooManyRecipients,
                    cc = emptyList(),
                    bcc = emptyList(),
                    subject = "Test Subject",
                    body = "Test Body",
                    isHtml = false,
                    attachments = emptyList(),
                    inlineAttachments = emptyList(),
                )
            val tooManyPublicInfo =
                (1..11).map { EntityDataFactory.getEmailAddressPublicInfoEntity(emailAddress = "recipient$it@$mockInternalDomain") }

            mockEmailAddressService.stub {
                onBlocking {
                    lookupPublicInfo(
                        any(),
                    )
                } doReturn tooManyPublicInfo + EntityDataFactory.getEmailAddressPublicInfoEntity(emailAddress = mockSenderAddress)
            }

            mockEmailMessageDataProcessor.stub {
                on { parseInternetMessageData(any()) } doReturn mockMessageWithTooManyRecipients
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            val exception =
                shouldThrow<SudoEmailClient.EmailMessageException.LimitExceededException> {
                    useCase.execute(input)
                }

            exception.message shouldBe "${StringConstants.RECIPIENT_LIMIT_EXCEEDED_ERROR_MSG}10"

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockLookupEmailAddressesPublicInfoUseCase).execute(any())
        }

    @Test
    fun `execute() should handle mixed recipients with cc and bcc`() =
        runTest {
            val mockMixedMessage =
                SimplifiedEmailMessageEntity(
                    from = listOf(mockSenderAddress),
                    to = listOf(mockExternalRecipientAddress),
                    cc = listOf("cc@$mockExternalDomain"),
                    bcc = listOf("bcc@$mockExternalDomain"),
                    subject = "Test Subject",
                    body = "Test Body",
                    isHtml = false,
                    attachments = emptyList(),
                    inlineAttachments = emptyList(),
                )

            mockEmailMessageDataProcessor.stub {
                on { parseInternetMessageData(any()) } doReturn mockMixedMessage
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            val result = useCase.execute(input)

            result.s3Key shouldBe "s3Key"

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockServiceKeyManager).getCurrentSymmetricKeyId()
            verify(mockServiceKeyManager).createRandomData(any<Int>())
            verify(mockServiceKeyManager).encryptWithSymmetricKeyId(any(), any(), anyOrNull())
            verify(mockServiceKeyManager).encryptWithSymmetricKey(any(), any(), anyOrNull())
            verify(mockDraftEmailMessageService).save(any())
        }

    @Test
    fun `execute() should handle internal recipients with cc and bcc`() =
        runTest {
            val mockInternalMixedMessage =
                SimplifiedEmailMessageEntity(
                    from = listOf(mockSenderAddress),
                    to = listOf(mockInternalRecipientAddress),
                    cc = listOf("cc@$mockInternalDomain"),
                    bcc = listOf("bcc@$mockInternalDomain"),
                    subject = "Test Subject",
                    body = "Test Body",
                    isHtml = false,
                    attachments = emptyList(),
                    inlineAttachments = emptyList(),
                )

            mockEmailMessageDataProcessor.stub {
                on { parseInternetMessageData(any()) } doReturn mockInternalMixedMessage
                onBlocking {
                    processMessageData(
                        any(),
                        any(),
                        any(),
                    )
                } doReturn rfc822Data
            }

            mockLookupEmailAddressesPublicInfoUseCase.stub {
                onBlocking {
                    execute(
                        any(),
                    )
                } doAnswer {
                    listOf(
                        EntityDataFactory.getEmailAddressPublicInfoEntity(emailAddress = mockSenderAddress),
                        EntityDataFactory.getEmailAddressPublicInfoEntity(emailAddress = mockInternalRecipientAddress),
                        EntityDataFactory.getEmailAddressPublicInfoEntity(emailAddress = "cc@$mockInternalDomain"),
                        EntityDataFactory.getEmailAddressPublicInfoEntity(emailAddress = "bcc@$mockInternalDomain"),
                    )
                }
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            val result = useCase.execute(input)

            result.s3Key shouldBe "s3Key"

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockLookupEmailAddressesPublicInfoUseCase).execute(any())
            verify(mockEmailMessageDataProcessor).processMessageData(any(), any(), any())
            verify(mockServiceKeyManager).getCurrentSymmetricKeyId()
            verify(mockServiceKeyManager).createRandomData(any<Int>())
            verify(mockServiceKeyManager).encryptWithSymmetricKeyId(any(), any(), anyOrNull())
            verify(mockServiceKeyManager).encryptWithSymmetricKey(any(), any(), anyOrNull())
            verify(mockDraftEmailMessageService).save(any())
        }

    @Test
    fun `execute() should handle mixed-case internal recipients with cc and bcc`() =
        runTest {
            val mockInternalMixedMessage =
                SimplifiedEmailMessageEntity(
                    from = listOf(mockSenderAddress),
                    to = listOf(mockInternalRecipientAddress),
                    cc = listOf("cC@$mockMixedCaseInternalDomain"),
                    bcc = listOf("Bcc@$mockMixedCaseInternalDomain"),
                    subject = "Test Subject",
                    body = "Test Body",
                    isHtml = false,
                    attachments = emptyList(),
                    inlineAttachments = emptyList(),
                )

            mockEmailMessageDataProcessor.stub {
                on { parseInternetMessageData(any()) } doReturn mockInternalMixedMessage
                onBlocking {
                    processMessageData(
                        any(),
                        any(),
                        any(),
                    )
                } doReturn rfc822Data
            }

            mockLookupEmailAddressesPublicInfoUseCase.stub {
                onBlocking {
                    execute(
                        any(),
                    )
                } doAnswer {
                    listOf(
                        EntityDataFactory.getEmailAddressPublicInfoEntity(emailAddress = mockSenderAddress),
                        EntityDataFactory.getEmailAddressPublicInfoEntity(emailAddress = mockInternalRecipientAddress),
                        EntityDataFactory.getEmailAddressPublicInfoEntity(emailAddress = "cc@$mockInternalDomain"),
                        EntityDataFactory.getEmailAddressPublicInfoEntity(emailAddress = "bcc@$mockInternalDomain"),
                    )
                }
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            val result = useCase.execute(input)

            result.s3Key shouldBe "s3Key"

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockLookupEmailAddressesPublicInfoUseCase).execute(any())
            verify(mockEmailMessageDataProcessor).processMessageData(any(), any(), any())
            verify(mockServiceKeyManager).getCurrentSymmetricKeyId()
            verify(mockServiceKeyManager).createRandomData(any<Int>())
            verify(mockServiceKeyManager).encryptWithSymmetricKeyId(any(), any(), anyOrNull())
            verify(mockServiceKeyManager).encryptWithSymmetricKey(any(), any(), anyOrNull())
            verify(mockDraftEmailMessageService).save(any())
        }

    @Test
    fun `execute() should handle empty recipients list`() =
        runTest {
            val mockNoRecipientsMessage =
                SimplifiedEmailMessageEntity(
                    from = listOf(mockSenderAddress),
                    to = emptyList(),
                    cc = emptyList(),
                    bcc = emptyList(),
                    subject = "Test Subject",
                    body = "Test Body",
                    isHtml = false,
                    attachments = emptyList(),
                    inlineAttachments = emptyList(),
                )

            mockEmailMessageDataProcessor.stub {
                on { parseInternetMessageData(any()) } doReturn mockNoRecipientsMessage
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            val result = useCase.execute(input)

            result.s3Key shouldBe "s3Key"

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockServiceKeyManager).getCurrentSymmetricKeyId()
            verify(mockServiceKeyManager).createRandomData(any<Int>())
            verify(mockServiceKeyManager).encryptWithSymmetricKeyId(any(), any(), anyOrNull())
            verify(mockServiceKeyManager).encryptWithSymmetricKey(any(), any(), anyOrNull())
            verify(mockDraftEmailMessageService).save(any())
        }

    @Test
    fun `execute() should throw when save draft fails`() =
        runTest {
            mockDraftEmailMessageService.stub {
                onBlocking { save(any()) } doThrow RuntimeException("S3 upload failed")
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            shouldThrow<RuntimeException> {
                useCase.execute(input)
            }

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockServiceKeyManager).getCurrentSymmetricKeyId()
            verify(mockServiceKeyManager).createRandomData(any<Int>())
            verify(mockServiceKeyManager).encryptWithSymmetricKeyId(any(), any(), anyOrNull())
            verify(mockServiceKeyManager).encryptWithSymmetricKey(any(), any(), anyOrNull())
            verify(mockDraftEmailMessageService).save(any())
        }

    @Test
    fun `execute() should throw when sealing fails`() =
        runTest {
            mockServiceKeyManager.stub {
                on { encryptWithSymmetricKey(any(), any(), anyOrNull()) } doThrow RuntimeException("Sealing failed")
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            shouldThrow<RuntimeException> {
                useCase.execute(input)
            }

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockServiceKeyManager).getCurrentSymmetricKeyId()
            verify(mockServiceKeyManager).createRandomData(any<Int>())
            verify(mockServiceKeyManager).encryptWithSymmetricKeyId(any(), any(), anyOrNull())
            verify(mockServiceKeyManager).encryptWithSymmetricKey(any(), any(), anyOrNull())
        }

    @Test
    fun `execute() should throw when parsing message fails`() =
        runTest {
            mockEmailMessageDataProcessor.stub {
                on { parseInternetMessageData(any()) } doThrow RuntimeException("Parsing failed")
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            shouldThrow<RuntimeException> {
                useCase.execute(input)
            }

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
        }

    @Test
    fun `execute() should throw when configuration data retrieval fails`() =
        runTest {
            mockConfigurationDataService.stub {
                onBlocking { getConfigurationData() } doThrow RuntimeException("Config retrieval failed")
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            shouldThrow<RuntimeException> {
                useCase.execute(input)
            }

            verify(mockConfigurationDataService).getConfigurationData()
        }

    @Test
    fun `execute() should throw when lookupPublicInfo fails`() =
        runTest {
            mockEmailMessageDataProcessor.stub {
                on { parseInternetMessageData(any()) } doReturn mockInternalSimplifiedEmailMessage
            }

            mockLookupEmailAddressesPublicInfoUseCase.stub {
                onBlocking {
                    execute(
                        any(),
                    )
                } doThrow RuntimeException("Lookup failed")
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            shouldThrow<RuntimeException> {
                useCase.execute(input)
            }

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockLookupEmailAddressesPublicInfoUseCase).execute(any())
        }

    @Test
    fun `execute() should throw when processMessageData fails`() =
        runTest {
            mockEmailMessageDataProcessor.stub {
                on { parseInternetMessageData(any()) } doReturn mockInternalSimplifiedEmailMessage
                onBlocking {
                    processMessageData(
                        any(),
                        any(),
                        any(),
                    )
                } doThrow RuntimeException("Processing failed")
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            shouldThrow<RuntimeException> {
                useCase.execute(input)
            }

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockLookupEmailAddressesPublicInfoUseCase).execute(any())
            verify(mockEmailMessageDataProcessor).processMessageData(any(), any(), any())
        }

    @Test
    fun `execute() should handle attachments validation`() =
        runTest {
            val messageWithAttachments =
                SimplifiedEmailMessageEntity(
                    from = listOf(mockSenderAddress),
                    to = listOf(mockExternalRecipientAddress),
                    cc = emptyList(),
                    bcc = emptyList(),
                    subject = "Test Subject",
                    body = "Test Body",
                    isHtml = false,
                    attachments = listOf(emailAttachment),
                    inlineAttachments = listOf(emailAttachment),
                )

            mockEmailMessageDataProcessor.stub {
                on { parseInternetMessageData(any()) } doReturn messageWithAttachments
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            val result = useCase.execute(input)

            result.s3Key shouldBe "s3Key"

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockServiceKeyManager).getCurrentSymmetricKeyId()
            verify(mockServiceKeyManager).createRandomData(any<Int>())
            verify(mockServiceKeyManager).encryptWithSymmetricKeyId(any(), any(), anyOrNull())
            verify(mockServiceKeyManager).encryptWithSymmetricKey(any(), any(), anyOrNull())
            verify(mockDraftEmailMessageService).save(any())
        }

    @Test
    fun `execute() should throw KeyNotFoundException when device symmetric key not found`() =
        runTest {
            mockServiceKeyManager.stub {
                on { getCurrentSymmetricKeyId() } doReturn null
            }

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                )

            val exception =
                shouldThrow<KeyNotFoundException> {
                    useCase.execute(input)
                }

            exception.message shouldBe StringConstants.SYMMETRIC_KEY_NOT_FOUND_ERROR_MSG

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockServiceKeyManager).getCurrentSymmetricKeyId()
            verify(mockServiceKeyManager).createRandomData(any<Int>())
        }

    @Test
    fun `execute() should reuse the existing per-draft key when updating a draft already sealed with one`() =
        runTest {
            val existingMetadataObject =
                mapOf(
                    StringConstants.DRAFT_METADATA_KEY_ID_NAME to mockSymmetricKeyId,
                    StringConstants.DRAFT_METADATA_WRAPPED_KEY_NAME to
                        String(Base64.encodeBase64(mockWrappedPerDraftKeyBytes)),
                )

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                    existingMetadataObject = existingMetadataObject,
                )

            val result = useCase.execute(input)

            result.s3Key shouldBe "s3Key"

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockServiceKeyManager).getSymmetricKeyData(mockSymmetricKeyId)
            verify(mockServiceKeyManager).decryptWithSymmetricKeyId(mockSymmetricKeyId, mockWrappedPerDraftKeyBytes)
            verify(mockServiceKeyManager).encryptWithSymmetricKey(any(), any(), anyOrNull())
            verify(mockDraftEmailMessageService).save(
                check {
                    it.metadataObject[StringConstants.DRAFT_METADATA_KEY_ID_NAME] shouldBe mockSymmetricKeyId
                    it.metadataObject[StringConstants.DRAFT_METADATA_WRAPPED_KEY_NAME] shouldBe
                        String(Base64.encodeBase64(mockWrappedPerDraftKeyBytes))
                },
            )
        }

    @Test
    fun `execute() should throw KeyNotFoundException when existing per-draft key's device key not found`() =
        runTest {
            mockServiceKeyManager.stub {
                on { getSymmetricKeyData(any()) } doReturn null
            }
            val existingMetadataObject =
                mapOf(
                    StringConstants.DRAFT_METADATA_KEY_ID_NAME to mockSymmetricKeyId,
                    StringConstants.DRAFT_METADATA_WRAPPED_KEY_NAME to
                        String(Base64.encodeBase64(mockWrappedPerDraftKeyBytes)),
                )

            val input =
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = rfc822Data,
                    s3Key = "s3Key",
                    existingMetadataObject = existingMetadataObject,
                )

            shouldThrow<KeyNotFoundException> {
                useCase.execute(input)
            }

            verify(mockConfigurationDataService).getConfigurationData()
            verify(mockEmailMessageDataProcessor).parseInternetMessageData(rfc822Data)
            verify(mockConfigurationDataService).getConfiguredEmailDomains()
            verify(mockServiceKeyManager).getSymmetricKeyData(mockSymmetricKeyId)
        }
}
