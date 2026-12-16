/*
 * Copyright © 2025 Anonyome Labs, Inc. All rights reserved.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.sudoplatform.sudoemail.internal.domain.useCases.draftMessage

import com.amazonaws.util.Base64
import com.sudoplatform.sudoemail.SudoEmailClient
import com.sudoplatform.sudoemail.internal.data.common.StringConstants
import com.sudoplatform.sudoemail.internal.data.common.transformers.ErrorTransformer
import com.sudoplatform.sudoemail.internal.data.draftMessage.mechanisms.DraftSealingMechanism
import com.sudoplatform.sudoemail.internal.domain.entities.configuration.ConfigurationDataService
import com.sudoplatform.sudoemail.internal.domain.entities.draftMessage.DraftEmailMessageService
import com.sudoplatform.sudoemail.internal.domain.entities.draftMessage.SaveDraftEmailMessageRequest
import com.sudoplatform.sudoemail.internal.domain.entities.emailAddress.EmailAddressPublicInfoEntity
import com.sudoplatform.sudoemail.internal.domain.entities.emailAddress.EmailAddressService
import com.sudoplatform.sudoemail.internal.domain.entities.emailMessage.EncryptionStatusEntity
import com.sudoplatform.sudoemail.internal.domain.useCases.emailAddress.LookupEmailAddressesPublicInfoUseCase
import com.sudoplatform.sudoemail.internal.domain.useCases.emailAddress.LookupEmailAddressesPublicInfoUseCaseInput
import com.sudoplatform.sudoemail.internal.util.EmailMessageDataProcessor
import com.sudoplatform.sudoemail.keys.ServiceKeyManager
import com.sudoplatform.sudoemail.types.SymmetricKeyEncryptionAlgorithm
import com.sudoplatform.sudoemail.util.EmailAddressParser
import com.sudoplatform.sudokeymanager.KeyNotFoundException
import com.sudoplatform.sudologging.Logger

/**
 * Input for the save draft email message use case.
 *
 * @property rfc822Data [ByteArray] The RFC822 formatted email message data.
 * @property s3Key [String] The S3 key where the draft will be stored.
 * @property existingMetadataObject [Map]? The S3 object metadata of the draft being replaced, if
 *  any (i.e. this is an update of an existing draft). When this identifies a draft already
 *  sealed with a per-draft key, that key is reused so a pending scheduled send keyed on it isn't
 *  invalidated. Otherwise a new per-draft key is generated.
 */
internal data class SaveDraftEmailMessageUseCaseInput(
    val rfc822Data: ByteArray,
    val s3Key: String,
    val existingMetadataObject: Map<String, String>? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as SaveDraftEmailMessageUseCaseInput

        if (!rfc822Data.contentEquals(other.rfc822Data)) return false
        if (existingMetadataObject != other.existingMetadataObject) return false
        return s3Key == other.s3Key
    }

    override fun hashCode(): Int {
        var result = rfc822Data.contentHashCode()
        result = 31 * result + s3Key.hashCode()
        result = 31 * result + (existingMetadataObject?.hashCode() ?: 0)
        return result
    }
}

/**
 * The result of saving a draft email message, returned from [SaveDraftEmailMessageUseCase.execute].
 *
 * Callers that only need the S3 key (e.g. [CreateDraftEmailMessageUseCase], [UpdateDraftEmailMessageUseCase])
 * can ignore the other fields. Callers that need the raw per-draft key (e.g. [ScheduleSendDraftMessageUseCase],
 * to upgrade a legacy draft while scheduling it for send) can pull it off this result instead of
 * re-deriving it.
 *
 * @property s3Key [String] The S3 key where the draft was stored.
 * @property perDraftKey [ByteArray] The raw per-draft symmetric key the draft body was sealed with.
 * @property metadataObject [Map] The S3 object metadata recorded alongside the draft.
 */
