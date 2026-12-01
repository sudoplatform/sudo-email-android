/*
 * Copyright © 2025 Anonyome Labs, Inc. All rights reserved.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.sudoplatform.sudoemail.client

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sudoplatform.sudoemail.BaseIntegrationTest
import com.sudoplatform.sudoemail.SudoEmailClient
import com.sudoplatform.sudoemail.keys.DeviceKeyManager
import com.sudoplatform.sudoemail.types.DateRange
import com.sudoplatform.sudoemail.types.EmailAddress
import com.sudoplatform.sudoemail.types.EmailFolder
import com.sudoplatform.sudoemail.types.EmailMessage
import com.sudoplatform.sudoemail.types.EmailMessageDateRange
import com.sudoplatform.sudoemail.types.ListAPIResult
import com.sudoplatform.sudoemail.types.SortOrder
import com.sudoplatform.sudoemail.types.State
import com.sudoplatform.sudoemail.types.inputs.CreateCustomEmailFolderInput
import com.sudoplatform.sudoemail.types.inputs.EmailMessageFilterInput
import com.sudoplatform.sudoemail.types.inputs.EmailMessageMailboxType
import com.sudoplatform.sudoemail.types.inputs.EmailMessageStateFilter
import com.sudoplatform.sudoemail.types.inputs.EmailMessageStateFilterInput
import com.sudoplatform.sudoemail.types.inputs.ListEmailMessagesForEmailFolderIdInput
import com.sudoplatform.sudoemail.types.inputs.ListEmailMessagesInput
import com.sudoplatform.sudoemail.types.inputs.MailboxIdsFilterInput
import com.sudoplatform.sudoemail.types.inputs.StringFieldFilterInput
import com.sudoplatform.sudoemail.types.inputs.UpdateEmailMessagesInput
import io.kotlintest.fail
import io.kotlintest.matchers.collections.shouldHaveSize
import io.kotlintest.matchers.doubles.shouldBeGreaterThan
import io.kotlintest.matchers.numerics.shouldBeGreaterThan
import io.kotlintest.matchers.numerics.shouldBeGreaterThanOrEqual
import io.kotlintest.matchers.numerics.shouldBeLessThan
import io.kotlintest.matchers.numerics.shouldBeLessThanOrEqual
import io.kotlintest.matchers.types.shouldBeInstanceOf
import io.kotlintest.shouldBe
import io.kotlintest.shouldNotBe
import io.kotlintest.shouldThrow
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Date
import java.util.UUID

/**
 * Test the operation of [SudoEmailClient.listEmailMessagesForEmailFolderId].
 */
@RunWith(AndroidJUnit4::class)
class ListEmailMessagesForEmailFolderIdIntegrationTest : BaseIntegrationTest() {
    companion object {
        private var setupComplete = false
        private lateinit var emailAddress: EmailAddress
        private lateinit var inboxFolder: EmailFolder
        private lateinit var ownershipProof: String
    }

    private val messageCount = 3
    private val inNetworkSubjectPrefix = "listEmailMessagesForEmailFolderId In-network"
    private val outNetworkSubjectPrefix = "listEmailMessagesForEmailFolderId Out-network"
    private val unsubscribableSubjectPrefix = "listEmailMessagesForEmailFolderId Unsubscribable"
    private val expectedInboundCount = if (testSentEmailBucket != null) 3 else 1
    private val expectedOutboundMessageCount = messageCount
    private val expectedTotalMessageCount = expectedInboundCount + expectedOutboundMessageCount

