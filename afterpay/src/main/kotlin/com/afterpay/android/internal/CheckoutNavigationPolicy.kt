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
import java.net.URISyntaxException
import java.util.Locale

internal object CheckoutNavigationPolicy {

  private const val SCHEME_INTENT = "intent"
  private const val EXTRA_BROWSER_FALLBACK_URL = "browser_fallback_url"

  private val WEB_VIEW_SCHEMES = setOf(
    "http",
    "https",
    "about",
    "data",
    "blob",
    "javascript",
  )

  private val HTTP_SCHEMES = setOf("http", "https")
  private val BLOCKED_EXTERNAL_SCHEMES = setOf("file", "content")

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
      if (uri.scheme.equals(SCHEME_INTENT, ignoreCase = true)) {
        val fallbackUrl = intent.getStringExtra(EXTRA_BROWSER_FALLBACK_URL)
        if (!fallbackUrl.isNullOrBlank() && isHttpScheme(Uri.parse(fallbackUrl))) {
          onFallbackUrl?.invoke(fallbackUrl)
          return onFallbackUrl != null
        }
      }
      false
    } catch (_: SecurityException) {
      false
    }
  }

  internal fun buildIntent(uri: Uri): Intent? {
    if (isBlockedExternalScheme(uri)) {
      return null
    }

    if (uri.scheme.equals(SCHEME_INTENT, ignoreCase = true)) {
      val intent = try {
        Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
      } catch (_: URISyntaxException) {
        return null
      } catch (_: NumberFormatException) {
        return null
      } catch (_: IllegalArgumentException) {
        return null
      }
      if (intent.data?.let(::isBlockedExternalScheme) == true) {
        return null
      }
      intent.addCategory(Intent.CATEGORY_BROWSABLE)
      intent.component = null
      intent.selector = null
      return intent
    }

    return Intent(Intent.ACTION_VIEW, uri).apply {
      addCategory(Intent.CATEGORY_BROWSABLE)
    }
  }

  private fun isBlockedExternalScheme(uri: Uri): Boolean {
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
    return scheme in BLOCKED_EXTERNAL_SCHEMES
  }

  private fun isHttpScheme(uri: Uri): Boolean {
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
    return scheme in HTTP_SCHEMES
  }
}
