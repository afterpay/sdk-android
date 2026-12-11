/*
 * Copyright (C) 2026 Afterpay
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.afterpay.android.internal

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.Locale

internal object CheckoutNavigationPolicy {

  private const val SCHEME_CASH_APP = "cashme"
  private val CASH_APP_WEB_HOSTS = setOf("cash.app", "cashstaging.app")

  private val WEB_VIEW_SCHEMES = setOf(
    "http",
    "https",
    "about",
    "data",
    "blob",
    "javascript",
  )

  /**
   * Schemes that are neither loaded nor handed to Android. `file` and `content` could expose local
   * data. `intent` links can carry launch flags, a target package, and extras, which web content
   * must not control, and checkout doesn't use them.
   */
  private val BLOCKED_EXTERNAL_SCHEMES = setOf("file", "content", "intent")

  fun isExternalScheme(uri: Uri): Boolean {
    val scheme = uri.scheme?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return false
    return scheme !in WEB_VIEW_SCHEMES
  }

  fun openExternalUri(
    context: Context,
    uri: Uri,
    onFallbackUrl: ((String) -> Unit)? = null,
  ): Boolean = openExternalUri(
    uri = uri,
    startActivity = { intent ->
      if (context !is Activity) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(intent)
    },
    onFallbackUrl = onFallbackUrl,
  )

  internal fun openExternalUri(
    uri: Uri,
    startActivity: (Intent) -> Unit,
    onFallbackUrl: ((String) -> Unit)? = null,
  ): Boolean {
    val intent = buildIntent(uri) ?: return false

    return try {
      startActivity(intent)
      true
    } catch (_: ActivityNotFoundException) {
      val fallbackUrl = cashAppWebUrl(uri) ?: return false
      onFallbackUrl?.invoke(fallbackUrl)
      onFallbackUrl != null
    } catch (_: SecurityException) {
      false
    }
  }

  internal fun buildIntent(uri: Uri): Intent? {
    if (isBlockedExternalScheme(uri)) {
      return null
    }
    return Intent(Intent.ACTION_VIEW, uri).apply {
      addCategory(Intent.CATEGORY_BROWSABLE)
    }
  }

  /**
   * Cash App sign-in links such as `cashme://cash.app/f/...` have an https twin on the same host.
   * When Cash App is not installed, Cash serves that https link as its web sign-in, so the shopper
   * can still finish checkout instead of tapping a button that does nothing.
   */
  private fun cashAppWebUrl(uri: Uri): String? {
    if (!uri.scheme.equals(SCHEME_CASH_APP, ignoreCase = true)) {
      return null
    }
    val host = uri.host?.lowercase(Locale.ROOT) ?: return null
    if (host !in CASH_APP_WEB_HOSTS) {
      return null
    }
    return uri.buildUpon().scheme("https").build().toString()
  }

  private fun isBlockedExternalScheme(uri: Uri): Boolean {
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
    return scheme in BLOCKED_EXTERNAL_SCHEMES
  }
}
