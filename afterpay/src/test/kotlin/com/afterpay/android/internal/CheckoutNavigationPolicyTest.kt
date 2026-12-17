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

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class CheckoutNavigationPolicyTest {

  @Test
  fun `isExternalScheme returns false for in-WebView schemes`() {
    val inWebViewUrls = listOf(
      "http://portal.afterpay.com/checkout",
      "https://portal.afterpay.com/checkout",
      "about:blank",
      "data:text/html,<html></html>",
      "blob:https://portal.afterpay.com/550e8400-e29b-41d4-a716-446655440000",
      "javascript:void(0)",
    )

    inWebViewUrls.forEach { url ->
      assertFalse("Expected $url to stay in WebView", CheckoutNavigationPolicy.isExternalScheme(Uri.parse(url)))
    }
  }

  @Test
  fun `isExternalScheme is case-insensitive for in-WebView schemes`() {
    val upperAndMixed = listOf(
      "HTTP://portal.afterpay.com/checkout",
      "HTTPS://portal.afterpay.com/checkout",
      "About:blank",
      "DATA:text/plain,hello",
      "BLOB:https://portal.afterpay.com/id",
      "JavaScript:void(0)",
    )

    upperAndMixed.forEach { url ->
      assertFalse("Expected $url to stay in WebView", CheckoutNavigationPolicy.isExternalScheme(Uri.parse(url)))
    }
  }

  @Test
  fun `isExternalScheme returns false for missing or empty schemes`() {
    val schemelessUrls = listOf(
      "",
      "   ",
      "/relative/path",
      "portal.afterpay.com/checkout",
      "//portal.afterpay.com/checkout",
    )

    schemelessUrls.forEach { url ->
      assertFalse("Expected '$url' not to be external", CheckoutNavigationPolicy.isExternalScheme(Uri.parse(url)))
    }
  }

  @Test
  fun `isExternalScheme returns true for external schemes including uppercase`() {
    val externalUrls = listOf(
      "cashme://cash.app/auth?token=abc",
      "cashapp://cash.app/pay/123",
      "CASHME://cash.app/auth",
      "CASHAPP://cash.app/pay/123",
      "intent://cash.app/auth#Intent;scheme=cashme;package=com.squareup.cash;end",
      "INTENT://cash.app/auth#Intent;scheme=cashme;end",
      "tel:+15551234567",
      "mailto:support@afterpay.com",
    )

    externalUrls.forEach { url ->
      assertTrue("Expected $url to be external", CheckoutNavigationPolicy.isExternalScheme(Uri.parse(url)))
    }
  }

  @Test
  fun `openExternalUri launches ACTION_VIEW with CATEGORY_BROWSABLE for custom schemes`() {
    val uri = Uri.parse("cashme://cash.app/auth?token=123")
    var startedIntent: Intent? = null

    val opened = CheckoutNavigationPolicy.openExternalUri(
      uri = uri,
      startActivity = { startedIntent = it },
    )

    assertTrue(opened)
    assertNotNull(startedIntent)
    assertEquals(Intent.ACTION_VIEW, startedIntent?.action)
    assertEquals(uri, startedIntent?.data)
    assertTrue(startedIntent?.hasCategory(Intent.CATEGORY_BROWSABLE) == true)
  }

  @Test
  fun `openExternalUri catches ActivityNotFoundException for custom schemes`() {
    val uri = Uri.parse("cashapp://cash.app/auth")
    var fallbackCalled = false

    val opened = CheckoutNavigationPolicy.openExternalUri(
      uri = uri,
      startActivity = { throw ActivityNotFoundException("No handler") },
      onFallbackUrl = { fallbackCalled = true },
    )

    assertFalse(opened)
    assertFalse(fallbackCalled)
  }

  @Test
  fun `openExternalUri catches SecurityException safely`() {
    val uri = Uri.parse("cashme://cash.app/auth")

    val opened = CheckoutNavigationPolicy.openExternalUri(
      uri = uri,
      startActivity = { throw SecurityException("Blocked") },
    )

    assertFalse(opened)
  }

  @Test
  fun `openExternalUri falls back to the https twin of a Cash App link when Cash App is missing`() {
    val cashAppLinks = mapOf(
      "cashme://cash.app/f/GRANTLY_MANAGED_GRANT%3Frequest_id=GRR_1-abc&method=mobile_url&fallback=liaison" to
        "https://cash.app/f/GRANTLY_MANAGED_GRANT%3Frequest_id=GRR_1-abc&method=mobile_url&fallback=liaison",
      "CASHME://cashstaging.app/f/GRANTLY_MANAGED_GRANT%3Frequest_id=GRR_2-def" to
        "https://cashstaging.app/f/GRANTLY_MANAGED_GRANT%3Frequest_id=GRR_2-def",
    )

    cashAppLinks.forEach { (link, expectedFallback) ->
      var fallbackUrl: String? = null

      val opened = CheckoutNavigationPolicy.openExternalUri(
        uri = Uri.parse(link),
        startActivity = { throw ActivityNotFoundException("Not installed") },
        onFallbackUrl = { fallbackUrl = it },
      )

      assertTrue("Expected $link to fall back to the web", opened)
      assertEquals(expectedFallback, fallbackUrl)
    }
  }

  @Test
  fun `openExternalUri does not invent a web fallback for other custom schemes or hosts`() {
    val noTwin = listOf(
      "cashme://example.com/f/abc",
      "cashme:abc",
      "cashapp://cash.app/f/abc",
      "market://details?id=com.squareup.cash",
    )

    noTwin.forEach { link ->
      var fallbackUrl: String? = null

      val opened = CheckoutNavigationPolicy.openExternalUri(
        uri = Uri.parse(link),
        startActivity = { throw ActivityNotFoundException("Not installed") },
        onFallbackUrl = { fallbackUrl = it },
      )

      assertFalse("Expected $link not to open", opened)
      assertNull("Expected no web fallback for $link", fallbackUrl)
    }
  }

  @Test
  fun `openExternalUri never opens file, content, or intent URIs`() {
    val blockedUris = listOf(
      "file:///etc/hosts",
      "content://com.example.provider/secret",
      "intent://cash.app/auth#Intent;scheme=cashme;package=com.squareup.cash;end",
      "intent://x#Intent;scheme=foo;package=evil.app;launchFlags=0x02000000;end",
      "INTENT://cash.app/auth#Intent;scheme=cashme;S.browser_fallback_url=https%3A%2F%2Fcash.app;end",
    )

    blockedUris.forEach { raw ->
      var fallbackUrl: String? = null

      val opened = CheckoutNavigationPolicy.openExternalUri(
        uri = Uri.parse(raw),
        startActivity = { error("Should not start activity for blocked URI: $raw") },
        onFallbackUrl = { fallbackUrl = it },
      )

      assertFalse("Expected blocked URI to be rejected: $raw", opened)
      assertNull("Expected no fallback for blocked URI: $raw", fallbackUrl)
    }
  }

  @Test
  fun `openExternalUri with non-Activity context adds FLAG_ACTIVITY_NEW_TASK`() {
    val app = RuntimeEnvironment.getApplication()
    val uri = Uri.parse("cashme://cash.app/auth")

    val opened = CheckoutNavigationPolicy.openExternalUri(app, uri)

    assertTrue(opened)
    val started = shadowOf(app).nextStartedActivity
    assertNotNull(started)
    assertEquals(Intent.ACTION_VIEW, started.action)
    assertEquals(uri, started.data)
    assertTrue(started.hasCategory(Intent.CATEGORY_BROWSABLE))
    assertTrue((started.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
  }
}
