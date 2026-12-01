/*
 * Copyright © 2026 Anonyome Labs, Inc. All rights reserved.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.sudoplatform.sudoemail.data

import com.amplifyframework.api.graphql.GraphQLResponse
import com.sudoplatform.sudoemail.graphql.BlockEmailAddressesMutation
import com.sudoplatform.sudoemail.graphql.CancelScheduledDraftMessageMutation
import com.sudoplatform.sudoemail.graphql.CheckEmailAddressAvailabilityQuery
import com.sudoplatform.sudoemail.graphql.CreateCustomEmailFolderMutation
import com.sudoplatform.sudoemail.graphql.DeleteCustomEmailFolderMutation
import com.sudoplatform.sudoemail.graphql.DeleteEmailMessagesMutation
import com.sudoplatform.sudoemail.graphql.DeleteMessagesByFolderIdMutation
import com.sudoplatform.sudoemail.graphql.DeprovisionEmailAddressMutation
import com.sudoplatform.sudoemail.graphql.DeprovisionEmailMaskMutation
import com.sudoplatform.sudoemail.graphql.DisableEmailMaskMutation
import com.sudoplatform.sudoemail.graphql.EnableEmailMaskMutation
import com.sudoplatform.sudoemail.graphql.GetConfiguredEmailDomainsQuery
import com.sudoplatform.sudoemail.graphql.GetEmailAddressBlocklistQuery
import com.sudoplatform.sudoemail.graphql.GetEmailAddressQuery
import com.sudoplatform.sudoemail.graphql.GetEmailConfigQuery
import com.sudoplatform.sudoemail.graphql.GetEmailDomainsQuery
import com.sudoplatform.sudoemail.graphql.GetEmailMaskByIdQuery
import com.sudoplatform.sudoemail.graphql.GetEmailMessageQuery
import com.sudoplatform.sudoemail.graphql.GetPublicKeysForEmailQuery
import com.sudoplatform.sudoemail.graphql.ListEmailAddressesForSudoIdQuery
import com.sudoplatform.sudoemail.graphql.ListEmailAddressesQuery
import com.sudoplatform.sudoemail.graphql.ListEmailDomainsQuery
import com.sudoplatform.sudoemail.graphql.ListEmailFoldersForEmailAddressIdQuery
import com.sudoplatform.sudoemail.graphql.ListEmailMasksQuery
import com.sudoplatform.sudoemail.graphql.ListEmailMessagesForEmailAddressIdQuery
import com.sudoplatform.sudoemail.graphql.ListEmailMessagesForEmailFolderIdQuery
import com.sudoplatform.sudoemail.graphql.ListEmailMessagesQuery
import com.sudoplatform.sudoemail.graphql.ListScheduledDraftMessagesForEmailAddressIdQuery
import com.sudoplatform.sudoemail.graphql.LookupEmailAddressesPublicInfoQuery
import com.sudoplatform.sudoemail.graphql.ProvisionEmailAddressMutation
import com.sudoplatform.sudoemail.graphql.ProvisionEmailMaskMutation
import com.sudoplatform.sudoemail.graphql.ScheduleSendDraftMessageMutation
import com.sudoplatform.sudoemail.graphql.SendEmailMessageMutation
import com.sudoplatform.sudoemail.graphql.SendEncryptedEmailMessageMutation
import com.sudoplatform.sudoemail.graphql.SendMaskedEmailMessageMutation
import com.sudoplatform.sudoemail.graphql.UnblockEmailAddressesMutation
import com.sudoplatform.sudoemail.graphql.UpdateCustomEmailFolderMutation
import com.sudoplatform.sudoemail.graphql.UpdateEmailAddressMetadataMutation
import com.sudoplatform.sudoemail.graphql.UpdateEmailMaskMutation
import com.sudoplatform.sudoemail.graphql.UpdateEmailMessagesMutation
import com.sudoplatform.sudoemail.graphql.fragment.BlockAddressesResult
import com.sudoplatform.sudoemail.graphql.fragment.EmailAddress
import com.sudoplatform.sudoemail.graphql.fragment.EmailAddressPublicInfo
import com.sudoplatform.sudoemail.graphql.fragment.EmailAddressPublicKey
import com.sudoplatform.sudoemail.graphql.fragment.EmailAddressWithoutFolders
import com.sudoplatform.sudoemail.graphql.fragment.EmailConfigurationData
import com.sudoplatform.sudoemail.graphql.fragment.EmailDomain
import com.sudoplatform.sudoemail.graphql.fragment.EmailFolder
import com.sudoplatform.sudoemail.graphql.fragment.EmailMask
import com.sudoplatform.sudoemail.graphql.fragment.EmailMaskListInfo
import com.sudoplatform.sudoemail.graphql.fragment.GetEmailAddressBlocklistResponse
import com.sudoplatform.sudoemail.graphql.fragment.PaginatedPublicKey
import com.sudoplatform.sudoemail.graphql.fragment.PublicKey
import com.sudoplatform.sudoemail.graphql.fragment.ScheduledDraftMessage
import com.sudoplatform.sudoemail.graphql.fragment.SealedAttribute
import com.sudoplatform.sudoemail.graphql.fragment.SealedEmailMessage
import com.sudoplatform.sudoemail.graphql.fragment.SendEmailMessageResult
import com.sudoplatform.sudoemail.graphql.fragment.UnblockAddressesResult
import com.sudoplatform.sudoemail.graphql.fragment.UpdateEmailMessagesResult
import com.sudoplatform.sudoemail.graphql.type.BlockEmailAddressesBulkUpdateStatus
import com.sudoplatform.sudoemail.graphql.type.BlockedAddressAction
import com.sudoplatform.sudoemail.graphql.type.EmailMaskRealAddressType
import com.sudoplatform.sudoemail.graphql.type.EmailMaskStatus
import com.sudoplatform.sudoemail.graphql.type.EmailMessageDirection
import com.sudoplatform.sudoemail.graphql.type.EmailMessageEncryptionStatus
import com.sudoplatform.sudoemail.graphql.type.EmailMessageState
import com.sudoplatform.sudoemail.graphql.type.KeyFormat
import com.sudoplatform.sudoemail.graphql.type.ScheduledDraftMessageState
import com.sudoplatform.sudoemail.graphql.type.UpdateEmailMessagesStatus
import com.sudoplatform.sudoemail.types.SymmetricKeyEncryptionAlgorithm

object DataFactory {
    fun getEmailAddressWithoutFolder(
        id: String = "mockEmailAddressId",
        owner: String = "mockOwner",
        owners: List<EmailAddressWithoutFolders.Owner> =
            listOf(
                EmailAddressWithoutFolders.Owner(
                    id = "mockOwner",
                    issuer = "issuer",
                ),
            ),
        identityId: String = "identityId",
        keyRingId: String = "keyRingId",
        keyIds: List<String> = emptyList(),
        version: Int = 1,
        createdAtEpochMs: Double = 1.0,
        updatedAtEpochMs: Double = 1.0,
        lastReceivedAtEpochMs: Double = 1.0,
        emailAddress: String = "example@internal.sudoplatform.com",
        size: Double = 0.0,
        numberOfEmailMessages: Int = 0,
        alias: EmailAddressWithoutFolders.Alias? = null,
    ) = EmailAddressWithoutFolders(
        id,
        owner,
        owners,
        identityId,
        keyRingId,
        keyIds,
        version,
        createdAtEpochMs,
        updatedAtEpochMs,
        lastReceivedAtEpochMs,
        emailAddress,
        size,
        numberOfEmailMessages,
        alias,
    )

    fun getEmailFolder(
        id: String = "mockFolderId",
        owner: String = "mockOwner",
        owners: List<EmailFolder.Owner> =
            listOf(
                EmailFolder.Owner(
                    id = "mockOwner",
                    issuer = "issuer",
                ),
            ),
        version: Int = 1,
        createdAtEpochMs: Double = 1.0,
        updatedAtEpochMs: Double = 1.0,
        emailAddressId: String = "mockEmailAddressId",
        folderName: String = "folderName",
        size: Double = 0.0,
        unseenCount: Double = 0.0,
        ttl: Double = 1.0,
        customFolderName: EmailFolder.CustomFolderName? = null,
    ) = EmailFolder(
        id,
        owner,
        owners,
        version,
        createdAtEpochMs,
        updatedAtEpochMs,
        emailAddressId,
        folderName,
        size,
        unseenCount,
        ttl,
        customFolderName,
    )

    fun getSealedEmailMessage(
        id: String = "id",
        owner: String = "mockOwner",
        owners: List<SealedEmailMessage.Owner> =
            listOf(
                SealedEmailMessage.Owner(
                    "mockOwner",
                    "issuer",
                ),
            ),
        emailAddressId: String = "mockEmailAddressId",
        version: Int = 1,
        createdAtEpochMs: Double = 1.0,
        updatedAtEpochMs: Double = 1.0,
        sortDateEpochMs: Double = 1.0,
        folderId: String = "mockFolderId",
        previousFolderId: String = "previousFolderId",
        direction: EmailMessageDirection = EmailMessageDirection.INBOUND,
        seen: Boolean = false,
        repliedTo: Boolean = false,
        forwarded: Boolean = false,
        state: EmailMessageState = EmailMessageState.DELIVERED,
        clientRefId: String = "clientRefId",
        sealedData: String = "sealedData",
        encryptionStatus: EmailMessageEncryptionStatus = EmailMessageEncryptionStatus.UNENCRYPTED,
        rfc822DataAttributes: SealedEmailMessage.Rfc822DataAttributes =
            SealedEmailMessage.Rfc822DataAttributes(
                bucket = "testBucket",
                key = "testKey",
            ),
        size: Double = 1.0,
        emailAliasId: String? = null,
    ) = SealedEmailMessage(
        id = id,
        owner = owner,
        owners = owners,
        emailAddressId = emailAddressId,
        version = version,
        createdAtEpochMs = createdAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs,
        sortDateEpochMs = sortDateEpochMs,
        folderId = folderId,
        previousFolderId = previousFolderId,
        direction = direction,
        seen = seen,
        repliedTo = repliedTo,
        forwarded = forwarded,
        state = state,
        clientRefId = clientRefId,
        rfc822Header =
            SealedEmailMessage.Rfc822Header(
                algorithm = SymmetricKeyEncryptionAlgorithm.AES_CBC_PKCS7PADDING.toString(),
                keyId = "mockKeyId",
                plainTextType = "plainText",
                base64EncodedSealedData = sealedData,
            ),
        rfc822DataAttributes = rfc822DataAttributes,
        size = size,
        encryptionStatus = encryptionStatus,
        emailMaskId = emailAliasId,
    )

    fun getScheduledDraftMessage(
        draftMessageKey: String,
        emailAddressId: String = "mockEmailAddressId",
        owner: String = "mockOwner",
        owners: List<ScheduledDraftMessage.Owner> =
            listOf(
                ScheduledDraftMessage.Owner(
                    "mockOwner",
                    "issuer",
                ),
            ),
        sendAtEpochMs: Double,
        state: ScheduledDraftMessageState = ScheduledDraftMessageState.SCHEDULED,
        createdAtEpochMs: Double = 1.0,
        updatedAtEpochMs: Double = 1.0,
    ) = ScheduledDraftMessage(
        draftMessageKey = draftMessageKey,
        emailAddressId = emailAddressId,
        emailMaskId = null,
        owner = owner,
        owners = owners,
        sendAtEpochMs = sendAtEpochMs,
        state = state,
        createdAtEpochMs = createdAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs,
    )

    fun getEmailAddressPublicInfo(
        emailAddress: String = "emailAddress",
        keyId: String = "mockKeyId",
        publicKey: String = "publicKey",
        publicKeyDetails: EmailAddressPublicInfo.PublicKeyDetails =
            EmailAddressPublicInfo.PublicKeyDetails(
                __typename = "EmailAddressPublicKey",
                EmailAddressPublicKey(
                    publicKey = "publicKey",
                    keyFormat = KeyFormat.RSA_PUBLIC_KEY,
                    algorithm = "algorithm",
                ),
            ),
        enableEncryption: Boolean = true,
    ) = EmailAddressPublicInfo(
        emailAddress,
        keyId,
        publicKey,
        publicKeyDetails,
        enableEncryption,
    )

    val oneclickUnsub = "https://example.com/oneclick"
    val mailtoUnsub = "mailto:unsub@example.com"
    val landingPageUnsub = "https://example.com/landing"
    val unsealedHeaderDetailsString =
        "{\"bcc\":[],\"to\":[{\"emailAddress\":\"foobar@unittest.org\"}],\"from\":[{\"emailAddress\":\"foobar@unittest.org\"}],\"cc\":" +
            "[{\"emailAddress\":\"foobar@unittest.org\"}],\"replyTo\":[{\"emailAddress\":\"foobar@unittest.org\"}],\"subject\":" +
            "\"testSubject\",\"hasAttachments\":false}"
    val unsealedHeaderDetailsWithOneClickUnsubString =
        "{\"bcc\":[],\"to\":[{\"emailAddress\":\"foobar@unittest.org\"}],\"from\":[{\"emailAddress\":\"foobar@unittest.org\"}],\"cc\":" +
            "[{\"emailAddress\":\"foobar@unittest.org\"}],\"replyTo\":[{\"emailAddress\":\"foobar@unittest.org\"}],\"subject\":" +
            "\"testSubject\",\"hasAttachments\":false,\"unsubscribe\":{\"oneClickUrl\":\"$oneclickUnsub\"}}"
    val unsealedHeaderDetailsWithMailtoUnsubString =
        "{\"bcc\":[],\"to\":[{\"emailAddress\":\"foobar@unittest.org\"}],\"from\":[{\"emailAddress\":\"foobar@unittest.org\"}],\"cc\":" +
            "[{\"emailAddress\":\"foobar@unittest.org\"}],\"replyTo\":[{\"emailAddress\":\"foobar@unittest.org\"}],\"subject\":" +
            "\"testSubject\",\"hasAttachments\":false,\"unsubscribe\":{\"mailto\":\"$mailtoUnsub\"}}"
    val unsealedHeaderDetailsWithLandingPageUnsubString =
        "{\"bcc\":[],\"to\":[{\"emailAddress\":\"foobar@unittest.org\"}],\"from\":[{\"emailAddress\":\"foobar@unittest.org\"}],\"cc\":" +
            "[{\"emailAddress\":\"foobar@unittest.org\"}],\"replyTo\":[{\"emailAddress\":\"foobar@unittest.org\"}],\"subject\":" +
            "\"testSubject\",\"hasAttachments\":false,\"unsubscribe\":{\"landingPageUrl\":\"$landingPageUnsub\"}}"

    fun blockEmailAddressMutationResponse(
        status: BlockEmailAddressesBulkUpdateStatus = BlockEmailAddressesBulkUpdateStatus.SUCCESS,
        failedAddresses: List<String> = emptyList(),
        successAddresses: List<String> = emptyList(),
    ): GraphQLResponse<BlockEmailAddressesMutation.Data> =
        GraphQLResponse<BlockEmailAddressesMutation.Data>(
            BlockEmailAddressesMutation.Data(
                BlockEmailAddressesMutation.BlockEmailAddresses(
                    "BlockAddressesResult",
                    BlockAddressesResult(
                        status,
                        failedAddresses,
                        successAddresses,
                    ),
                ),
            ),
            null,
        )

    fun cancelScheduledDraftMessageResponse(id: String = "scheduledDraftId"): GraphQLResponse<CancelScheduledDraftMessageMutation.Data> =
        GraphQLResponse<CancelScheduledDraftMessageMutation.Data>(
            CancelScheduledDraftMessageMutation.Data(
                id,
            ),
            null,
        )

    fun getEmailAddressQueryResponse(
        emailAddress: EmailAddress =
            EmailAddress(
                "EmailAddress",
                folders =
                    listOf(
                        EmailAddress.Folder(
                            "__typename",
                            getEmailFolder(),
                        ),
                    ),
                getEmailAddressWithoutFolder(),
            ),
    ): GraphQLResponse<GetEmailAddressQuery.Data> =
        GraphQLResponse<GetEmailAddressQuery.Data>(
            GetEmailAddressQuery.Data(
                GetEmailAddressQuery.GetEmailAddress(
                    "GetEmailAddress",
                    emailAddress,
                ),
            ),
            null,
        )

    fun checkEmailAddressAvailabilityQueryResponse(
        addresses: List<String> = emptyList(),
    ): GraphQLResponse<CheckEmailAddressAvailabilityQuery.Data> =
        GraphQLResponse<CheckEmailAddressAvailabilityQuery.Data>(
            CheckEmailAddressAvailabilityQuery.Data(
                CheckEmailAddressAvailabilityQuery.CheckEmailAddressAvailability(addresses),
            ),
            null,
        )

    fun createCustomEmailFolderMutationResponse(sealedFolderName: String): GraphQLResponse<CreateCustomEmailFolderMutation.Data> =
        GraphQLResponse<CreateCustomEmailFolderMutation.Data>(
            CreateCustomEmailFolderMutation.Data(
                CreateCustomEmailFolderMutation.CreateCustomEmailFolder(
                    "CreateCustomEmailFolder",
                    EmailFolder(
                        id = "mockFolderId",
                        owner = "mockOwner",
                        owners =
                            listOf(
                                EmailFolder.Owner(
                                    id = "mockOwner",
                                    issuer = "issue",
                                ),
                            ),
                        version = 1,
                        createdAtEpochMs = 1.0,
                        updatedAtEpochMs = 1.0,
                        emailAddressId = "mockEmailAddressId",
                        folderName = "folderName",
                        size = 0.0,
                        unseenCount = 0.0,
                        ttl = 1.0,
                        customFolderName =
                            EmailFolder.CustomFolderName(
                                "SealedAttribute",
                                SealedAttribute(
                                    algorithm = SymmetricKeyEncryptionAlgorithm.AES_CBC_PKCS7PADDING.toString(),
                                    keyId = "mockKeyId",
                                    plainTextType = "plainText",
                                    base64EncodedSealedData = sealedFolderName,
                                ),
                            ),
                    ),
                ),
            ),
            null,
        )

    fun deleteCustomEmailFolderMutationResponse(sealedFolderName: String): GraphQLResponse<DeleteCustomEmailFolderMutation.Data> =
        GraphQLResponse<DeleteCustomEmailFolderMutation.Data>(
            DeleteCustomEmailFolderMutation.Data(
                DeleteCustomEmailFolderMutation.DeleteCustomEmailFolder(
                    "DeleteCustomEmailFolder",
                    EmailFolder(
                        id = "mockFolderId",
                        owner = "mockOwner",
                        owners =
                            listOf(
                                EmailFolder.Owner(
                                    id = "mockOwner",
                                    issuer = "issue",
                                ),
                            ),
                        version = 1,
                        createdAtEpochMs = 1.0,
                        updatedAtEpochMs = 1.0,
                        emailAddressId = "mockEmailAddressId",
                        folderName = "folderName",
                        size = 0.0,
                        unseenCount = 0.0,
                        ttl = 1.0,
                        customFolderName =
                            EmailFolder.CustomFolderName(
                                "SealedAttribute",
                                SealedAttribute(
                                    algorithm = SymmetricKeyEncryptionAlgorithm.AES_CBC_PKCS7PADDING.toString(),
                                    keyId = "mockKeyId",
                                    plainTextType = "plainText",
                                    base64EncodedSealedData = sealedFolderName,
                                ),
                            ),
                    ),
                ),
            ),
            null,
        )

    fun deleteEmailMessagesMutationResponse(ids: List<String> = emptyList()): GraphQLResponse<DeleteEmailMessagesMutation.Data> =
        GraphQLResponse<DeleteEmailMessagesMutation.Data>(
            DeleteEmailMessagesMutation.Data(
                ids,
            ),
            null,
        )

    fun getEmailConfigQueryResponse(
        deleteEmailMessagesLimit: Int = 10,
        updateEmailMessagesLimit: Int = 5,
        emailMessageMaxInboundMessageSize: Int = 200,
        emailMessageMaxOutboundMessageSize: Int = 100,
        emailMessageRecipientsLimit: Int = 5,
        encryptedEmailMessageRecipientsLimit: Int = 10,
        prohibitedFileExtensions: List<String> = listOf(".js", ".exe", ".lib"),
        emailAliasesEnabled: Boolean = true,
        externalEmailAliasesEnabled: Boolean = true,
        allowOwnerEmailAddressReuse: Boolean = true,
    ): GraphQLResponse<GetEmailConfigQuery.Data> =
        GraphQLResponse<GetEmailConfigQuery.Data>(
            GetEmailConfigQuery.Data(
                GetEmailConfigQuery.GetEmailConfig(
                    "EmailConfigurationData",
                    EmailConfigurationData(
                        deleteEmailMessagesLimit,
                        updateEmailMessagesLimit,
                        emailMessageMaxInboundMessageSize,
                        emailMessageMaxOutboundMessageSize,
                        emailMessageRecipientsLimit,
                        encryptedEmailMessageRecipientsLimit,
                        prohibitedFileExtensions,
                        emailAliasesEnabled,
                        externalEmailAliasesEnabled,
                        allowOwnerEmailAddressReuse,
                    ),
                ),
            ),
            null,
        )

    fun deleteEmailMessagesForFolderIdMutationResponse(folderId: String): GraphQLResponse<DeleteMessagesByFolderIdMutation.Data> =
        GraphQLResponse<DeleteMessagesByFolderIdMutation.Data>(
            DeleteMessagesByFolderIdMutation.Data(
                folderId,
            ),
            null,
        )

    fun deprovisionEmailAddressMutationResponse(): GraphQLResponse<DeprovisionEmailAddressMutation.Data> =
        GraphQLResponse<DeprovisionEmailAddressMutation.Data>(
            DeprovisionEmailAddressMutation.Data(
                DeprovisionEmailAddressMutation.DeprovisionEmailAddress(
                    "DeprovisionEmailAddress",
                    getEmailAddressWithoutFolder(),
                ),
            ),
            null,
        )

    fun getConfiguredEmailDomainsQueryResponse(domains: List<String> = emptyList()): GraphQLResponse<GetConfiguredEmailDomainsQuery.Data> =
        GraphQLResponse<GetConfiguredEmailDomainsQuery.Data>(
            GetConfiguredEmailDomainsQuery.Data(
                GetConfiguredEmailDomainsQuery.GetConfiguredEmailDomains(
                    domains,
                ),
            ),
            null,
        )

    data class GetEmailAddressBlocklistQueryDataValues(
        val sealedData: String,
        val hashedValue: String,
        val action: BlockedAddressAction,
        val emailAddressId: String? = null,
    )

    fun getEmailAddressBlocklistQueryResponse(
        blockedAddressesData: List<GetEmailAddressBlocklistQueryDataValues>,
    ): GraphQLResponse<GetEmailAddressBlocklistQuery.Data> =
        GraphQLResponse<GetEmailAddressBlocklistQuery.Data>(
            GetEmailAddressBlocklistQuery.Data(
                GetEmailAddressBlocklistQuery.GetEmailAddressBlocklist(
                    "GetEmailAddressBlocklist",
                    GetEmailAddressBlocklistResponse(
                        blockedAddressesData.map {
                            GetEmailAddressBlocklistResponse.BlockedAddress(
                                sealedValue =
                                    GetEmailAddressBlocklistResponse.SealedValue(
                                        "SealedAttribute",
                                        sealedAttribute =
                                            SealedAttribute(
                                                algorithm = SymmetricKeyEncryptionAlgorithm.AES_CBC_PKCS7PADDING.toString(),
                                                keyId = "mockKeyId",
                                                plainTextType = "plainText",
                                                base64EncodedSealedData = it.sealedData,
                                            ),
                                    ),
                                hashedBlockedValue = it.hashedValue,
                                action = it.action,
                                emailAddressId = it.emailAddressId,
                            )
                        },
                    ),
                ),
            ),
            null,
        )

    fun getEmailMessageQueryResponse(sealedData: String): GraphQLResponse<GetEmailMessageQuery.Data> =
        GraphQLResponse<GetEmailMessageQuery.Data>(
            GetEmailMessageQuery.Data(
                GetEmailMessageQuery.GetEmailMessage(
                    "GetEmailMessage",
                    SealedEmailMessage(
                        id = "id",
                        owner = "mockOwner",
                        owners =
                            listOf(
                                SealedEmailMessage.Owner(
                                    "mockOwner",
                                    "issuer",
                                ),
                            ),
                        emailAddressId = "mockEmailAddressId",
                        version = 1,
                        createdAtEpochMs = 1.0,
                        updatedAtEpochMs = 1.0,
                        sortDateEpochMs = 1.0,
                        folderId = "mockFolderId",
                        previousFolderId = "previousFolderId",
                        direction = EmailMessageDirection.INBOUND,
                        seen = false,
                        repliedTo = false,
                        forwarded = false,
                        state = EmailMessageState.DELIVERED,
                        clientRefId = "clientRefId",
                        rfc822Header =
                            SealedEmailMessage.Rfc822Header(
                                algorithm = SymmetricKeyEncryptionAlgorithm.AES_CBC_PKCS7PADDING.toString(),
                                keyId = "mockKeyId",
                                plainTextType = "plainText",
                                base64EncodedSealedData = sealedData,
                            ),
                        rfc822DataAttributes =
                            SealedEmailMessage.Rfc822DataAttributes(
                                bucket = "testBucket",
                                key = "testKey",
                            ),
                        size = 1.0,
                        encryptionStatus = EmailMessageEncryptionStatus.UNENCRYPTED,
                        emailMaskId = null,
                    ),
                ),
            ),
            null,
        )

    fun getEmailDomainsQueryResponse(domains: List<String>): GraphQLResponse<GetEmailDomainsQuery.Data> =
        GraphQLResponse<GetEmailDomainsQuery.Data>(
            GetEmailDomainsQuery.Data(
                GetEmailDomainsQuery.GetEmailDomains(
                    domains,
                ),
            ),
            null,
        )

    fun listEmailDomainsQueryResponse(items: List<EmailDomain>): GraphQLResponse<ListEmailDomainsQuery.Data> =
        GraphQLResponse<ListEmailDomainsQuery.Data>(
            ListEmailDomainsQuery.Data(
                items.map {
                    ListEmailDomainsQuery.ListEmailDomain(
                        "EmailDomain",
                        it,
                    )
                },
            ),
            null,
        )

    data class EmailAddressQueryResponseData(
        val emailAddressWithoutFolders: EmailAddressWithoutFolders = getEmailAddressWithoutFolder(),
        val folders: List<EmailAddress.Folder> =
            listOf(
                EmailAddress.Folder("__typename", getEmailFolder()),
            ),
    )

    fun listEmailAddressesQueryResponse(
        items: List<EmailAddressQueryResponseData>,
        nextToken: String? = null,
    ): GraphQLResponse<ListEmailAddressesQuery.Data> =
        GraphQLResponse<ListEmailAddressesQuery.Data>(
            ListEmailAddressesQuery.Data(
                ListEmailAddressesQuery.ListEmailAddresses(
                    items.map {
                        ListEmailAddressesQuery.Item(
                            "EmailAddress",
                            EmailAddress(
                                "EmailAddress",
                                it.folders,
                                it.emailAddressWithoutFolders,
                            ),
                        )
                    },
                    nextToken,
                ),
            ),
            null,
        )

    fun listEmailAddressesForSudoIdQueryResponse(
        items: List<EmailAddressQueryResponseData>,
        nextToken: String? = null,
    ): GraphQLResponse<ListEmailAddressesForSudoIdQuery.Data> =
        GraphQLResponse<ListEmailAddressesForSudoIdQuery.Data>(
            ListEmailAddressesForSudoIdQuery.Data(
                ListEmailAddressesForSudoIdQuery.ListEmailAddressesForSudoId(
                    items.map {
                        ListEmailAddressesForSudoIdQuery.Item(
                            "EmailAddress",
                            EmailAddress(
                                "EmailAddress",
                                it.folders,
                                it.emailAddressWithoutFolders,
                            ),
                        )
                    },
                    nextToken,
                ),
            ),
            null,
        )

    fun listEmailFoldersForEmailAddressIdQueryResponse(
        items: List<EmailAddress.Folder>,
        nextToken: String? = null,
    ): GraphQLResponse<ListEmailFoldersForEmailAddressIdQuery.Data> =
        GraphQLResponse<ListEmailFoldersForEmailAddressIdQuery.Data>(
            ListEmailFoldersForEmailAddressIdQuery.Data(
                ListEmailFoldersForEmailAddressIdQuery.ListEmailFoldersForEmailAddressId(
                    items.map {
                        ListEmailFoldersForEmailAddressIdQuery.Item(
                            "EmailFolder",
                            it.emailFolder,
                        )
                    },
                    nextToken,
                ),
            ),
            null,
        )

    fun listEmailMessagesForEmailAddressIdQueryResponse(
        items: List<SealedEmailMessage>,
        nextToken: String? = null,
    ): GraphQLResponse<ListEmailMessagesForEmailAddressIdQuery.Data> =
        GraphQLResponse<ListEmailMessagesForEmailAddressIdQuery.Data>(
            ListEmailMessagesForEmailAddressIdQuery.Data(
                ListEmailMessagesForEmailAddressIdQuery.ListEmailMessagesForEmailAddressId(
                    items.map {
                        ListEmailMessagesForEmailAddressIdQuery.Item(
                            "__typename",
                            it,
                        )
                    },
                    nextToken,
                ),
            ),
            null,
        )

    fun listEmailMessagesForEmailFolderIdQueryResponse(
        items: List<SealedEmailMessage>,
        nextToken: String? = null,
    ): GraphQLResponse<ListEmailMessagesForEmailFolderIdQuery.Data> =
        GraphQLResponse<ListEmailMessagesForEmailFolderIdQuery.Data>(
            ListEmailMessagesForEmailFolderIdQuery.Data(
                ListEmailMessagesForEmailFolderIdQuery.ListEmailMessagesForEmailFolderId(
                    items.map {
                        ListEmailMessagesForEmailFolderIdQuery.Item(
                            "__typename",
                            it,
                        )
                    },
                    nextToken,
                ),
            ),
            null,
        )

    fun listEmailMessagesQueryResponse(
        items: List<SealedEmailMessage>,
        nextToken: String? = null,
    ): GraphQLResponse<ListEmailMessagesQuery.Data> =
        GraphQLResponse<ListEmailMessagesQuery.Data>(
            ListEmailMessagesQuery.Data(
                ListEmailMessagesQuery.ListEmailMessages(
                    items.map {
                        ListEmailMessagesQuery.Item(
                            "__typename",
                            it,
                        )
                    },
                    nextToken,
                ),
            ),
            null,
        )

    fun listScheduledDraftMessagesForEmailAddressIdQueryResponse(
        items: List<ScheduledDraftMessage>,
        nextToken: String? = null,
    ): GraphQLResponse<ListScheduledDraftMessagesForEmailAddressIdQuery.Data> =
        GraphQLResponse<ListScheduledDraftMessagesForEmailAddressIdQuery.Data>(
            ListScheduledDraftMessagesForEmailAddressIdQuery.Data(
                ListScheduledDraftMessagesForEmailAddressIdQuery.ListScheduledDraftMessagesForEmailAddressId(
                    items.map {
                        ListScheduledDraftMessagesForEmailAddressIdQuery.Item(
                            "__typename",
                            it,
                        )
                    },
                    nextToken,
                ),
            ),
            null,
        )

    fun lookupEmailAddressPublicInfoQueryResponse(
        items: List<EmailAddressPublicInfo> =
            listOf(
                getEmailAddressPublicInfo(),
            ),
    ): GraphQLResponse<LookupEmailAddressesPublicInfoQuery.Data> =
        GraphQLResponse<LookupEmailAddressesPublicInfoQuery.Data>(
            LookupEmailAddressesPublicInfoQuery.Data(
                LookupEmailAddressesPublicInfoQuery.LookupEmailAddressesPublicInfo(
                    items.map {
                        LookupEmailAddressesPublicInfoQuery.Item(
                            "__typename",
                            it,
                        )
                    },
                ),
            ),
            null,
        )

    fun getPublicKeysForEmailQueryResponse(
        registrations: List<Pair<String, String>>,
        nextToken: String? = null,
    ): GraphQLResponse<GetPublicKeysForEmailQuery.Data> =
        GraphQLResponse<GetPublicKeysForEmailQuery.Data>(
            GetPublicKeysForEmailQuery.Data(
                GetPublicKeysForEmailQuery.GetPublicKeysForEmail(
                    "__typename",
                    PaginatedPublicKey(
                        registrations.map { (keyId, keyRingId) ->
                            PaginatedPublicKey.Item(
                                "__typename",
                                PublicKey(
                                    id = "$keyRingId/$keyId",
                                    keyId = keyId,
                                    keyRingId = keyRingId,
                                    algorithm = "RSAEncryptionOAEPAESCBC",
                                    keyFormat = KeyFormat.RSA_PUBLIC_KEY,
                                    publicKey = "publicKey",
                                    owner = "mockOwner",
                                    version = 1,
                                    createdAtEpochMs = 1.0,
                                    updatedAtEpochMs = 1.0,
                                ),
                            )
                        },
                        nextToken,
                    ),
                ),
            ),
            null,
        )

    fun provisionEmailAddressMutationResponse(
        emailAddress: EmailAddress =
            EmailAddress(
                "EmailAddress",
                folders =
                    listOf(
                        EmailAddress.Folder(
                            "__typename",
                            getEmailFolder(),
                        ),
                    ),
                getEmailAddressWithoutFolder(),
            ),
    ): GraphQLResponse<ProvisionEmailAddressMutation.Data> =
        GraphQLResponse<ProvisionEmailAddressMutation.Data>(
            ProvisionEmailAddressMutation.Data(
                ProvisionEmailAddressMutation.ProvisionEmailAddress(
                    "ProvisionEmailAddress",
                    emailAddress,
                ),
            ),
            null,
        )

    fun provisionEmailMaskMutationResponse(emailMask: EmailMask = getEmailMask()): GraphQLResponse<ProvisionEmailMaskMutation.Data> =
        GraphQLResponse<ProvisionEmailMaskMutation.Data>(
            ProvisionEmailMaskMutation.Data(
                provisionEmailMask =
                    ProvisionEmailMaskMutation.ProvisionEmailMask(
                        __typename = "EmailMask",
                        emailMask = emailMask,
                    ),
            ),
            null,
        )

    fun deprovisionEmailMaskMutationResponse(emailMask: EmailMask = getEmailMask()): GraphQLResponse<DeprovisionEmailMaskMutation.Data> =
        GraphQLResponse<DeprovisionEmailMaskMutation.Data>(
            DeprovisionEmailMaskMutation.Data(
                deprovisionEmailMask =
                    DeprovisionEmailMaskMutation.DeprovisionEmailMask(
                        __typename = "EmailMask",
                        emailMask = emailMask,
                    ),
            ),
            null,
        )

    fun updateEmailMaskMutationResponse(emailMask: EmailMask = getEmailMask()): GraphQLResponse<UpdateEmailMaskMutation.Data> =
        GraphQLResponse<UpdateEmailMaskMutation.Data>(
            UpdateEmailMaskMutation.Data(
                updateEmailMask =
                    UpdateEmailMaskMutation.UpdateEmailMask(
                        __typename = "EmailMask",
                        emailMask = emailMask,
                    ),
            ),
            null,
        )

    fun enableEmailMaskMutationResponse(
        emailMask: EmailMask = getEmailMask(status = EmailMaskStatus.ENABLED),
    ): GraphQLResponse<EnableEmailMaskMutation.Data> =
        GraphQLResponse<EnableEmailMaskMutation.Data>(
            EnableEmailMaskMutation.Data(
                enableEmailMask =
                    EnableEmailMaskMutation.EnableEmailMask(
                        __typename = "EmailMask",
                        emailMask = emailMask,
                    ),
            ),
            null,
        )

    fun disableEmailMaskMutationResponse(
        emailMask: EmailMask = getEmailMask(status = EmailMaskStatus.DISABLED),
    ): GraphQLResponse<DisableEmailMaskMutation.Data> =
        GraphQLResponse<DisableEmailMaskMutation.Data>(
            DisableEmailMaskMutation.Data(
                disableEmailMask =
                    DisableEmailMaskMutation.DisableEmailMask(
                        __typename = "EmailMask",
                        emailMask = emailMask,
                    ),
            ),
            null,
        )

    fun listEmailMasksQueryResponse(
        emailMasks: List<EmailMaskListInfo> = listOf(getEmailMaskListInfo()),
        nextToken: String? = null,
    ): GraphQLResponse<ListEmailMasksQuery.Data> =
        GraphQLResponse<ListEmailMasksQuery.Data>(
            ListEmailMasksQuery.Data(
                listEmailMasks =
                    ListEmailMasksQuery.ListEmailMasks(
                        items =
                            emailMasks.map {
                                ListEmailMasksQuery.Item(
                                    __typename = "EmailMask",
                                    emailMaskListInfo = it,
                                )
                            },
                        nextToken = nextToken,
                    ),
            ),
            null,
        )

    fun getEmailMaskByIdQueryResponse(emailMask: EmailMask? = getEmailMask()): GraphQLResponse<GetEmailMaskByIdQuery.Data> =
        GraphQLResponse<GetEmailMaskByIdQuery.Data>(
            GetEmailMaskByIdQuery.Data(
                getEmailMaskById =
                    emailMask?.let {
                        GetEmailMaskByIdQuery.GetEmailMaskById(
                            __typename = "EmailMask",
                            emailMask = it,
                        )
                    },
            ),
            null,
        )

    fun scheduleSendDraftMessageMutationResponse(
        scheduledDraftMessage: ScheduledDraftMessage,
    ): GraphQLResponse<ScheduleSendDraftMessageMutation.Data> =
        GraphQLResponse<ScheduleSendDraftMessageMutation.Data>(
            ScheduleSendDraftMessageMutation.Data(
                ScheduleSendDraftMessageMutation.ScheduleSendDraftMessage(
                    "ScheduledDraftMessage",
                    scheduledDraftMessage,
                ),
            ),
            null,
        )

    fun sendEmailMessageMutationResponse(
        id: String,
        createdAtEpochMs: Double,
    ): GraphQLResponse<SendEmailMessageMutation.Data> =
        GraphQLResponse<SendEmailMessageMutation.Data>(
            SendEmailMessageMutation.Data(
                SendEmailMessageMutation.SendEmailMessageV2(
                    "SendEmailMessageV2",
                    SendEmailMessageResult(
                        id,
                        createdAtEpochMs,
                    ),
                ),
            ),
            null,
        )

    fun sendEncryptedEmailMessageMutationResponse(
        id: String,
        createdAtEpochMs: Double,
    ): GraphQLResponse<SendEncryptedEmailMessageMutation.Data> =
        GraphQLResponse<SendEncryptedEmailMessageMutation.Data>(
            SendEncryptedEmailMessageMutation.Data(
                SendEncryptedEmailMessageMutation.SendEncryptedEmailMessage(
                    "sendEncryptedEmailMessage",
                    SendEmailMessageResult(
                        id,
                        createdAtEpochMs,
                    ),
                ),
            ),
            null,
        )

    fun sendMaskedEmailMessageMutationResponse(
        id: String,
        createdAtEpochMs: Double,
    ): GraphQLResponse<SendMaskedEmailMessageMutation.Data> =
        GraphQLResponse<SendMaskedEmailMessageMutation.Data>(
            SendMaskedEmailMessageMutation.Data(
                SendMaskedEmailMessageMutation.SendMaskedEmailMessage(
                    "sendMaskedEmailMessage",
                    SendEmailMessageResult(
                        id,
                        createdAtEpochMs,
                    ),
                ),
            ),
            null,
        )

    fun unblockEmailAddressesMutationResponse(
        status: BlockEmailAddressesBulkUpdateStatus = BlockEmailAddressesBulkUpdateStatus.SUCCESS,
        failedAddresses: List<String> = emptyList(),
        successAddresses: List<String> = emptyList(),
    ): GraphQLResponse<UnblockEmailAddressesMutation.Data> =
        GraphQLResponse<UnblockEmailAddressesMutation.Data>(
            UnblockEmailAddressesMutation.Data(
                UnblockEmailAddressesMutation.UnblockEmailAddresses(
                    "UnblockAddressesResult",
                    UnblockAddressesResult(
                        status,
                        failedAddresses,
                        successAddresses,
                    ),
                ),
            ),
            null,
        )

    fun updateCustomEmailFolderMutationResponse(
        emailFolder: EmailFolder = getEmailFolder(),
    ): GraphQLResponse<UpdateCustomEmailFolderMutation.Data> =
        GraphQLResponse<UpdateCustomEmailFolderMutation.Data>(
            UpdateCustomEmailFolderMutation.Data(
                UpdateCustomEmailFolderMutation.UpdateCustomEmailFolder(
                    "UpdateCustomEmailFolder",
                    emailFolder,
                ),
            ),
            null,
        )

    fun updateEmailAddressMetadataMutationResponse(emailAddressId: String): GraphQLResponse<UpdateEmailAddressMetadataMutation.Data> =
        GraphQLResponse<UpdateEmailAddressMetadataMutation.Data>(
            UpdateEmailAddressMetadataMutation.Data(
                emailAddressId,
            ),
            null,
        )

    fun updateEmailMessagesMutationResponse(
        status: UpdateEmailMessagesStatus = UpdateEmailMessagesStatus.SUCCESS,
        failedMessages: List<UpdateEmailMessagesResult.FailedMessage> = emptyList(),
        successMessages: List<UpdateEmailMessagesResult.SuccessMessage> = emptyList(),
    ): GraphQLResponse<UpdateEmailMessagesMutation.Data> =
        GraphQLResponse<UpdateEmailMessagesMutation.Data>(
            UpdateEmailMessagesMutation.Data(
                UpdateEmailMessagesMutation.UpdateEmailMessagesV2(
                    "UpdateEmailMessagesV2",
                    UpdateEmailMessagesResult(
                        status,
                        failedMessages,
                        successMessages,
                    ),
                ),
            ),
            null,
        )

    fun getEmailMask(
        id: String = "mockEmailMaskId",
        owner: String = "mockOwner",
        keyRingId: String = "mockKeyRingId",
        identityId: String = "mockIdentityId",
        maskAddress: String = "mask@example.com",
        realAddress: String = "real@example.com",
        status: EmailMaskStatus = EmailMaskStatus.ENABLED,
        realAddressType: EmailMaskRealAddressType = EmailMaskRealAddressType.EXTERNAL,
        metadata: EmailMask.Metadata? = null,
        expiresAtEpochSec: Int? = null,
    ) = EmailMask(
        id = id,
        owner = owner,
        owners =
            listOf(
                EmailMask.Owner(
                    id = owner,
                    issuer = "issuer",
                ),
            ),
        keyRingId = keyRingId,
        identityId = identityId,
        maskAddress = maskAddress,
        realAddress = realAddress,
        realAddressType = realAddressType,
        status = status,
        inboundReceived = 0,
        inboundDelivered = 0,
        outboundReceived = 0,
        outboundDelivered = 0,
        spamCount = 0,
        virusCount = 0,
        metadata = metadata,
        expiresAtEpochSec = expiresAtEpochSec,
        createdAtEpochMs = 1.0,
        updatedAtEpochMs = 2.0,
        version = 1,
    )

    fun getEmailMaskListInfo(
        id: String = "mockEmailMaskId",
        owner: String = "mockOwner",
        keyRingId: String = "mockKeyRingId",
        identityId: String = "mockIdentityId",
        maskAddress: String = "mask@example.com",
        status: EmailMaskStatus = EmailMaskStatus.ENABLED,
        realAddressType: EmailMaskRealAddressType = EmailMaskRealAddressType.EXTERNAL,
        metadata: EmailMaskListInfo.Metadata? = null,
        expiresAtEpochSec: Int? = null,
    ) = EmailMaskListInfo(
        id = id,
        owner = owner,
        owners =
            listOf(
                EmailMaskListInfo.Owner(
                    id = owner,
                    issuer = "issuer",
                ),
            ),
        keyRingId = keyRingId,
        identityId = identityId,
        maskAddress = maskAddress,
        realAddressType = realAddressType,
        status = status,
        inboundReceived = 0,
        inboundDelivered = 0,
        outboundReceived = 0,
        outboundDelivered = 0,
        spamCount = 0,
        virusCount = 0,
        metadata = metadata,
        expiresAtEpochSec = expiresAtEpochSec,
        createdAtEpochMs = 1.0,
        updatedAtEpochMs = 2.0,
        version = 1,
    )
}
