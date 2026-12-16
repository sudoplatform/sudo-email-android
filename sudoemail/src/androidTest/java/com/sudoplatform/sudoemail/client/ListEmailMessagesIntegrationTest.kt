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
import com.sudoplatform.sudoemail.types.inputs.ListEmailMessagesInput
import com.sudoplatform.sudouser.SudoPlatformSignInCallback
import io.kotlintest.fail
import io.kotlintest.matchers.beInstanceOf
import io.kotlintest.matchers.collections.shouldHaveSize
import io.kotlintest.matchers.doubles.shouldBeGreaterThan
import io.kotlintest.matchers.numerics.shouldBeGreaterThan
import io.kotlintest.matchers.numerics.shouldBeLessThan
import io.kotlintest.matchers.numerics.shouldBeLessThanOrEqual
import io.kotlintest.should
import io.kotlintest.shouldBe
import io.kotlintest.shouldNotBe
import io.kotlintest.shouldThrow
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Date
import java.util.UUID
import kotlin.time.Duration

/**
 * Test the operation of [SudoEmailClient.listEmailMessages].
 */
@RunWith(AndroidJUnit4::class)
class ListEmailMessagesIntegrationTest : BaseIntegrationTest() {
    companion object {
        private var setupComplete = false
        private lateinit var emailAddress: EmailAddress
    }

    private val messageCount = 3
    private val inNetworkSubjectPrefix = "listEmailMessages In-network"
    private val outNetworkSubjectPrefix = "listEmailMessages Out-network"
    private val unsubscribableSubjectPrefix = "listEmailMessages Unsubscribable"
    private val expectedInboundCount = if (testSentEmailBucket != null) 3 else 1
    private val expectedOutboundMessageCount = messageCount
    private val expectedTotalMessageCount = expectedInboundCount + expectedOutboundMessageCount

