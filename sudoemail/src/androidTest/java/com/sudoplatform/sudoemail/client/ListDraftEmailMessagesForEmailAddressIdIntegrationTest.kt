/*
 * Copyright © 2025 Anonyome Labs, Inc. All rights reserved.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.sudoplatform.sudoemail.client

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sudoplatform.sudoemail.BaseIntegrationTest
import com.sudoplatform.sudoemail.SudoEmailClient
import com.sudoplatform.sudoemail.client.ListDraftEmailMessagesForEmailAddressIdIntegrationTest.Companion.emailAddress2
import com.sudoplatform.sudoemail.internal.util.DefaultEmailMessageDataProcessor
import com.sudoplatform.sudoemail.types.DraftEmailMessageWithContent
import com.sudoplatform.sudoemail.types.EmailAddress
import com.sudoplatform.sudoemail.types.EmailAlias
import com.sudoplatform.sudoemail.types.inputs.CreateDraftEmailMessageInput
import com.sudoplatform.sudoemail.types.inputs.DeleteDraftEmailMessagesInput
import com.sudoplatform.sudoemail.types.inputs.ListDraftEmailMessagesForEmailAddressIdInput
import io.kotlintest.matchers.collections.shouldContain
import io.kotlintest.matchers.string.shouldContain
import io.kotlintest.shouldBe
import io.kotlintest.shouldNotBe
import io.kotlintest.shouldThrow
import kotlinx.coroutines.test.runTest
import org.junit.AfterClass
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration

/**
 * Test the operation of [SudoEmailClient.listDraftEmailMessagesForEmailAddressId].
 *
 * Creating drafts is slow against a live backend, so a small, fixed set of drafts - mixing
 * in-network, out-network, and (if enabled) alias-authored messages - is created once (on
 * the first test to run) and shared by every test in the class. Tests that need an email
 * address with no drafts use the shared, always-empty [emailAddress2].
 */
@RunWith(AndroidJUnit4::class)
class ListDraftEmailMessagesForEmailAddressIdIntegrationTest : BaseIntegrationTest() {
    companion object {
        private const val NUMBER_DRAFTS = 6

        // Shared fixtures, populated once by the first test's @Before.
        private var setupComplete = false
        private var aliasesEnabled = false
        private lateinit var emailAddress: EmailAddress
        private lateinit var emailAddress2: EmailAddress
        private var emailAlias: EmailAlias? = null
        private val draftData = mutableListOf<DraftEmailMessageWithContent>()

        // Captures the (instance-scoped) client so @AfterClass can clean up.
        private var cleanup: (suspend () -> Unit)? = null

        @AfterClass
        @JvmStatic
        fun cleanupSharedDrafts() =
            runTest {
                runCatching { cleanup?.invoke() }
                cleanup = null
                draftData.clear()
                emailAlias = null
                setupComplete = false
            }
    }

    @Before
    fun setup() =
        runTest(timeout = Duration.parse("5m")) {
            if (setupComplete) return@runTest

            val ownershipProof = sharedOwnershipProof()

            emailAddress = provisionEmailAddress(emailClient, ownershipProof)
            emailAddress2 = provisionEmailAddress(emailClient, ownershipProof)

            cleanup = {
                runCatching { emailClient.deprovisionEmailAddress(emailAddress.id) }
                runCatching { emailClient.deprovisionEmailAddress(emailAddress2.id) }
            }

            aliasesEnabled = emailClient.getConfigurationData().emailAliasesEnabled
            if (aliasesEnabled) {
                val aliasDomains = getAliasDomains(emailClient)
                val aliasLocalPart = generateSafeLocalPart("alias")
                val aliasAddress = "$aliasLocalPart@${aliasDomains.first()}"
                emailAlias = provisionEmailAlias(aliasAddress, emailAddress.emailAddress, ownershipProof)
            }

            for (i in 0 until NUMBER_DRAFTS) {
                val fromAddress =
                    if (aliasesEnabled && i % 3 == 0) {
                        emailAlias!!.aliasAddress
                    } else {
                        emailAddress.emailAddress
                    }
                // Even-indexed drafts are out-network (to the success simulator), odd-indexed
                // drafts are in-network (to emailAddress2).
                val toAddress = if (i % 2 == 0) successSimulatorAddress else emailAddress2.emailAddress
                val rfc822Data =
                    DefaultEmailMessageDataProcessor(context).encodeToInternetMessageData(
                        from = fromAddress,
                        to = listOf(toAddress),
                        subject = "Draft $i",
                    )
                val createDraftEmailMessageInput =
                    CreateDraftEmailMessageInput(
                        rfc822Data,
                        emailAddress.id,
                        if (aliasesEnabled && i % 3 == 0) emailAlias!!.id else null,
                    )
                val id = emailClient.createDraftEmailMessage(createDraftEmailMessageInput)
                val created =
                    emailClient
                        .listDraftEmailMessagesForEmailAddressId(
                            ListDraftEmailMessagesForEmailAddressIdInput(emailAddress.id, limit = NUMBER_DRAFTS),
                        ).items
                        .first { it.id == id }
                draftData.add(created)
            }

            setupComplete = true
        }

