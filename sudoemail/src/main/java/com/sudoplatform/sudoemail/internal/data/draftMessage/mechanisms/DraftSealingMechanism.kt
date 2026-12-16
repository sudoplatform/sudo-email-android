/*
 * Copyright © 2026 Anonyome Labs, Inc. All rights reserved.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.sudoplatform.sudoemail.internal.data.draftMessage.mechanisms

import com.amazonaws.util.Base64
import com.sudoplatform.sudoemail.keys.ServiceKeyManager
import com.sudoplatform.sudokeymanager.KeyNotFoundException

/**
 * Sealing operations shared across the draft email message use cases: wrapping and unwrapping a
 * draft's per-draft symmetric key under a device symmetric key, and unsealing a draft body that
 * was sealed directly with a device symmetric key (i.e. a draft predating per-draft keys).
 *
 * Shared between `SaveDraftEmailMessageUseCase` (generating a new per-draft key, or reusing an
 * existing one when updating a draft), `GetDraftEmailMessageUseCase` (unwrapping a draft's
 * per-draft key, or unsealing a legacy draft's body, to read it), and
 * `ScheduleSendDraftMessageUseCase` (unwrapping a draft's per-draft key to send it when
 * scheduling, or unsealing a legacy draft's body to upgrade it to a per-draft key).
 */
internal object DraftSealingMechanism {
    /**
     * Wraps [perDraftKey] under the device symmetric key [keyId], returning the Base64-encoded
     * wrapped key for recording in S3 object metadata.
     */
    fun wrapPerDraftKey(
        serviceKeyManager: ServiceKeyManager,
        keyId: String,
        perDraftKey: ByteArray,
    ): String = Base64.encode(serviceKeyManager.encryptWithSymmetricKeyId(keyId, perDraftKey)).toString(Charsets.UTF_8)

    /**
     * Unwraps the per-draft key sealed as [wrappedKey] under the device symmetric key [keyId].
     *
     * @throws KeyNotFoundException if the device key [keyId] is not on this device.
     */
    fun unwrapPerDraftKey(
        serviceKeyManager: ServiceKeyManager,
        keyId: String,
        wrappedKey: String,
    ): ByteArray = decryptWithDeviceKey(serviceKeyManager, keyId, Base64.decode(wrappedKey))

    /**
     * Unwraps a draft's per-draft key sealed as [wrappedKey] under the device symmetric key
     * [keyId], then decrypts [sealedRfc822Data] (as downloaded from S3, i.e. still
     * Base64-encoded) with the unwrapped per-draft key.
     *
     * @throws KeyNotFoundException if the device key [keyId] is not on this device.
     */
    fun unsealBodyWithPerDraftKey(
        serviceKeyManager: ServiceKeyManager,
        keyId: String,
        wrappedKey: String,
        sealedRfc822Data: ByteArray,
    ): ByteArray {
        val perDraftKey = unwrapPerDraftKey(serviceKeyManager, keyId, wrappedKey)
        return serviceKeyManager.decryptWithSymmetricKey(perDraftKey, Base64.decode(sealedRfc822Data))
    }

    /**
     * Unseals [sealedRfc822Data] (as downloaded from S3, i.e. still Base64-encoded) with the
     * device symmetric key [keyId], for a legacy draft sealed directly with the device key
     * (one with no per-draft key).
     *
     * @throws KeyNotFoundException if the device key [keyId] is not on this device.
     */
    fun unsealLegacyBody(
        serviceKeyManager: ServiceKeyManager,
        keyId: String,
        sealedRfc822Data: ByteArray,
    ): ByteArray = decryptWithDeviceKey(serviceKeyManager, keyId, Base64.decode(sealedRfc822Data))

    private fun decryptWithDeviceKey(
        serviceKeyManager: ServiceKeyManager,
        keyId: String,
        data: ByteArray,
    ): ByteArray {
        if (serviceKeyManager.getSymmetricKeyData(keyId) == null) {
            throw KeyNotFoundException("Could not find symmetric key $keyId")
        }
        return serviceKeyManager.decryptWithSymmetricKeyId(keyId, data)
    }
}