internal data class SaveDraftEmailMessageUseCaseResult(
    val s3Key: String,
    val perDraftKey: ByteArray,
    val metadataObject: Map<String, String>,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as SaveDraftEmailMessageUseCaseResult

        if (!perDraftKey.contentEquals(other.perDraftKey)) return false
        if (metadataObject != other.metadataObject) return false
        return s3Key == other.s3Key
    }

    override fun hashCode(): Int {
        var result = perDraftKey.contentHashCode()
        result = 31 * result + s3Key.hashCode()
        result = 31 * result + metadataObject.hashCode()
        return result
    }
}

/**
 * Use case for saving a draft email message.
 *
 * This use case handles saving a draft email message by processing the RFC822 data,
 * encrypting it if necessary, and storing it in S3.
 *
 * @property draftEmailMessageService [DraftEmailMessageService] Service for draft message operations.
 * @property emailAddressService [EmailAddressService] Service for email address operations.
 * @property emailMessageDataProcessor [EmailMessageDataProcessor] Processor for email message data.
 * @property configurationDataService [ConfigurationDataService] Service for configuration data.
 * @property serviceKeyManager [ServiceKeyManager] Manager for encryption keys and raw symmetric key operations.
 * @property logger [Logger] Logger for logging operations.
 * @property lookupEmailAddressesPublicInfoUseCase [LookupEmailAddressesPublicInfoUseCase] Use case for looking up public info of email addresses.
 */