    @Before
    fun setup() =
        runTest {
            if (setupComplete) return@runTest
            val ownershipProof = sharedOwnershipProof()

            emailAddress = provisionEmailAddress(emailClient, ownershipProof, alias = "Ted Bear")
            for (i in 0 until messageCount) {
                if (i % 3 == 0) { // In-network (E2EE) message: always results in 2 messages (1 in, 1 out)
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
                } else if (i % 3 == 1) { // Out-network (non-E2EE) message: 2 messages with S3 Send; 1 otherwise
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
                } else { // Out-network with Unsubscribe: 2 messages with S3 Send; 1 otherwise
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
            setupComplete = true
        }

    @Test
    fun listEmailMessagesShouldReturnEmailMessageListResultOnSuccess() =
        runTest {
            setupComplete shouldBe true
            when (
                val listEmailMessages =
                    waitForMessages(expectedTotalMessageCount) {
                        it.emailAddressId ==
                            emailAddress.id
                    }
            ) {
                is ListAPIResult.Success -> {
                    val outbound = mutableListOf<EmailMessage>()
                    val inbound = mutableListOf<EmailMessage>()
                    listEmailMessages.result.items.forEach {
                        if (it.direction == Direction.OUTBOUND) outbound.add(it) else inbound.add(it)
                    }
                    outbound.size shouldBe expectedOutboundMessageCount
                    inbound.size shouldBe expectedInboundCount

                    outbound.forEach {
                        it.from.firstOrNull()?.emailAddress shouldBe emailAddress.emailAddress
                        if (it.subject!!.startsWith(inNetworkSubjectPrefix)) {
                            it.to shouldBe
                                listOf(
                                    EmailMessage.EmailAddress(
                                        emailAddress.emailAddress,
                                        emailAddress.displayName,
                                    ),
                                )
                            it.encryptionStatus shouldBe EncryptionStatus.ENCRYPTED
                            it.unsubscribe shouldBe null
                        } else if (it.subject.startsWith(outNetworkSubjectPrefix)) {
                            it.to.firstOrNull { to -> to.emailAddress == successSimulatorAddress } shouldNotBe null
                            if (testSentEmailBucket != null) {
                                it.to.firstOrNull { to -> to.emailAddress == emailAddress.emailAddress } shouldNotBe null
                            }
                            it.encryptionStatus shouldBe EncryptionStatus.UNENCRYPTED
                            it.unsubscribe shouldBe null
                        } else if (it.subject.startsWith(unsubscribableSubjectPrefix)) {
                            if (testSentEmailBucket != null) {
                                it.to.firstOrNull { to -> to.emailAddress == emailAddress.emailAddress } shouldNotBe null
                            } else {
                                it.to.firstOrNull { to -> to.emailAddress == successSimulatorAddress } shouldNotBe null
                            }
                            it.encryptionStatus shouldBe EncryptionStatus.UNENCRYPTED
                            it.unsubscribe shouldNotBe null
                            it.unsubscribe!!.mailto shouldBe mailtoUnsubscribe
                            it.unsubscribe.oneClickUrl shouldBe oneClickUnsubscribe
                        }
                        it.hasAttachments shouldBe false
                        it.size shouldBeGreaterThan 0.0
                    }

                    inbound.forEach {
                        it.from.firstOrNull()?.emailAddress shouldBe emailAddress.emailAddress
                        if (it.subject!!.startsWith(inNetworkSubjectPrefix)) {
                            it.to shouldBe
                                listOf(
                                    EmailMessage.EmailAddress(
                                        emailAddress.emailAddress,
                                        emailAddress.displayName,
                                    ),
                                )
                            it.encryptionStatus shouldBe EncryptionStatus.ENCRYPTED
                            it.unsubscribe shouldBe null
                        } else if (it.subject.startsWith(outNetworkSubjectPrefix)) {
                            it.to.firstOrNull { to -> to.emailAddress == successSimulatorAddress } shouldNotBe null
                            if (testSentEmailBucket != null) {
                                it.to.firstOrNull { to -> to.emailAddress == emailAddress.emailAddress } shouldNotBe null
                            }
                            it.encryptionStatus shouldBe EncryptionStatus.UNENCRYPTED
                            it.unsubscribe shouldBe null
                        } else if (it.subject.startsWith(unsubscribableSubjectPrefix)) {
                            if (testSentEmailBucket != null) {
                                it.to.firstOrNull { to -> to.emailAddress == emailAddress.emailAddress } shouldNotBe null
                            } else {
                                it.to.firstOrNull { to -> to.emailAddress == successSimulatorAddress } shouldNotBe null
                            }
                            it.encryptionStatus shouldBe EncryptionStatus.UNENCRYPTED
                            it.unsubscribe shouldNotBe null
                            it.unsubscribe!!.mailto shouldBe mailtoUnsubscribe
                            it.unsubscribe.oneClickUrl shouldBe oneClickUnsubscribe
                        }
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
    fun listEmailMessagesShouldRespectLimit() =
        runTest(timeout = Duration.parse("2m")) {
            setupComplete shouldBe true
            var nextToken: String? = null
            do {
                val listEmailMessages =
                    emailClient.listEmailMessages(
                        ListEmailMessagesInput(
                            limit = 1,
                            nextToken = nextToken,
                        ),
                    )
                when (listEmailMessages) {
                    is ListAPIResult.Success -> {
                        listEmailMessages.result.items.size shouldBeLessThanOrEqual 1
                    }
                    else -> {
                        fail("Unexpected ListAPIResult")
                    }
                }
                nextToken = listEmailMessages.result.nextToken
            } while (nextToken != null)
        }

    @Test
    fun listEmailMessagesShouldRespectSortDateRange() =
        runTest(timeout = Duration.parse("2m")) {
            setupComplete shouldBe true
            val listEmailMessagesInput =
                ListEmailMessagesInput(
                    dateRange =
                        EmailMessageDateRange(
                            sortDate =
                                DateRange(
                                    startDate = emailAddress.createdAt,
                                    endDate = Date(emailAddress.createdAt.time + 100000),
                                ),
                        ),
                )

            when (val listEmailMessages = waitForMessages(expectedTotalMessageCount, listEmailMessagesInput)) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe expectedTotalMessageCount
                    listEmailMessages.result.items.forEachIndexed { index, element ->
                        if (index < listEmailMessages.result.items.size - 1) {
                            element.sortDate.time shouldBeGreaterThan
                                listEmailMessages.result.items[index + 1]
                                    .sortDate.time
                        }
                    }
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesShouldRespectCreatedAtDateRange() =
        runTest(timeout = Duration.parse("2m")) {
            setupComplete shouldBe true
            val listEmailMessagesInput =
                ListEmailMessagesInput(
                    dateRange =
                        EmailMessageDateRange(
                            updatedAt =
                                DateRange(
                                    startDate = emailAddress.createdAt,
                                    endDate = Date(emailAddress.createdAt.time + 100000),
                                ),
                        ),
                )

            when (val listEmailMessages = waitForMessages(expectedTotalMessageCount, listEmailMessagesInput)) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe expectedTotalMessageCount
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesShouldReturnEmptyListForOutOfDateRangeSortDate() =
        runTest(timeout = Duration.parse("2m")) {
            setupComplete shouldBe true
            val listEmailMessagesInput =
                ListEmailMessagesInput(
                    dateRange =
                        EmailMessageDateRange(
                            sortDate =
                                DateRange(
                                    startDate = sharedSudo().createdAt,
                                    endDate = emailAddress.createdAt,
                                ),
                        ),
                )
            when (val listEmailMessages = emailClient.listEmailMessages(listEmailMessagesInput)) {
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
    fun listEmailMessagesShouldReturnEmptyListForOutOfDateRangeCreatedAtDate() =
        runTest(timeout = Duration.parse("2m")) {
            setupComplete shouldBe true
            val listEmailMessagesInput =
                ListEmailMessagesInput(
                    dateRange =
                        EmailMessageDateRange(
                            updatedAt =
                                DateRange(
                                    startDate = sharedSudo().createdAt,
                                    endDate = emailAddress.createdAt,
                                ),
                        ),
                )
            when (val listEmailMessages = emailClient.listEmailMessages(listEmailMessagesInput)) {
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
    fun listEmailMessagesShouldThrowForMultipleDateRangeSpecified() =
        runTest(timeout = Duration.parse("2m")) {
            setupComplete shouldBe true
            val listEmailMessagesInput =
                ListEmailMessagesInput(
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
                emailClient.listEmailMessages(listEmailMessagesInput)
            }
        }

    @Test
    fun listEmailMessagesShouldReturnWhenNeitherDateRangeSpecified() =
        runTest(timeout = Duration.parse("2m")) {
            setupComplete shouldBe true
            val listEmailMessagesInput =
                ListEmailMessagesInput(
                    dateRange =
                        EmailMessageDateRange(
                            sortDate = null,
                            updatedAt = null,
                        ),
                )
            when (val listEmailMessages = waitForMessages(expectedTotalMessageCount, listEmailMessagesInput)) {
                is ListAPIResult.Success -> {
                    val outbound =
                        listEmailMessages.result.items.filter {
                            it.direction == Direction.OUTBOUND
                        }
                    val inbound =
                        listEmailMessages.result.items.filter {
                            it.direction == Direction.INBOUND
                        }
                    outbound.size shouldBe expectedOutboundMessageCount
                    with(outbound[0]) {
                        from.firstOrNull()?.emailAddress shouldBe emailAddress.emailAddress
                        hasAttachments shouldBe false
                        size shouldBeGreaterThan 0.0
                    }
                    inbound.size shouldBe expectedInboundCount
                    with(inbound[0]) {
                        from.firstOrNull()?.emailAddress shouldBe emailAddress.emailAddress
                        hasAttachments shouldBe false
                        size shouldBeGreaterThan 0.0
                    }
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesShouldThrowWhenInputStartDateGreaterThanEndDateForSortDateRange() =
        runTest(timeout = Duration.parse("2m")) {
            setupComplete shouldBe true
            val listEmailMessagesInput =
                ListEmailMessagesInput(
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
                emailClient.listEmailMessages(listEmailMessagesInput)
            }
        }

    @Test
    fun listEmailMessagesShouldThrowWhenInputStartDateGreaterThanEndDateForUpdatedAtDateRange() =
        runTest(timeout = Duration.parse("2m")) {
            setupComplete shouldBe true
            val listEmailMessagesInput =
                ListEmailMessagesInput(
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
                emailClient.listEmailMessages(listEmailMessagesInput)
            }
        }

    @Test
    fun listEmailMessagesShouldReturnEmailMessageListAscending() =
        runTest(timeout = Duration.parse("2m")) {
            setupComplete shouldBe true
            val listEmailMessagesInput =
                ListEmailMessagesInput(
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

            when (val listEmailMessages = waitForMessages(expectedTotalMessageCount, listEmailMessagesInput)) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe expectedTotalMessageCount
                    listEmailMessages.result.items.forEachIndexed { index, element ->
                        if (index < listEmailMessages.result.items.size - 1) {
                            element.sortDate.time shouldBeLessThan
                                listEmailMessages.result.items[index + 1]
                                    .sortDate.time
                        }
                    }
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesShouldReturnEmailMessageListDescending() =
        runTest(timeout = Duration.parse("2m")) {
            setupComplete shouldBe true
            val listEmailMessagesInput =
                ListEmailMessagesInput(
                    sortOrder = SortOrder.DESC,
                )

            when (val listEmailMessages = waitForMessages(expectedTotalMessageCount, listEmailMessagesInput)) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe expectedTotalMessageCount
                    listEmailMessages.result.items.forEachIndexed { index, element ->
                        if (index < listEmailMessages.result.items.size - 1) {
                            element.sortDate.time shouldBeGreaterThan
                                listEmailMessages.result.items[index + 1]
                                    .sortDate.time
                        }
                    }
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesShouldReturnPartialResult() =
        runTest(timeout = Duration.parse("2m")) {
            setupComplete shouldBe true

            val keyExport = emailClient.exportKeys()
            try {
                // Reset client to cause key not found errors
                emailClient.reset()

                val listEmailMessagesInput = ListEmailMessagesInput()

                when (val listEmailMessages = emailClient.listEmailMessages(listEmailMessagesInput)) {
                    is ListAPIResult.Partial -> {
                        listEmailMessages.result.items.size shouldBe 0
                        listEmailMessages.result.failed.size shouldBe expectedTotalMessageCount
                        listEmailMessages.result.failed.forEach {
                            it.cause should beInstanceOf<DeviceKeyManager.DeviceKeyManagerException.DecryptionException>()
                        }
                    }

                    else -> {
                        emailClient.importKeys(keyExport)
                        fail("Unexpected ListAPIResult")
                    }
                }
            } catch (e: Exception) {
                fail("Unexpected error ${e.message}")
            } finally {
                emailClient.importKeys(keyExport)
            }
        }

    @Test
    fun listEmailMessagesShouldRespectIncludeDeletedMessagesFlag() =
        runTest(timeout = Duration.parse("2m")) {
            setupComplete shouldBe true

            var messageId = ""
            val result =
                sendEmailMessage(
                    emailClient,
                    emailAddress,
                    toAddresses =
                        listOf(
                            EmailMessage.EmailAddress(successSimulatorAddress),
                        ),
                )
            result.id.isBlank() shouldBe false
            messageId = result.id

            when (
                val listEmailMessages =
                    waitForMessages(
                        expectedTotalMessageCount + 1,
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items shouldHaveSize expectedTotalMessageCount + 1
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }

            val deleteResult = emailClient.deleteEmailMessage(messageId)
            deleteResult shouldNotBe null

            // Without flag
            val inputWithoutFlag = ListEmailMessagesInput()
            when (
                val listEmailMessages =
                    waitForMessages(
                        expectedTotalMessageCount,
                        inputWithoutFlag,
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items shouldHaveSize expectedTotalMessageCount
                    listEmailMessages.result.items.find { it.id == messageId } shouldBe null
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }

            // With flag
            val inputWithFlag =
                ListEmailMessagesInput(
                    includeDeletedMessages = true,
                )
            when (
                val listEmailMessages =
                    waitForMessages(
                        expectedTotalMessageCount + 1,
                        inputWithFlag,
                    )
            ) {
                is ListAPIResult.Success -> {
                    listEmailMessages.result.items.size shouldBe expectedTotalMessageCount + 1
                    listEmailMessages.result.items
                        .first { it.id == messageId }
                        .state shouldBe State.DELETED
                }

                else -> {
                    fail("Unexpected ListAPIResult")
                }
            }
        }

    @Test
    fun listEmailMessagesShouldSucceedAndNotInvokeCallbackWhenSignedIn() =
        runTest {
            setupComplete shouldBe true
            var callbackInvoked = false

            // Set a callback - user is already signed in so it should not be invoked
            emailClient.setSignInCallback(
                object : SudoPlatformSignInCallback {
                    override suspend fun signIn() {
                        callbackInvoked = true
                    }
                },
            )

            try {
                when (val result = waitForMessages(expectedTotalMessageCount)) {
                    is ListAPIResult.Success -> {
                        result.result.items.size shouldBe expectedTotalMessageCount
                    }
                    else -> {
                        fail("Unexpected ListAPIResult")
                    }
                }

                // Callback should NOT have been invoked since the user is signed in
                callbackInvoked shouldBe false
            } finally {
                emailClient.setSignInCallback(null)
            }
        }

    @Test
    fun listEmailMessagesShouldInvokeCallbackWhenNotSignedIn() =
        runTest {
            setupComplete shouldBe true
            var callbackInvoked = false
            // Wait for a message to be present before testing the callback path
            waitForMessages(expectedTotalMessageCount)

            // Sign out to trigger not-signed-in state
            userClient.signOut()

            delay(kotlin.time.Duration.parse("2s"))

            emailClient.setSignInCallback(
                object : SudoPlatformSignInCallback {
                    override suspend fun signIn() {
                        callbackInvoked = true
                        // Re-sign in so the operation can proceed
                        userClient.signInWithKey()
                    }
                },
            )

            try {
                when (
                    val result = emailClient.listEmailMessages(ListEmailMessagesInput())
                ) {
                    is ListAPIResult.Success -> {
                        result.result.items shouldNotBe null
                    }

                    is ListAPIResult.Partial -> {
                        result.result.items shouldNotBe null
                    }
                }

                // Callback should have been invoked since the user was not signed in
                callbackInvoked shouldBe true
            } catch (e: Exception) {
                userClient.signInWithKey()
                fail("Unexpected exception: ${e.message}")
            } finally {
                emailClient.setSignInCallback(null)
            }
        }
}
