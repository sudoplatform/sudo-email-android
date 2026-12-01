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
import com.sudoplatform.sudoemail.types.Direction
import com.sudoplatform.sudoemail.types.EmailAddress
import com.sudoplatform.sudoemail.types.EmailMessage
import com.sudoplatform.sudoemail.types.EmailMessageDateRange
import com.sudoplatform.sudoemail.types.EncryptionStatus
import com.sudoplatform.sudoemail.types.ListAPIResult
import com.sudoplatform.sudoemail.types.SortOrder
import com.sudoplatform.sudoemail.types.State
import com.sudoplatform.sudoemail.types.inputs.ListEmailAddressesInput
import com.sudoplatform.sudoemail.types.inputs.ListEmailMessagesForEmailAddressIdInput
import com.sudoplatform.sudoemail.types.inputs.ListEmailMessagesInput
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
 * Test the operation of [SudoEmailClient.listEmailMessagesForEmailAddressId].
 */
@RunWith(AndroidJUnit4::class)
class ListEmailMessagesForEmailAddressIdIntegrationTest : BaseIntegrationTest() {
    companion object {
        private var setupComplete = false
        private lateinit var fromAddress: EmailAddress
        private lateinit var toAddress: EmailAddress
    }

    private val messageCount = 3
    private val inNetworkSubjectPrefix = "listEmailMessagesForEmailAddressId In-network"
    private val outNetworkSubjectPrefix = "listEmailMessagesForEmailAddressId Out-network"
    private val unsubscribableSubjectPrefix = "listEmailMessagesForEmailAddressId Unsubscribable"
    private val expectedInboundCount = if (testSentEmailBucket != null) 3 else 1
    private val expectedOutboundMessageCount = messageCount
    private val expectedTotalMessageCount = expectedInboundCount + expectedOutboundMessageCount

    @Before
    fun setup() =
        runTest {
            if (setupComplete) return@runTest
            val ownershipProof = sharedOwnershipProof()

            fromAddress = provisionEmailAddress(emailClient, ownershipProof)
            toAddress = provisionEmailAddress(emailClient, ownershipProof)
            for (i in 0 until messageCount) {
                if (i % 3 == 0) { // In-network (E2EE) message
                    val subject = "$inNetworkSubjectPrefix $i ${UUID.randomUUID()}"
                    val result =
                        sendEmailMessage(
                            emailClient,
                            fromAddress,
                            toAddresses =
                                listOf(
                                    EmailMessage.EmailAddress(toAddress.emailAddress),
                                ),
                            subject = subject,
                        )
                    result.id.isBlank() shouldBe false
                } else if (i % 3 == 1) { // Out-network (non-E2EE) message
                    val subject = "$outNetworkSubjectPrefix $i ${UUID.randomUUID()}"
                    val result =
                        sendEmailMessage(
                            emailClient,
                            fromAddress,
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
                                        EmailMessage.EmailAddress(emailAddress = toAddress.emailAddress),
                                    )
                                },
                            subject = subject,
                        )
                    result.id.isBlank() shouldBe false
                } else { // Out-network with Unsubscribe
                    val subject = "$unsubscribableSubjectPrefix $i ${UUID.randomUUID()}"
                    val rawRfc822 =
                        listOf(
                            "From: ${fromAddress.emailAddress}",
                            "To: ${if (testSentEmailBucket == null) successSimulatorAddress else toAddress.emailAddress}",
                            "Subject: $subject",
                            "List-Unsubscribe: <$mailtoUnsubscribe>, <$oneClickUnsubscribe>",
                            listUnsubscribePostHeader,
                            "MIME-Version: 1.0",
                            "Content-Type: text/plain; charset=utf-8",
                            "",
                        ).joinToString("\r\n")
                    val result = sendRawEmailMessage(fromAddress.id, rawRfc822.toByteArray())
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
            setupComplete = true
        }

