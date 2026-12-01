/*
 * Copyright © 2026 Anonyome Labs, Inc. All rights reserved.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.sudoplatform.sudoemail.internal.domain.entities.emailMessage

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
internal data class EmailMessageUnsubscribeHeadersEntity(
    val oneClickUrl: String? = null,
    val landingPageUrl: String? = null,
    val mailto: String? = null,
) : Parcelable
