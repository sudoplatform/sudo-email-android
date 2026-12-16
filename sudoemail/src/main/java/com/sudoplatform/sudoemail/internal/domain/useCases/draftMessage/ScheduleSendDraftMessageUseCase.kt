/*
 * Copyright © 2025 Anonyome Labs, Inc. All rights reserved.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.sudoplatform.sudoemail.internal.domain.useCases.draftMessage

import aws.smithy.kotlin.runtime.text.encoding.encodeBase64String
import com.sudoplatform.sudoemail.SudoEmailClient
import com.sudoplatform.sudoemail.internal.data.common.StringConstants
import com.sudoplatform.sudoemail.internal.data.common.transformers.ErrorTransformer
import com.sudoplatform.sudoemail.internal.data.draftMessage.mechanisms.DraftSealingMechanism
import com.sudoplatform.sudoemail.internal.domain.entities.configuration.ConfigurationDataService
import com.sudoplatform.sudoemail.internal.domain.entities.draftMessage.DraftEmailMessageService
import com.sudoplatform.sudoemail.internal.domain.entities.draftMessage.GetDraftEmailMessageRequest
import com.sudoplatform.sudoemail.internal.domain.entities.draftMessage.ScheduleSendDraftMessageRequest
import com.sudoplatform.sudoemail.internal.domain.entities.draftMessage.ScheduledDraftMessageEntity
import com.sudoplatform.sudoemail.internal.domain.entities.emailAddress.EmailAddressService
import com.sudoplatform.sudoemail.internal.domain.entities.emailAddress.GetEmailAddressRequest
import com.sudoplatform.sudoemail.internal.util.EmailMessageDataProcessor
import com.sudoplatform.sudoemail.keys.ServiceKeyManager
import com.sudoplatform.sudoemail.s3.DefaultS3Client
import com.sudoplatform.sudokeymanager.KeyNotFoundException
import com.sudoplatform.sudologging.Logger
import com.sudoplatform.sudouser.SudoUserClient
import java.util.Date

/**
 * Input for the schedule send draft message use case.
 *
 * @property id [String] The ID of the draft message to schedule.
 * @property emailAddressId [String] The email address ID associated with the draft.
 * @property emailAliasId [String?] The email alias ID associated with the draft, if applicable.
 * @property sendAt [Date] The date and time to send the message.
 */
internal data class ScheduleSendDraftMessageUseCaseInput(
    val id: String,
    val emailAddressId: String,
    val emailAliasId: String?,
    val sendAt: Date,
)

/**
 * Use case for scheduling a draft email message to be sent.
 *
 * This use case schedules a draft message to be sent at a specified future time.
 *
 * @property draftEmailMessageService [DraftEmailMessageService] Service for draft message operations.
 * @property emailAddressService [EmailAddressService] Service for email address operations.
 * @property sudoUserClient [SudoUserClient] Client for user operations.
 * @property serviceKeyManager [ServiceKeyManager] Manager for encryption keys.
 * @property configurationDataService [ConfigurationDataService] Service for configuration data, used
 *  by [saveDraftEmailMessageUseCase] when upgrading a legacy draft.
 * @property emailMessageDataProcessor [EmailMessageDataProcessor] Processor for email message data,
 *  used by [saveDraftEmailMessageUseCase] when upgrading a legacy draft.
 * @property logger [Logger] Logger for debugging.
 * @property saveDraftEmailMessageUseCase [SaveDraftEmailMessageUseCase] Use case used to re-seal a
 *  legacy draft (one with no per-draft key) under a new per-draft key before it is scheduled.
 */
