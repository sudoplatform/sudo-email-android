/*
 * Copyright © 2025 Anonyome Labs, Inc. All rights reserved.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.sudoplatform.sudoemail.client

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sudoplatform.sudoemail.BaseIntegrationTest
import com.sudoplatform.sudoemail.SudoEmailClient
import com.sudoplatform.sudoemail.client.ListDraftEmailMessageMetadataForEmailAddressIdIntegrationTest.Companion.emailAddress2
import com.sudoplatform.sudoemail.internal.util.DefaultEmailMessageDataProcessor
import com.sudoplatform.sudoemail.types.DraftEmailMessageMetadata
import com.sudoplatform.sudoemail.types.EmailAddress
import com.sudoplatform.sudoemail.types.EmailAlias
import com.sudoplatform.sudoemail.types.inputs.CreateDraftEmailMessageInput
import com.sudoplatform.sudoemail.types.inputs.DeleteDraftEmailMessagesInput
import com.sudoplatform.sudoemail.types.inputs.ListDraftEmailMessageMetadataForEmailAddressIdInput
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
 * Test the operation of [SudoEmailClient.listDraftEmailMessageMetadataForEmailAddressId].
 *
 * Creating drafts is slow against a live backend, so a small, fixed set of drafts is
 * created once (on the first test to run) and shared by every test in the class. Tests
 * that need an email address with no drafts use the shared, always-empty [emailAddress2].
 */
@RunWith(AndroidJUnit4::class)
class ListDraftEmailMessageMetadataForEmailAddressIdIntegrationTest : BaseIntegrationTest() {
    companion object {
        private const val NUMBER_DRAFTS = 6

        // Shared fixtures, populated once by the first test's @Before.
        private var setupComplete = false
        private lateinit var emailAddress: EmailAddress
        private lateinit var emailAddress2: EmailAddress
        private var emailAlias: EmailAlias? = null
        private val draftData = mutableListOf<DraftEmailMessageMetadata>()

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

            val aliasesEnabled = emailClient.getConfigurationData().emailAliasesEnabled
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
                val rfc822Data =
                    DefaultEmailMessageDataProcessor(context).encodeToInternetMessageData(
                        from = fromAddress,
                        to = listOf(emailAddress.emailAddress),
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
                        .listDraftEmailMessageMetadataForEmailAddressId(
                            ListDraftEmailMessageMetadataForEmailAddressIdInput(emailAddress.id, limit = NUMBER_DRAFTS),
                        ).items
                        .first { it.id == id }
                draftData.add(created)
            }

            setupComplete = true
        }

    @Test
    fun listDraftEmailMessageMetadataForEmailAddressIdShouldThrowErrorIfSenderEmailAddressNotFound() =
        runTest {
            shouldThrow<SudoEmailClient.EmailAddressException.EmailAddressNotFoundException> {
                emailClient.listDraftEmailMessageMetadataForEmailAddressId(
                    ListDraftEmailMessageMetadataForEmailAddressIdInput("bogusEmailId"),
                )
            }
        }

    @Test
    fun listDraftEmailMessageMetadataForEmailAddressIdShouldReturnEmptyListIfNoDrafts() =
        runTest {
            val result =
                emailClient.listDraftEmailMessageMetadataForEmailAddressId(
                    ListDraftEmailMessageMetadataForEmailAddressIdInput(emailAddress2.id),
                )

            result.items.size shouldBe 0
        }

    @Test
    fun listDraftEmailMessageMetadataForEmailAddressIdShouldReturnListOfDraftMessageMetadata() =
        runTest {
            val result =
                emailClient.listDraftEmailMessageMetadataForEmailAddressId(
                    ListDraftEmailMessageMetadataForEmailAddressIdInput(emailAddress.id, limit = NUMBER_DRAFTS),
                )

            result.items.size shouldBe NUMBER_DRAFTS
            result.items.forEach { draftEmailMessageMetadata ->
                val match = draftData.find { it.id == draftEmailMessageMetadata.id }
                match shouldNotBe null
                match!!.emailAddressId shouldBe draftEmailMessageMetadata.emailAddressId
                match.updatedAt shouldBe draftEmailMessageMetadata.updatedAt
                match.emailAliasId shouldBe draftEmailMessageMetadata.emailAliasId
            }
        }