internal class SaveDraftEmailMessageUseCase(
    private val draftEmailMessageService: DraftEmailMessageService,
    private val emailAddressService: EmailAddressService,
    private val emailMessageDataProcessor: EmailMessageDataProcessor,
    private val configurationDataService: ConfigurationDataService,
    private val serviceKeyManager: ServiceKeyManager,
    private val logger: Logger,
    private val lookupEmailAddressesPublicInfoUseCase: LookupEmailAddressesPublicInfoUseCase =
        LookupEmailAddressesPublicInfoUseCase(
            emailAddressService = emailAddressService,
            logger = logger,
        ),
) {
    /**
     * Executes the use case to save a draft email message: seals [input]'s RFC822 data with a
     * per-draft key and uploads it as the draft's S3 object. See [getOrCreatePerDraftKey] for how
     * the key is chosen.
     *
     * @param input [SaveDraftEmailMessageUseCaseInput] The input data for saving the draft.
     * @return [SaveDraftEmailMessageUseCaseResult] The S3 key, per-draft key, and metadata used.
     * @throws SudoEmailClient.EmailMessageException if an error occurs during the operation.
     */
    suspend fun execute(input: SaveDraftEmailMessageUseCaseInput): SaveDraftEmailMessageUseCaseResult {
        logger.debug("SaveDraftEmailMessageUseCase: executing with input: $input")
        val (rfc822Data, s3Key, existingMetadataObject) = input
        var cleanRfc822Data = rfc822Data

        try {
            val configurationData = configurationDataService.getConfigurationData()
            val messageData = emailMessageDataProcessor.parseInternetMessageData(rfc822Data)
            // Process the RFC 822 data to ensure it is valid and encrypt if necessary

            configurationData.verifyAttachmentValidity(
                messageData.attachments,
                messageData.inlineAttachments,
            )
            val domains = configurationDataService.getConfiguredEmailDomains()

            // Now check if this might be an in-network message
            val allRecipients =
                mutableListOf<String>()
                    .apply {
                        addAll(messageData.to)
                        addAll(messageData.cc)
                        addAll(messageData.bcc)
                    }.map { EmailAddressParser.removeDisplayName(it) }

            // Check if all recipient domains are ours
            val allRecipientsInternal =
                allRecipients.isNotEmpty() &&
                    allRecipients.all { recipient ->
                        domains.any { domain ->
                            recipient.lowercase().contains(domain)
                        }
                    }

            var emailAddressesPublicInfo: List<EmailAddressPublicInfoEntity> = emptyList()
            var shouldEncrypt = false
            if (allRecipientsInternal) {
                val allRecipientsAndSender = allRecipients.toMutableList()
                allRecipientsAndSender.add(
                    EmailAddressParser.removeDisplayName(messageData.from[0]),
                )
                emailAddressesPublicInfo =
                    lookupEmailAddressesPublicInfoUseCase.execute(
                        LookupEmailAddressesPublicInfoUseCaseInput(
                            addresses = allRecipientsAndSender,
                            throwIfNotAllInternal = true,
                        ),
                    )
                shouldEncrypt = emailAddressesPublicInfo.all { it.enableEncryption }
            }
            if (shouldEncrypt) {
                if (allRecipients.size > configurationData.encryptedEmailMessageRecipientsLimit) {
                    throw SudoEmailClient.EmailMessageException.LimitExceededException(
                        "${StringConstants.RECIPIENT_LIMIT_EXCEEDED_ERROR_MSG}${configurationData.encryptedEmailMessageRecipientsLimit}",
                    )
                }
                cleanRfc822Data =
                    emailMessageDataProcessor.processMessageData(
                        messageData,
                        EncryptionStatusEntity.ENCRYPTED,
                        emailAddressesPublicInfo,
                    )
            }

            val (perDraftKey, deviceKeyId, wrappedKey) = getOrCreatePerDraftKey(existingMetadataObject)

            val metadataObject =
                mapOf(
                    StringConstants.DRAFT_METADATA_KEY_ID_NAME to deviceKeyId,
                    StringConstants.DRAFT_METADATA_ALGORITHM_NAME to SymmetricKeyEncryptionAlgorithm.AES_CBC_PKCS7PADDING.toString(),
                    StringConstants.DRAFT_METADATA_WRAPPED_KEY_NAME to wrappedKey,
                )

            val sealedRfc822Data = serviceKeyManager.encryptWithSymmetricKey(perDraftKey, cleanRfc822Data)
            val uploadData = Base64.encode(sealedRfc822Data)

            draftEmailMessageService.save(
                SaveDraftEmailMessageRequest(
                    uploadData = uploadData,
                    s3Key = s3Key,
                    metadataObject = metadataObject,
                ),
            )

            return SaveDraftEmailMessageUseCaseResult(
                s3Key = s3Key,
                perDraftKey = perDraftKey,
                metadataObject = metadataObject,
            )
        } catch (e: Throwable) {
            logger.error(e.message)
            throw ErrorTransformer.interpretEmailMessageException(e)
        }
    }

    /**
     * The per-draft key to seal a draft's body with, the device key id it is wrapped under, and
     * the Base64-encoded wrapped key, for recording in S3 object metadata.
     *
     * If [existingMetadataObject] identifies a draft already sealed with a per-draft key, that
     * key is unwrapped and reused, so a pending scheduled send keyed on it is not invalidated.
     * Otherwise a new per-draft key is generated and wrapped under the current device symmetric
     * key.
     */
    private fun getOrCreatePerDraftKey(existingMetadataObject: Map<String, String>?): Triple<ByteArray, String, String> {
        val existingKeyId = existingMetadataObject?.get(StringConstants.DRAFT_METADATA_KEY_ID_NAME)
        val existingWrappedKey = existingMetadataObject?.get(StringConstants.DRAFT_METADATA_WRAPPED_KEY_NAME)
        if (existingKeyId != null && existingWrappedKey != null) {
            val perDraftKey = DraftSealingMechanism.unwrapPerDraftKey(serviceKeyManager, existingKeyId, existingWrappedKey)
            return Triple(perDraftKey, existingKeyId, existingWrappedKey)
        }

        val perDraftKey = serviceKeyManager.createRandomData(PER_DRAFT_KEY_SIZE_BYTES)
        val deviceKeyId =
            serviceKeyManager.getCurrentSymmetricKeyId()
                ?: throw KeyNotFoundException(StringConstants.SYMMETRIC_KEY_NOT_FOUND_ERROR_MSG)
        val wrappedKey = DraftSealingMechanism.wrapPerDraftKey(serviceKeyManager, deviceKeyId, perDraftKey)
        return Triple(perDraftKey, deviceKeyId, wrappedKey)
    }

    companion object {
        private const val PER_DRAFT_KEY_SIZE_BYTES = 32
    }
}