    @Test
    fun listDraftEmailMessagesForEmailAddressIdShouldThrowErrorIfSenderEmailAddressNotFound() =
        runTest {
            shouldThrow<SudoEmailClient.EmailAddressException.EmailAddressNotFoundException> {
                emailClient.listDraftEmailMessagesForEmailAddressId(ListDraftEmailMessagesForEmailAddressIdInput("bogusEmailId"))
            }
        }

    @Test
    fun listDraftEmailMessagesForEmailAddressIdShouldReturnEmptyListWhenDraftMessagesNotFound() =
        runTest {
            val result = emailClient.listDraftEmailMessagesForEmailAddressId(ListDraftEmailMessagesForEmailAddressIdInput(emailAddress2.id))

            result.items.size shouldBe 0
        }

    @Test
    fun listDraftEmailMessagesForEmailAddressIdShouldReturnListOfDraftOutAndInNetworkMessages() =
        runTest {
            val result =
                emailClient.listDraftEmailMessagesForEmailAddressId(
                    ListDraftEmailMessagesForEmailAddressIdInput(emailAddress.id, limit = NUMBER_DRAFTS),
                )

            result.items.size shouldBe NUMBER_DRAFTS

            result.items.forEach { item ->
                item.emailAddressId shouldBe emailAddress.id
                val match = draftData.find { it.id == item.id }
                match shouldNotBe null

                val parsedMessage = DefaultEmailMessageDataProcessor(context).parseInternetMessageData(item.rfc822Data)
                parsedMessage.subject shouldContain "Draft"
                if (match?.emailAliasId != null) {
                    parsedMessage.from shouldContain emailAlias!!.aliasAddress
                } else {
                    parsedMessage.from shouldContain emailAddress.emailAddress
                }
                if (parsedMessage.to.any { it == successSimulatorAddress }) {
                    parsedMessage.to shouldContain successSimulatorAddress
                } else {
                    parsedMessage.to shouldContain emailAddress2.emailAddress
                }
            }
        }

    @Test
    fun listDraftEmailMessagesForEmailAddressIdShouldReturnEmailAliasIdInDraftMessageMetadata() =
        runTest {
            val config = emailClient.getConfigurationData()
            Assume.assumeTrue("Test skipped due to masks not being enabled", config.emailAliasesEnabled)
            val alias = emailAlias!!

            val result =
                emailClient.listDraftEmailMessagesForEmailAddressId(
                    ListDraftEmailMessagesForEmailAddressIdInput(emailAddress.id, limit = NUMBER_DRAFTS),
                )

            val aliasedDrafts = result.items.filter { it.emailAliasId == alias.id }
            aliasedDrafts.size shouldBe draftData.count { it.emailAliasId == alias.id }
            aliasedDrafts.forEach { draftEmailMessage ->
                draftEmailMessage.emailAddressId shouldBe emailAddress.id
            }
        }