    @Test
    fun listDraftEmailMessageMetadataForEmailAddressIdShouldReturnEmailAliasIdInMetadata() =
        runTest {
            val config = emailClient.getConfigurationData()
            Assume.assumeTrue("Test skipped due to masks not being enabled", config.emailAliasesEnabled)
            val alias = emailAlias!!

            val result =
                emailClient.listDraftEmailMessageMetadataForEmailAddressId(
                    ListDraftEmailMessageMetadataForEmailAddressIdInput(emailAddress.id, limit = NUMBER_DRAFTS),
                )

            val aliasedDrafts = result.items.filter { it.emailAliasId == alias.id }
            aliasedDrafts.size shouldBe draftData.count { it.emailAliasId == alias.id }
            aliasedDrafts.forEach { draftEmailMessageMetadata ->
                draftEmailMessageMetadata.emailAddressId shouldBe emailAddress.id
            }
        }

    @Test
    fun listDraftEmailMessageMetadataForEmailAddressIdShouldReturnListOfDraftMessageMetadataAndHitsDefaultLimitAndSpecificLimit() =
        runTest {
            // Default limit (10) is >= NUMBER_DRAFTS, so it should return everything
            var result =
                emailClient.listDraftEmailMessageMetadataForEmailAddressId(
                    ListDraftEmailMessageMetadataForEmailAddressIdInput(emailAddress.id),
                )

            result.items.size shouldBe NUMBER_DRAFTS

            result =
                emailClient.listDraftEmailMessageMetadataForEmailAddressId(
                    ListDraftEmailMessageMetadataForEmailAddressIdInput(emailAddress.id, limit = 2),
                )

            result.items.size shouldBe 2
        }

    @Test
    fun listDraftEmailMessageMetadataForEmailAddressIdShouldReturnListOfDraftMessageMetadataWithinLimitShouldBePaged() =
        runTest {
            var result =
                emailClient.listDraftEmailMessageMetadataForEmailAddressId(
                    ListDraftEmailMessageMetadataForEmailAddressIdInput(emailAddress.id, limit = 4),
                )
            result.items.size shouldBe 4
            val firstPageIds = result.items.map { it.id }.toSet()

            result =
                emailClient.listDraftEmailMessageMetadataForEmailAddressId(
                    ListDraftEmailMessageMetadataForEmailAddressIdInput(emailAddress.id, limit = 4, nextToken = result.nextToken),
                )
            result.items.size shouldBe (NUMBER_DRAFTS - 4)
            val secondPageIds = result.items.map { it.id }.toSet()

            // Verify no items appear in both pages
            val intersection = firstPageIds.intersect(secondPageIds)
            intersection.size shouldBe 0

            // Verify all IDs from both pages are among the created drafts
            val allPageIds = firstPageIds + secondPageIds
            val createdDraftIds = draftData.map { it.id }.toSet()
            allPageIds.forEach { pageId ->
                createdDraftIds.contains(pageId) shouldBe true
            }

            // Verify we got all the created drafts
            allPageIds.size shouldBe createdDraftIds.size
        }

    @Test
    fun listDraftEmailMessageMetadataForEmailAddressIdShouldUpdateWhenNewDraftIsAdded() =
        runTest {
            val result =
                emailClient.listDraftEmailMessageMetadataForEmailAddressId(
                    ListDraftEmailMessageMetadataForEmailAddressIdInput(emailAddress.id, limit = NUMBER_DRAFTS),
                )

            result.items.size shouldBe NUMBER_DRAFTS

            val rfc822Data =
                DefaultEmailMessageDataProcessor(context).encodeToInternetMessageData(
                    from = emailAddress.emailAddress,
                    to = listOf(emailAddress.emailAddress),
                    subject = "New Draft",
                )
            val createDraftEmailMessageInput = CreateDraftEmailMessageInput(rfc822Data, emailAddress.id)
            val newId = emailClient.createDraftEmailMessage(createDraftEmailMessageInput)

            try {
                val finalResult =
                    emailClient.listDraftEmailMessageMetadataForEmailAddressId(
                        ListDraftEmailMessageMetadataForEmailAddressIdInput(emailAddress.id, limit = NUMBER_DRAFTS + 1),
                    )

                finalResult.items.size shouldBe NUMBER_DRAFTS + 1
                finalResult.items.any { it.id == newId } shouldBe true
            } finally {
                // Clean up so this test doesn't permanently grow the shared fixture.
                emailClient.deleteDraftEmailMessages(
                    DeleteDraftEmailMessagesInput(listOf(newId), emailAddress.id),
                )
            }
        }

    @Test
    fun listDraftEmailMessageMetadataForEmailAddressIdShouldNotListMessagesFromOtherAccounts() =
        runTest {
            val result =
                emailClient.listDraftEmailMessageMetadataForEmailAddressId(
                    ListDraftEmailMessageMetadataForEmailAddressIdInput(emailAddress2.id),
                )

            // emailAddress2 never has drafts created against it; the shared fixture's
            // drafts all live on emailAddress.
            result.items.size shouldBe 0
        }
}