    @Before
    fun setup() =
        runTest {
            if (setupComplete) return@runTest
            ownershipProof = sharedOwnershipProof()

            emailAddress = provisionEmailAddress(emailClient, ownershipProof, alias = "Ted Bear")
            for (i in 0 until messageCount) {
                if (i % 3 == 0) { // In-network (E2EE) message
                    val subject = "$inNetworkSubjectPrefix $i ${UUID.randomUUID()}"
                    val result =
                        sendEmailMessage(
                            emailClient,
                            emailAddress,
                            toAddresses =
                                listOf(
                                    EmailMessage.EmailAddress(emailAddress.emailAddress, emailAddress.displayName),
                                ),
                            subject = subject,
                        )
                    result.id.isBlank() shouldBe false
                } else if (i % 3 == 1) { // Out-network (non-E2EE) message
                    val subject = "$outNetworkSubjectPrefix $i ${UUID.randomUUID()}"
                    val result =
                        sendEmailMessage(
                            emailClient,
                            emailAddress,
                            toAddresses =
                                if (testSentEmailBucket == null) {
                                    listOf(
                                        EmailMessage.EmailAddress(
                                            emailAddress = successSimulatorAddress,
                                            displayName = "Success Simulator",
                                        ),
                                    )
                                } else {
                                    listOf(
                                        EmailMessage.EmailAddress(
                                            emailAddress = successSimulatorAddress,
                                            displayName = "Success Simulator",
                                        ),
                                        EmailMessage.EmailAddress(emailAddress = emailAddress.emailAddress),
                                    )
                                },
                            subject = subject,
                        )
                    result.id.isBlank() shouldBe false
                } else { // Out-network with Unsubscribe
                    val subject = "$unsubscribableSubjectPrefix $i ${UUID.randomUUID()}"
                    val rawRfc822 =
                        listOf(
                            "From: ${emailAddress.emailAddress}",
                            "To: ${if (testSentEmailBucket == null) successSimulatorAddress else emailAddress.emailAddress}",
                            "Subject: $subject",
                            "List-Unsubscribe: <$mailtoUnsubscribe>, <$oneClickUnsubscribe>",
                            listUnsubscribePostHeader,
                            "MIME-Version: 1.0",
                            "Content-Type: text/plain; charset=utf-8",
                            "",
                        ).joinToString("\r\n")
                    val result = sendRawEmailMessage(emailAddress.id, rawRfc822.toByteArray())
                    result.isBlank() shouldBe false
                }
            }

            when (
                val listEmailMessages =
                    waitForMessages(
                        expectedTotalMessageCount,
                        ListEmailMessagesInput(),
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe expectedTotalMessageCount
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
            inboxFolder = getFolderByName(emailClient, emailAddress.id, "SENT") ?: fail("EmailFolder could not be found")
            setupComplete = true
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldReturnEmailMessageListResult() =
        runTest(timeout = kotlin.time.Duration.parse("2m")) {
            setupComplete shouldBe true
            when (
                val listEmailMessages =
                    waitForMessagesByFolder(
                        expectedOutboundMessageCount,
                        ListEmailMessagesForEmailFolderIdInput(
                            inboxFolder.id,
                        ),
                    )
            ) {
                is ListAPIResult.Success -> {
                    val inbound = listEmailMessages.result.items
                    inbound.size shouldBe expectedOutboundMessageCount
                    with(inbound[0]) {
                        from.firstOrNull()?.emailAddress shouldBe emailAddress.emailAddress
                        to.firstOrNull()?.emailAddress shouldBe emailAddress.emailAddress
                        hasAttachments shouldBe false
                        size shouldBeGreaterThan 0.0
                        folderId shouldBe inboxFolder.id
                    }
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldRespectLimit() =
        runTest(timeout = kotlin.time.Duration.parse("2m")) {
            setupComplete shouldBe true
            var nextToken: String? = null
            var pageCount = 0
            do {
                val listEmailMessagesInput =
                    ListEmailMessagesForEmailFolderIdInput(
                        folderId = inboxFolder.id,
                        limit = 1,
                        nextToken = nextToken,
                    )

                when (val listEmailMessages = emailClient.listEmailMessagesForEmailFolderId(listEmailMessagesInput)) {
                    is ListAPIResult.Success -> {
                        listEmailMessages.result.items.size shouldBeLessThanOrEqual 1
                        nextToken = listEmailMessages.result.nextToken
                        pageCount++
                    }

                    else -> {
                        fail("Unable to list email messages for folder")
                    }
                }
            } while (nextToken != null)
            pageCount shouldBe expectedOutboundMessageCount
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldRespectSortDateRange() =
        runTest(timeout = kotlin.time.Duration.parse("2m")) {
            setupComplete shouldBe true
            val listEmailMessagesInput =
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = inboxFolder.id,
                    dateRange =
                        EmailMessageDateRange(
                            sortDate =
                                DateRange(
                                    startDate = emailAddress.createdAt,
                                    endDate = Date(emailAddress.createdAt.time + 100000),
                                ),
                        ),
                )
            when (
                val listEmailMessages =
                    waitForMessagesByFolder(
                        expectedOutboundMessageCount,
                        listEmailMessagesInput,
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe expectedOutboundMessageCount
                    listEmailMessages.result.nextToken shouldBe null
                    with(listEmailMessages.result) {
                        items.forEachIndexed { index, element ->
                            if (index < items.size - 1) {
                                element.sortDate.time shouldBeGreaterThan
                                    listEmailMessages.result.items[index + 1]
                                        .sortDate.time
                            }
                        }
                    }
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldRespectUpdatedAtDateRange() =
        runTest(timeout = kotlin.time.Duration.parse("2m")) {
            setupComplete shouldBe true
            val listEmailMessagesInput =
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = inboxFolder.id,
                    dateRange =
                        EmailMessageDateRange(
                            updatedAt =
                                DateRange(
                                    startDate = emailAddress.createdAt,
                                    endDate = Date(emailAddress.createdAt.time + 100000),
                                ),
                        ),
                )
            when (
                val listEmailMessages =
                    waitForMessagesByFolder(
                        expectedOutboundMessageCount,
                        listEmailMessagesInput,
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe expectedOutboundMessageCount
                    listEmailMessages.result.nextToken shouldBe null
                    listEmailMessages.result.items.forEach {
                        it.folderId shouldBe inboxFolder.id
                    }
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldReturnEmptyListForOutOfDateRangeSortDate() =
        runTest {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = inboxFolder.id,
                    dateRange =
                        EmailMessageDateRange(
                            sortDate =
                                DateRange(
                                    startDate = sharedSudo().createdAt,
                                    endDate = emailAddress.createdAt,
                                ),
                        ),
                )
            when (
                val listEmailMessages =
                    emailClient.listEmailMessagesForEmailFolderId(listEmailMessagesInput)
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.isEmpty() shouldBe true
                    listEmailMessages.result.nextToken shouldBe null
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldReturnEmptyListForOutOfDateRangeUpdatedAtDate() =
        runTest {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = inboxFolder.id,
                    dateRange =
                        EmailMessageDateRange(
                            updatedAt =
                                DateRange(
                                    startDate = sharedSudo().createdAt,
                                    endDate = emailAddress.createdAt,
                                ),
                        ),
                )
            when (
                val listEmailMessages =
                    emailClient.listEmailMessagesForEmailFolderId(listEmailMessagesInput)
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.isEmpty() shouldBe true
                    listEmailMessages.result.nextToken shouldBe null
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldThrowForMultipleDateRangeSpecified() =
        runTest {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = inboxFolder.id,
                    dateRange =
                        EmailMessageDateRange(
                            sortDate =
                                DateRange(
                                    startDate = emailAddress.createdAt,
                                    endDate = Date(emailAddress.createdAt.time + 100000),
                                ),
                            updatedAt =
                                DateRange(
                                    startDate = emailAddress.createdAt,
                                    endDate = Date(emailAddress.createdAt.time + 100000),
                                ),
                        ),
                )
            shouldThrow<SudoEmailClient.EmailMessageException.InvalidArgumentException> {
                emailClient.listEmailMessagesForEmailFolderId(listEmailMessagesInput)
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldThrowWhenInputStartDateGreaterThanEndDateForSortDateRange() =
        runTest {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = inboxFolder.id,
                    dateRange =
                        EmailMessageDateRange(
                            sortDate =
                                DateRange(
                                    startDate = Date(emailAddress.createdAt.time + 100000),
                                    endDate = emailAddress.createdAt,
                                ),
                        ),
                )
            shouldThrow<SudoEmailClient.EmailMessageException.InvalidArgumentException> {
                emailClient.listEmailMessagesForEmailFolderId(listEmailMessagesInput)
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldThrowWhenInputStartDateGreaterThanEndDateForUpdatedAtDateRange() =
        runTest {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = inboxFolder.id,
                    dateRange =
                        EmailMessageDateRange(
                            updatedAt =
                                DateRange(
                                    startDate = Date(emailAddress.createdAt.time + 100000),
                                    endDate = emailAddress.createdAt,
                                ),
                        ),
                )
            shouldThrow<SudoEmailClient.EmailMessageException.InvalidArgumentException> {
                emailClient.listEmailMessagesForEmailFolderId(listEmailMessagesInput)
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldReturnEmailMessageListAscending() =
        runTest(timeout = kotlin.time.Duration.parse("2m")) {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = inboxFolder.id,
                    dateRange =
                        EmailMessageDateRange(
                            sortDate =
                                DateRange(
                                    startDate = emailAddress.createdAt,
                                    endDate = Date(emailAddress.createdAt.time + 100000),
                                ),
                        ),
                    sortOrder = SortOrder.ASC,
                )
            when (
                val listEmailMessages =
                    waitForMessagesByFolder(
                        expectedOutboundMessageCount,
                        listEmailMessagesInput,
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe expectedOutboundMessageCount
                    listEmailMessages.result.nextToken shouldBe null
                    with(listEmailMessages.result) {
                        items.forEachIndexed { index, element ->
                            if (index < items.size - 1) {
                                element.sortDate.time shouldBeLessThan
                                    listEmailMessages.result.items[index + 1]
                                        .sortDate.time
                            }
                        }
                    }
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldReturnEmailMessageListDescending() =
        runTest(timeout = kotlin.time.Duration.parse("3m")) {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = inboxFolder.id,
                    sortOrder = SortOrder.DESC,
                )
            when (
                val listEmailMessages =
                    waitForMessagesByFolder(
                        expectedOutboundMessageCount,
                        listEmailMessagesInput,
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe expectedOutboundMessageCount
                    listEmailMessages.result.nextToken shouldBe null
                    with(listEmailMessages.result) {
                        items.forEachIndexed { index, element ->
                            if (index < items.size - 1) {
                                element.sortDate.time shouldBeGreaterThan
                                    listEmailMessages.result.items[index + 1]
                                        .sortDate.time
                            }
                        }
                    }
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldReturnEmptyListWhenFolderContainsNoMessages() =
        runTest {
            setupComplete shouldBe true

            val trashFolder =
                getFolderByName(emailClient, emailAddress.id, "TRASH")
                    ?: fail("EmailFolder could not be found")

            val listEmailMessagesInput =
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = trashFolder.id,
                    sortOrder = SortOrder.DESC,
                )
            when (
                val listEmailMessages =
                    waitForMessagesByFolder(
                        0,
                        listEmailMessagesInput,
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe 0
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldReturnEmptyListForNonExistingEmailFolder() =
        runTest {
            val listEmailMessagesInput =
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = "nonExistentId",
                )
            when (
                val listEmailMessages =
                    emailClient.listEmailMessagesForEmailFolderId(listEmailMessagesInput)
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.isEmpty() shouldBe true
                    listEmailMessages.result.nextToken shouldBe null
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldReturnPartialResult() =
        runTest(timeout = kotlin.time.Duration.parse("2m")) {
            setupComplete shouldBe true

            // Reset client to cause key not found errors
            val keyArchive = emailClient.exportKeys()
            try {
                emailClient.reset()

                val listEmailMessagesForEmailFolderIdInput =
                    ListEmailMessagesForEmailFolderIdInput(
                        folderId = inboxFolder.id,
                    )
                when (
                    val listEmailMessages =
                        emailClient.listEmailMessagesForEmailFolderId(listEmailMessagesForEmailFolderIdInput)
                ) {
                    is ListAPIResult.Partial -> {
                        listEmailMessages.result.items.size shouldBe 0
                        listEmailMessages.result.failed.size shouldBe expectedOutboundMessageCount
                        listEmailMessages.result.nextToken shouldBe null
                        listEmailMessages.result.failed[0]
                            .cause
                            .shouldBeInstanceOf<DeviceKeyManager.DeviceKeyManagerException.DecryptionException>()
                    }

                    else -> {
                        emailClient.importKeys(keyArchive)
                        fail("Unexpected ListAPIResult")
                    }
                }
            } catch (e: Exception) {
                fail("Unexpected error ${e.message}")
            } finally {
                emailClient.importKeys(keyArchive)
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldRespectIncludeDeletedMessagesFlag() =
        runTest(timeout = kotlin.time.Duration.parse("3m")) {
            setupComplete shouldBe true

            var messageId = ""
            val sendEmailMessageResult =
                sendEmailMessage(
                    client = emailClient,
                    fromAddress = emailAddress,
                    toAddresses = listOf(EmailMessage.EmailAddress(emailAddress = emailAddress.emailAddress)),
                    subject =
                        "listEmailMessagesForEmailFolderIdShouldRespectIncludeDeletedMessagesFlag" +
                            " ${UUID.randomUUID()}",
                )
            messageId = sendEmailMessageResult.id

            // Filtering here by address id as well because there could be a deleted aliased message in there
            val addressFilter =
                EmailMessageFilterInput(
                    mailboxIds =
                        listOf(
                            MailboxIdsFilterInput(
                                type = EmailMessageMailboxType.ADDRESS,
                                id = StringFieldFilterInput(equal = emailAddress.id),
                            ),
                        ),
                )

            when (
                val listEmailMessages =
                    waitForMessagesByFolder(
                        expectedOutboundMessageCount + 1,
                        ListEmailMessagesForEmailFolderIdInput(
                            inboxFolder.id,
                            filter = addressFilter,
                        ),
                    )
            ) {
                is ListAPIResult.Success -> {
                    val inbound = listEmailMessages.result.items
                    inbound.size shouldBe expectedOutboundMessageCount + 1
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }

            val deleteResult = emailClient.deleteEmailMessage(messageId)
            deleteResult shouldNotBe null

            // Without flag
            val inputWithoutFlag =
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = inboxFolder.id,
                    filter = addressFilter,
                )
            when (
                val listEmailMessages = emailClient.listEmailMessagesForEmailFolderId(inputWithoutFlag)
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items shouldHaveSize expectedOutboundMessageCount
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }

            // With flag
            val inputWithFlag =
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = inboxFolder.id,
                    includeDeletedMessages = true,
                    filter = addressFilter,
                )
            when (
                val listEmailMessages = emailClient.listEmailMessagesForEmailFolderId(inputWithFlag)
            ) {
                is ListAPIResult.Success -> {
                    // Allowing for messages that were retried and deleted here
                    listEmailMessages.result.items.size shouldBeGreaterThanOrEqual expectedOutboundMessageCount + 1
                    listEmailMessages.result.items
                        .first { it.id == messageId }
                        .state shouldBe State.DELETED
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }

            // Using DELETED state
            val inputWithStateFilter =
                ListEmailMessagesForEmailFolderIdInput(
                    folderId = inboxFolder.id,
                    includeDeletedMessages = true,
                    filter =
                        EmailMessageFilterInput(
                            state =
                                EmailMessageStateFilterInput(
                                    equal = EmailMessageStateFilter.DELETED,
                                ),
                        ),
                )

            when (
                val listEmailMessages =
                    waitForMessagesByFolder(
                        1,
                        inputWithStateFilter,
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items shouldHaveSize 1
                    listEmailMessages.result.items
                        .first()
                        .id shouldBe messageId
                    listEmailMessages.result.items
                        .first()
                        .state shouldBe State.DELETED
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldWorkForCustomFolders() =
        runTest {
            setupComplete shouldBe true
            var messageId = ""
            when (
                val listEmailMessages =
                    waitForMessagesByFolder(
                        expectedOutboundMessageCount,
                        ListEmailMessagesForEmailFolderIdInput(
                            inboxFolder.id,
                        ),
                    )
            ) {
                is ListAPIResult.Success -> {
                    val messages = listEmailMessages.result.items
                    messages.size shouldBe expectedOutboundMessageCount
                    messageId = messages[0].id
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }

            val customFolder = emailClient.createCustomEmailFolder(CreateCustomEmailFolderInput(emailAddress.id, "CUSTOM"))

            try {
                emailClient.updateEmailMessages(
                    UpdateEmailMessagesInput(listOf(messageId), UpdateEmailMessagesInput.UpdatableValues(folderId = customFolder.id)),
                )

                when (
                    val listEmailMessages =
                        waitForMessagesByFolder(
                            1,
                            ListEmailMessagesForEmailFolderIdInput(
                                customFolder.id,
                            ),
                        )
                ) {
                    is ListAPIResult.Success -> {
                        val messages = listEmailMessages.result.items
                        messages.size shouldBe 1
                        messages[0].id shouldBe messageId
                    }

                    else -> {
                        emailClient.updateEmailMessages(
                            UpdateEmailMessagesInput(
                                listOf(messageId),
                                UpdateEmailMessagesInput.UpdatableValues(folderId = inboxFolder.id),
                            ),
                        )
                        fail("Unexpected ListAPIResult")
                    }
                }
            } catch (e: Exception) {
                fail("Unexpected error ${e.message}")
            } finally {
                emailClient.updateEmailMessages(
                    UpdateEmailMessagesInput(listOf(messageId), UpdateEmailMessagesInput.UpdatableValues(folderId = inboxFolder.id)),
                )
            }
        }

    @Test
    fun listEmailMessagesForEmailFolderIdShouldRespectMailboxIdsFilter() =
        runTest(timeout = kotlin.time.Duration.parse("3m")) {
            setupComplete shouldBe true
            val aliasesEnabled = emailClient.getConfigurationData().emailAliasesEnabled

            if (aliasesEnabled) {
                val aliasDomains = getAliasDomains(emailClient)
                aliasDomains.size shouldBeGreaterThanOrEqual 1

                val aliasLocalPart = generateSafeLocalPart("android-mbx-alias")
                val aliasAddress = "$aliasLocalPart@${aliasDomains.first()}"
                val provisionedAlias =
                    provisionEmailAlias(
                        aliasAddress = aliasAddress,
                        realAddress = emailAddress.emailAddress,
                        ownershipProofToken = ownershipProof,
                    )

                // Send an inbound message via the alias address (routes to the real recipient address)
                val aliasedSubject = "Aliased inbound message ${UUID.randomUUID()}"
                val aliasedMessageId =
                    sendAliasedEmailMessage(
                        emailClient,
                        fromAlias = provisionedAlias,
                        toAddresses = listOf(EmailMessage.EmailAddress(provisionedAlias.aliasAddress)),
                        subject = aliasedSubject,
                    ).id

                try {
                    waitForMessagesByFolder(
                        expectedOutboundMessageCount + 1,
                        ListEmailMessagesForEmailFolderIdInput(folderId = inboxFolder.id),
                    )

                    // Filter by ADDRESS mailbox id - should return only the non-alias message
                    val addressFilter =
                        EmailMessageFilterInput(
                            mailboxIds =
                                listOf(
                                    MailboxIdsFilterInput(
                                        type = EmailMessageMailboxType.ADDRESS,
                                        id = StringFieldFilterInput(equal = emailAddress.id),
                                    ),
                                ),
                        )
                    when (
                        val addressFiltered =
                            emailClient.listEmailMessagesForEmailFolderId(
                                ListEmailMessagesForEmailFolderIdInput(
                                    folderId = inboxFolder.id,
                                    filter = addressFilter,
                                ),
                            )
                    ) {
                        is ListAPIResult.Success -> {
                            addressFiltered.result.items shouldHaveSize expectedOutboundMessageCount
                            addressFiltered.result.items[0].emailAliasId shouldBe null
                        }

                        else -> {
                            emailClient.deleteEmailMessage(aliasedMessageId)
                            fail("Unexpected ListAPIResult when filtering by ADDRESS mailbox id")
                        }
                    }

                    // Filter by MASK mailbox id - should return only the aliased message
                    val aliasFilter =
                        EmailMessageFilterInput(
                            mailboxIds =
                                listOf(
                                    MailboxIdsFilterInput(
                                        type = EmailMessageMailboxType.MASK,
                                        id = StringFieldFilterInput(equal = provisionedAlias.id),
                                    ),
                                ),
                        )
                    when (
                        val aliasFiltered =
                            emailClient.listEmailMessagesForEmailFolderId(
                                ListEmailMessagesForEmailFolderIdInput(
                                    folderId = inboxFolder.id,
                                    filter = aliasFilter,
                                ),
                            )
                    ) {
                        is ListAPIResult.Success -> {
                            aliasFiltered.result.items shouldHaveSize 1
                            aliasFiltered.result.items[0].subject shouldBe aliasedSubject
                            aliasFiltered.result.items[0].emailAliasId shouldBe provisionedAlias.id
                        }

                        else -> {
                            emailClient.deleteEmailMessage(aliasedMessageId)
                            fail("Unexpected ListAPIResult when filtering by MASK mailbox id")
                        }
                    }
                } catch (e: Exception) {
                    fail("Unexpected error ${e.message}")
                } finally {
                    emailClient.deleteEmailMessage(aliasedMessageId)
                }
            }
        }
}