internal class ScheduleSendDraftMessageUseCase(
    private val draftEmailMessageService: DraftEmailMessageService,
    private val emailAddressService: EmailAddressService,
    private val sudoUserClient: SudoUserClient,
    private val serviceKeyManager: ServiceKeyManager,
    private val configurationDataService: ConfigurationDataService,
    private val emailMessageDataProcessor: EmailMessageDataProcessor,
    private val logger: Logger,
    private val saveDraftEmailMessageUseCase: SaveDraftEmailMessageUseCase =
        SaveDraftEmailMessageUseCase(
            draftEmailMessageService = draftEmailMessageService,
            emailAddressService = emailAddressService,
            emailMessageDataProcessor = emailMessageDataProcessor,
            configurationDataService = configurationDataService,
            serviceKeyManager = serviceKeyManager,
            logger = logger,
        ),
) {
    /**
     * Executes the schedule send draft message use case.
     *
     * @param input [ScheduleSendDraftMessageUseCaseInput] The input parameters.
     * @return [ScheduledDraftMessageEntity] The scheduled draft message entity.
     * @throws SudoEmailClient.EmailAddressException.EmailAddressNotFoundException if the email address is not found.
     * @throws SudoEmailClient.EmailMessageException.InvalidArgumentException if the send time is in the past.
     * @throws KeyNotFoundException if the encryption key is not found.
     */
    suspend fun execute(input: ScheduleSendDraftMessageUseCaseInput): ScheduledDraftMessageEntity {
        logger.debug("ScheduleSendDraftMessageUseCase execute input: $input")
        if (emailAddressService.get(GetEmailAddressRequest(input.emailAddressId)) == null) {
            throw SudoEmailClient.EmailAddressException.EmailAddressNotFoundException(
                StringConstants.EMAIL_ADDRESS_NOT_FOUND_MSG,
            )
        }

        if (!input.sendAt.after(Date())) {
            throw SudoEmailClient.EmailMessageException.InvalidArgumentException("sendAt must be in the future")
        }

        try {
            val s3Key =
                DefaultS3Client.constructS3KeyForDraftEmailMessage(
                    input.emailAddressId,
                    input.id,
                    input.emailAliasId,
                )

            val objectMetadata = draftEmailMessageService.getObjectMetadata(s3Key)

            val perDraftKey =
                if (objectMetadata.wrappedKey != null) {
                    DraftSealingMechanism.unwrapPerDraftKey(serviceKeyManager, objectMetadata.keyId, objectMetadata.wrappedKey)
                } else {
                    upgradeLegacyDraftToPerDraftKey(
                        s3Key = s3Key,
                        keyId = objectMetadata.keyId,
                    )
                }

            return draftEmailMessageService.scheduleSend(
                ScheduleSendDraftMessageRequest(
                    draftMessageKey = "${sudoUserClient.getCredentialsProvider().identityId}/$s3Key",
                    emailAddressId = input.emailAddressId,
                    emailAliasId = input.emailAliasId,
                    sendAt = input.sendAt,
                    symmetricKey = perDraftKey.encodeBase64String(),
                ),
            )
        } catch (e: Throwable) {
            when (e) {
                is SudoEmailClient.EmailMessageException ->
                    throw e
                is KeyNotFoundException ->
                    throw e
                else -> {
                    logger.error("unexpected error $e")
                    throw ErrorTransformer.interpretEmailMessageException(e)
                }
            }
        }
    }

    /**
     * Upgrades a draft that was sealed directly with the device key to be sealed with its own
     * per-draft key instead, and returns that new key.
     *
     * The draft is downloaded, unsealed with the device key, resealed under a new per-draft key,
     * and re-uploaded with the wrapped key in its metadata.
     */
    private suspend fun upgradeLegacyDraftToPerDraftKey(
        s3Key: String,
        keyId: String,
    ): ByteArray {
        val existingDraft =
            draftEmailMessageService.get(
                GetDraftEmailMessageRequest(s3Key = s3Key),
            )
        val unsealedRfc822Data =
            DraftSealingMechanism.unsealLegacyBody(serviceKeyManager, keyId, existingDraft.rfc822Data)

        val result =
            saveDraftEmailMessageUseCase.execute(
                SaveDraftEmailMessageUseCaseInput(
                    rfc822Data = unsealedRfc822Data,
                    s3Key = s3Key,
                ),
            )
        return result.perDraftKey
    }
}