    @Test
    fun listDraftEmailMessagesForEmailAddressIdShouldRespectLimit() =
        runTest {
            val result =
                emailClient.listDraftEmailMessagesForEmailAddressId(
                    ListDraftEmailMessagesForEmailAddressIdInput(
                        emailAddressId = emailAddress.id,
                        limit = 2,
                    ),
                )

            result.items.size shouldBe 2
            result.nextToken shouldNotBe null
        }

    @Test
    fun listDraftEmailMessagesForEmailAddressIdShouldReturnNextToken() =
        runTest {
            // First page
            val firstResult =
                emailClient.listDraftEmailMessagesForEmailAddressId(
                    ListDraftEmailMessagesForEmailAddressIdInput(
                        emailAddressId = emailAddress.id,
                        limit = 3,
                    ),
                )

            firstResult.items.size shouldBe 3
            firstResult.nextToken shouldNotBe null

            // Second page using nextToken
            val secondResult =
                emailClient.listDraftEmailMessagesForEmailAddressId(
                    ListDraftEmailMessagesForEmailAddressIdInput(
                        emailAddressId = emailAddress.id,
                        limit = 3,
                        nextToken = firstResult.nextToken,
                    ),
                )

            secondResult.items.size shouldBe (NUMBER_DRAFTS - 3)

            // Verify items are different between pages
            val firstIds = firstResult.items.map { it.id }.toSet()
            val secondIds = secondResult.items.map { it.id }.toSet()
            firstIds.intersect(secondIds).size shouldBe 0
        }

    @Test
    fun listDraftEmailMessagesForEmailAddressIdShouldReturnAllItemsAcrossPages() =
        runTest {
            // Collect all items using pagination
            val allItems = mutableListOf<String>()
            var nextToken: String? = null
            val pageSize = 2

            do {
                val result =
                    emailClient.listDraftEmailMessagesForEmailAddressId(
                        ListDraftEmailMessagesForEmailAddressIdInput(
                            emailAddressId = emailAddress.id,
                            limit = pageSize,
                            nextToken = nextToken,
                        ),
                    )
                allItems.addAll(result.items.map { it.id })
                nextToken = result.nextToken
            } while (nextToken != null)

            allItems.size shouldBe NUMBER_DRAFTS
            allItems.toSet().size shouldBe NUMBER_DRAFTS // All unique
        }

    @Test
    fun listDraftEmailMessagesForEmailAddressIdShouldReturnNullNextTokenOnLastPage() =
        runTest {
            // Request with limit larger than total items
            val result =
                emailClient.listDraftEmailMessagesForEmailAddressId(
                    ListDraftEmailMessagesForEmailAddressIdInput(
                        emailAddressId = emailAddress.id,
                        limit = NUMBER_DRAFTS + 10,
                    ),
                )

            result.items.size shouldBe NUMBER_DRAFTS
            result.nextToken shouldBe null
        }

    @Test
    fun listDraftEmailMessagesForEmailAddressIdShouldUpdateWhenNewDraftIsAdded() =
        runTest {
            val rfc822Data =
                DefaultEmailMessageDataProcessor(context).encodeToInternetMessageData(
                    from = emailAddress.emailAddress,
                    to = listOf(successSimulatorAddress),
                    subject = "Extra Draft",
                )
            val createDraftEmailMessageInput = CreateDraftEmailMessageInput(rfc822Data, emailAddress.id)
            val newId = emailClient.createDraftEmailMessage(createDraftEmailMessageInput)

            try {
                val result =
                    emailClient.listDraftEmailMessagesForEmailAddressId(
                        ListDraftEmailMessagesForEmailAddressIdInput(emailAddress.id, limit = NUMBER_DRAFTS + 1),
                    )

                result.items.size shouldBe NUMBER_DRAFTS + 1
                result.items.any { it.id == newId } shouldBe true
            } finally {
                // Clean up so this test doesn't permanently grow the shared fixture.
                emailClient.deleteDraftEmailMessages(
                    DeleteDraftEmailMessagesInput(listOf(newId), emailAddress.id),
                )
            }
        }
}