    @Test
    fun listEmailMessagesForEmailAddressIdShouldReturnEmptyEmailMessageListResult() =
        runTest(timeout = kotlin.time.Duration.parse("2m")) {
            setupComplete shouldBe true
            val ownershipProof = sharedOwnershipProof()

            val emailAddress = provisionEmailAddress(emailClient, ownershipProof)
            emailAddress shouldNotBe null

            val input = ListEmailAddressesInput()
            when (val listEmailAddresses = emailClient.listEmailAddresses(input)) {
                is ListAPIResult.Success -> {
                    listEmailAddresses.result.items
                        .find { it.emailAddress == emailAddress.emailAddress } shouldNotBe null
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }

            when (
                val listEmailMessages =
                    waitForMessagesByAddress(
                        0,
                        ListEmailMessagesForEmailAddressIdInput(
                            emailAddress.id,
                        ),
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
    fun listEmailMessagesForEmailAddressShouldReturnEmailMessageListResultOnSuccess() =
        runTest {
            setupComplete shouldBe true
            when (
                val listEmailMessages =
                    waitForMessagesByAddress(
                        expectedOutboundMessageCount,
                        ListEmailMessagesForEmailAddressIdInput(
                            fromAddress.id,
                        ),
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.forEach {
                        it.from.firstOrNull()?.emailAddress shouldBe fromAddress.emailAddress
                        if (it.subject!!.startsWith(inNetworkSubjectPrefix)) {
                            it.to shouldBe
                                listOf(
                                    EmailMessage.EmailAddress(
                                        toAddress.emailAddress,
                                        toAddress.displayName,
                                    ),
                                )
                            it.encryptionStatus shouldBe EncryptionStatus.ENCRYPTED
                            it.unsubscribe shouldBe null
                        } else if (it.subject.startsWith(outNetworkSubjectPrefix)) {
                            it.to.firstOrNull { to -> to.emailAddress == successSimulatorAddress } shouldNotBe null
                            if (testSentEmailBucket != null) {
                                it.to.firstOrNull { to -> to.emailAddress == toAddress.emailAddress } shouldNotBe null
                            }
                            it.encryptionStatus shouldBe EncryptionStatus.UNENCRYPTED
                            it.unsubscribe shouldBe null
                        } else if (it.subject.startsWith(unsubscribableSubjectPrefix)) {
                            if (testSentEmailBucket != null) {
                                it.to.firstOrNull { to -> to.emailAddress == toAddress.emailAddress } shouldNotBe null
                            } else {
                                it.to.firstOrNull { to -> to.emailAddress == successSimulatorAddress } shouldNotBe null
                            }
                            it.encryptionStatus shouldBe EncryptionStatus.UNENCRYPTED
                            it.unsubscribe shouldNotBe null
                            it.unsubscribe!!.mailto shouldBe mailtoUnsubscribe
                            it.unsubscribe.oneClickUrl shouldBe oneClickUnsubscribe
                        }
                        it.direction shouldBe Direction.OUTBOUND
                        it.hasAttachments shouldBe false
                        it.size shouldBeGreaterThan 0.0
                    }
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesForEmailAddressIdShouldRespectLimit() =
        runTest(timeout = kotlin.time.Duration.parse("2m")) {
            setupComplete shouldBe true
            // Now read them all paginated
            var nextToken: String? = null
            var pageCount = 0
            do {
                val listEmailMessagesInput =
                    ListEmailMessagesForEmailAddressIdInput(
                        emailAddressId = fromAddress.id,
                        limit = 1,
                        nextToken = nextToken,
                    )

                when (val listEmailMessages = emailClient.listEmailMessagesForEmailAddressId(listEmailMessagesInput)) {
                    is ListAPIResult.Success -> {
                        listEmailMessages.result.items.size shouldBeLessThanOrEqual 1
                        nextToken = listEmailMessages.result.nextToken
                        pageCount++
                    }

                    else -> {
                        fail("Unable to list email messages for address")
                    }
                }
            } while (nextToken != null)
            pageCount shouldBe expectedOutboundMessageCount
        }

    @Test
    fun listEmailMessagesForEmailAddressIdShouldRespectSortDateRange() =
        runTest(timeout = kotlin.time.Duration.parse("2m")) {
            setupComplete shouldBe true
            val listEmailMessagesInput =
                ListEmailMessagesForEmailAddressIdInput(
                    emailAddressId = fromAddress.id,
                    dateRange =
                        EmailMessageDateRange(
                            sortDate =
                                DateRange(
                                    startDate = fromAddress.createdAt,
                                    endDate = Date(fromAddress.createdAt.time + 100000),
                                ),
                        ),
                )
            when (
                val listEmailMessages =
                    waitForMessagesByAddress(
                        expectedOutboundMessageCount,
                        listEmailMessagesInput,
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe messageCount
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
    fun listEmailMessagesForEmailAddressIdShouldRespectUpdatedAtDateRange() =
        runTest(timeout = kotlin.time.Duration.parse("2m")) {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailAddressIdInput(
                    emailAddressId = fromAddress.id,
                    dateRange =
                        EmailMessageDateRange(
                            updatedAt =
                                DateRange(
                                    startDate = fromAddress.createdAt,
                                    endDate = Date(fromAddress.createdAt.time + 100000),
                                ),
                        ),
                )
            when (
                val listEmailMessages =
                    waitForMessagesByAddress(
                        expectedOutboundMessageCount,
                        listEmailMessagesInput,
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe messageCount
                    listEmailMessages.result.nextToken shouldBe null
                    listEmailMessages.result.items.forEach {
                        it.emailAddressId shouldBe fromAddress.id
                    }
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesForEmailAddressIdShouldReturnEmptyListForOutOfDateRangeSortDate() =
        runTest {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailAddressIdInput(
                    emailAddressId = fromAddress.id,
                    dateRange =
                        EmailMessageDateRange(
                            sortDate =
                                DateRange(
                                    startDate = sharedSudo().createdAt,
                                    endDate = fromAddress.createdAt,
                                ),
                        ),
                )
            when (
                val listEmailMessages =
                    emailClient.listEmailMessagesForEmailAddressId(listEmailMessagesInput)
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
    fun listEmailMessagesForEmailAddressIdShouldReturnEmptyListForOutOfDateRangeUpdatedAtDate() =
        runTest {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailAddressIdInput(
                    emailAddressId = fromAddress.id,
                    dateRange =
                        EmailMessageDateRange(
                            updatedAt =
                                DateRange(
                                    startDate = sharedSudo().createdAt,
                                    endDate = fromAddress.createdAt,
                                ),
                        ),
                )
            when (
                val listEmailMessages =
                    emailClient.listEmailMessagesForEmailAddressId(listEmailMessagesInput)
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
    fun listEmailMessagesForEmailAddressIdShouldThrowForMultipleDateRangeSpecified() =
        runTest {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailAddressIdInput(
                    emailAddressId = fromAddress.id,
                    dateRange =
                        EmailMessageDateRange(
                            sortDate =
                                DateRange(
                                    startDate = fromAddress.createdAt,
                                    endDate = Date(fromAddress.createdAt.time + 100000),
                                ),
                            updatedAt =
                                DateRange(
                                    startDate = fromAddress.createdAt,
                                    endDate = Date(fromAddress.createdAt.time + 100000),
                                ),
                        ),
                )
            shouldThrow<SudoEmailClient.EmailMessageException.InvalidArgumentException> {
                emailClient.listEmailMessagesForEmailAddressId(listEmailMessagesInput)
            }
        }

    @Test
    fun listEmailMessagesForEmailAddressIdShouldThrowWhenInputStartDateGreaterThanEndDateForSortDateRange() =
        runTest {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailAddressIdInput(
                    emailAddressId = fromAddress.id,
                    dateRange =
                        EmailMessageDateRange(
                            sortDate =
                                DateRange(
                                    startDate = Date(fromAddress.createdAt.time + 100000),
                                    endDate = fromAddress.createdAt,
                                ),
                        ),
                )
            shouldThrow<SudoEmailClient.EmailMessageException.InvalidArgumentException> {
                emailClient.listEmailMessagesForEmailAddressId(listEmailMessagesInput)
            }
        }

    @Test
    fun listEmailMessagesForEmailAddressIdShouldThrowWhenInputStartDateGreaterThanEndDateForUpdatedAtDateRange() =
        runTest {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailAddressIdInput(
                    emailAddressId = fromAddress.id,
                    dateRange =
                        EmailMessageDateRange(
                            updatedAt =
                                DateRange(
                                    startDate = Date(fromAddress.createdAt.time + 100000),
                                    endDate = fromAddress.createdAt,
                                ),
                        ),
                )
            shouldThrow<SudoEmailClient.EmailMessageException.InvalidArgumentException> {
                emailClient.listEmailMessagesForEmailAddressId(listEmailMessagesInput)
            }
        }

    @Test
    fun listEmailMessagesForEmailAddressIdShouldReturnEmailMessageListAscending() =
        runTest(timeout = kotlin.time.Duration.parse("2m")) {
            setupComplete shouldBe true
            val listEmailMessagesInput =
                ListEmailMessagesForEmailAddressIdInput(
                    emailAddressId = fromAddress.id,
                    dateRange =
                        EmailMessageDateRange(
                            sortDate =
                                DateRange(
                                    startDate = fromAddress.createdAt,
                                    endDate = Date(fromAddress.createdAt.time + 100000),
                                ),
                        ),
                    sortOrder = SortOrder.ASC,
                )
            when (
                val listEmailMessages =
                    waitForMessagesByAddress(
                        expectedOutboundMessageCount,
                        listEmailMessagesInput,
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe messageCount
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
    fun listEmailMessagesForEmailAddressIdShouldReturnEmailMessageListDescending() =
        runTest(timeout = kotlin.time.Duration.parse("2m")) {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailAddressIdInput(
                    emailAddressId = fromAddress.id,
                    sortOrder = SortOrder.DESC,
                )
            when (
                val listEmailMessages =
                    waitForMessagesByAddress(
                        messageCount,
                        listEmailMessagesInput,
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe messageCount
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
    fun listEmailMessagesForEmailAddressIdShouldReturnEmptyListForNonExistingEmailAddress() =
        runTest {
            val listEmailMessagesInput =
                ListEmailMessagesForEmailAddressIdInput(
                    emailAddressId = "nonExistentId",
                )
            when (
                val listEmailMessages =
                    emailClient.listEmailMessagesForEmailAddressId(listEmailMessagesInput)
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
    fun listEmailMessagesForEmailAddressIdShouldReturnPartialResult() =
        runTest(timeout = kotlin.time.Duration.parse("2m")) {
            setupComplete shouldBe true

            val listEmailMessagesInput =
                ListEmailMessagesForEmailAddressIdInput(
                    emailAddressId = fromAddress.id,
                )

            waitForMessagesByAddress(expectedOutboundMessageCount, listEmailMessagesInput)

            val keyArchive = emailClient.exportKeys()
            try {
                // Reset client to cause key not found errors
                emailClient.reset()

                when (
                    val listEmailMessages =
                        emailClient.listEmailMessagesForEmailAddressId(listEmailMessagesInput)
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
                fail("Unexpected failure ${e.message}")
            } finally {
                emailClient.importKeys(keyArchive)
            }
        }

    @Test
    fun listEmailMessagesForEmailAddressIdShouldRespectIncludeDeletedMessagesFlag() =
        runTest(timeout = kotlin.time.Duration.parse("3m")) {
            setupComplete shouldBe true

            val messageId =
                sendEmailMessage(
                    client = emailClient,
                    fromAddress = fromAddress,
                    toAddresses = listOf(EmailMessage.EmailAddress(emailAddress = successSimulatorAddress)),
                    subject =
                        "listEmailMessagesForEmailAddressIdShouldRespectIncludeDeletedMessagesFlag" +
                            " ${UUID.randomUUID()}",
                ).id
            when (
                val listEmailMessages =
                    waitForMessagesByAddress(
                        expectedOutboundMessageCount + 1,
                        ListEmailMessagesForEmailAddressIdInput(
                            fromAddress.id,
                        ),
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items shouldHaveSize expectedOutboundMessageCount + 1
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }

            val deleteResult = emailClient.deleteEmailMessage(messageId)
            deleteResult shouldNotBe null

            // Without flag
            val inputWithoutFlag =
                ListEmailMessagesForEmailAddressIdInput(
                    emailAddressId = fromAddress.id,
                )
            when (
                val listEmailMessages = emailClient.listEmailMessagesForEmailAddressId(inputWithoutFlag)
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
                ListEmailMessagesForEmailAddressIdInput(
                    emailAddressId = fromAddress.id,
                    includeDeletedMessages = true,
                )
            when (
                val listEmailMessages = emailClient.listEmailMessagesForEmailAddressId(inputWithFlag)
            ) {
                is ListAPIResult.Success -> {
                    // Allowing for messages that were retried and deleted here
                    listEmailMessages.result.items.size shouldBeGreaterThanOrEqual expectedOutboundMessageCount
                    listEmailMessages.result.items
                        .first { it.id == messageId }
                        .state shouldBe State.DELETED
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }
}
