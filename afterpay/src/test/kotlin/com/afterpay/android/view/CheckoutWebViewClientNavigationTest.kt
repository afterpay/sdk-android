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
package com.afterpay.android.view

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.widget.FrameLayout
import com.afterpay.android.AfterpayCheckoutV2Options
import com.afterpay.android.AfterpayCheckoutV3Options
import com.afterpay.android.R
import com.afterpay.android.internal.putCheckoutUrlExtra
import com.afterpay.android.internal.putCheckoutV2OptionsExtra
import com.afterpay.android.internal.putCheckoutV3OptionsExtra
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class CheckoutWebViewClientNavigationTest {

  @Test
  fun `AfterpayCheckoutActivity intercepts external schemes and allows https`() {
    val intent = Intent(RuntimeEnvironment.getApplication(), AfterpayCheckoutActivity::class.java)
      .putCheckoutUrlExtra("https://portal.sandbox.afterpay.com/checkout")

    Robolectric.buildActivity(AfterpayCheckoutActivity::class.java, intent).use { controller ->
      val activity = controller.setup().get()
      val webView = activity.findViewById<WebView>(R.id.afterpay_webView)
      val client = shadowOf(webView).webViewClient

      assertFalse(client.shouldOverrideUrlLoading(webView, requestFor("https://portal.sandbox.afterpay.com/step")))
      assertNull(shadowOf(activity).nextStartedActivity)

      val externalUrl = "cashme://cash.app/auth?token=abc"
      assertTrue(client.shouldOverrideUrlLoading(webView, requestFor(externalUrl)))

      val started = shadowOf(activity).nextStartedActivity
      assertNotNull(started)
      assertEquals(Intent.ACTION_VIEW, started.action)
      assertEquals(Uri.parse(externalUrl), started.data)
      assertTrue(started.hasCategory(Intent.CATEGORY_BROWSABLE))
    }
  }

  @Test
  fun `AfterpayCheckoutActivity still handles checkout status URLs before external schemes`() {
    val intent = Intent(RuntimeEnvironment.getApplication(), AfterpayCheckoutActivity::class.java)
      .putCheckoutUrlExtra("https://portal.sandbox.afterpay.com/checkout")

    Robolectric.buildActivity(AfterpayCheckoutActivity::class.java, intent).use { controller ->
      val activity = controller.setup().get()
      val webView = activity.findViewById<WebView>(R.id.afterpay_webView)
      val client = shadowOf(webView).webViewClient

      assertTrue(
        client.shouldOverrideUrlLoading(
          webView,
          requestFor("https://merchant.example.com/callback?status=SUCCESS&orderToken=tok_123"),
        ),
      )

      assertTrue(activity.isFinishing)
      assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
      assertNull(shadowOf(activity).nextStartedActivity)
    }
  }

  @Test
  fun `AfterpayCheckoutV2Activity checkout WebView intercepts external schemes and allows https`() {
    val intent = Intent(RuntimeEnvironment.getApplication(), AfterpayCheckoutV2Activity::class.java)
      .putCheckoutV2OptionsExtra(AfterpayCheckoutV2Options())

    Robolectric.buildActivity(AfterpayCheckoutV2Activity::class.java, intent).use { controller ->
      val activity = controller.setup().get()
      val bootstrapWebView = activity.findViewById<WebView>(R.id.afterpay_webView)
      val frameLayout = activity.findViewById<FrameLayout>(R.id.afterpay_webView_frame_layout)
      val bootstrapChromeClient = shadowOf(bootstrapWebView).webChromeClient

      val initialChildCount = frameLayout.childCount
      val message = Message.obtain(Handler(Looper.getMainLooper()))
      message.obj = bootstrapWebView.WebViewTransport()

      assertTrue(bootstrapChromeClient.onCreateWindow(bootstrapWebView, false, true, message))
      assertEquals(initialChildCount + 1, frameLayout.childCount)

      val checkoutWebView = frameLayout.getChildAt(frameLayout.childCount - 1) as WebView
      val checkoutClient = shadowOf(checkoutWebView).webViewClient

      assertFalse(checkoutClient.shouldOverrideUrlLoading(checkoutWebView, requestFor("https://portal.afterpay.com/v2")))
      assertNull(shadowOf(activity).nextStartedActivity)

      val externalUrl = "cashapp://cash.app/auth?request=xyz"
      assertFalse(checkoutClient.shouldOverrideUrlLoading(checkoutWebView, requestFor(externalUrl, isForMainFrame = false)))
      assertNull(shadowOf(activity).nextStartedActivity)

      assertTrue(checkoutClient.shouldOverrideUrlLoading(checkoutWebView, requestFor(externalUrl)))

      val started = shadowOf(activity).nextStartedActivity
      assertNotNull(started)
      assertEquals(Intent.ACTION_VIEW, started.action)
      assertEquals(Uri.parse(externalUrl), started.data)
      assertTrue(started.hasCategory(Intent.CATEGORY_BROWSABLE))
    }
  }

  @Test
  fun `AfterpayCheckoutV2Activity checkout WebView loads Cash App web sign-in when Cash App is missing`() {
    val intent = Intent(RuntimeEnvironment.getApplication(), AfterpayCheckoutV2Activity::class.java)
      .putCheckoutV2OptionsExtra(AfterpayCheckoutV2Options())

    Robolectric.buildActivity(AfterpayCheckoutV2Activity::class.java, intent).use { controller ->
      val activity = controller.setup().get()
      val bootstrapWebView = activity.findViewById<WebView>(R.id.afterpay_webView)
      val frameLayout = activity.findViewById<FrameLayout>(R.id.afterpay_webView_frame_layout)
      val message = Message.obtain(Handler(Looper.getMainLooper()))
      message.obj = bootstrapWebView.WebViewTransport()
      shadowOf(bootstrapWebView).webChromeClient.onCreateWindow(bootstrapWebView, false, true, message)

      val checkoutWebView = frameLayout.getChildAt(frameLayout.childCount - 1) as WebView
      val checkoutClient = shadowOf(checkoutWebView).webViewClient
      shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)

      val cashAppLink = "cashme://cash.app/f/GRANTLY_MANAGED_GRANT%3Frequest_id=GRR_1-abc&fallback=liaison"
      assertTrue(checkoutClient.shouldOverrideUrlLoading(checkoutWebView, requestFor(cashAppLink)))

      assertNull(shadowOf(activity).nextStartedActivity)
      assertEquals(
        "https://cash.app/f/GRANTLY_MANAGED_GRANT%3Frequest_id=GRR_1-abc&fallback=liaison",
        shadowOf(checkoutWebView).lastLoadedUrl,
      )
    }
  }

  @Test
  fun `AfterpayCheckoutV2Activity checkout WebView drops intent links without starting anything`() {
    val intent = Intent(RuntimeEnvironment.getApplication(), AfterpayCheckoutV2Activity::class.java)
      .putCheckoutV2OptionsExtra(AfterpayCheckoutV2Options())

    Robolectric.buildActivity(AfterpayCheckoutV2Activity::class.java, intent).use { controller ->
      val activity = controller.setup().get()
      val bootstrapWebView = activity.findViewById<WebView>(R.id.afterpay_webView)
      val frameLayout = activity.findViewById<FrameLayout>(R.id.afterpay_webView_frame_layout)
      val message = Message.obtain(Handler(Looper.getMainLooper()))
      message.obj = bootstrapWebView.WebViewTransport()
      shadowOf(bootstrapWebView).webChromeClient.onCreateWindow(bootstrapWebView, false, true, message)

      val checkoutWebView = frameLayout.getChildAt(frameLayout.childCount - 1) as WebView
      val checkoutClient = shadowOf(checkoutWebView).webViewClient

      val intentLink = "intent://x#Intent;scheme=foo;package=evil.app;launchFlags=0x02000000;end"
      assertTrue(checkoutClient.shouldOverrideUrlLoading(checkoutWebView, requestFor(intentLink)))

      assertNull(shadowOf(activity).nextStartedActivity)
      assertNull(shadowOf(checkoutWebView).lastLoadedUrl)
    }
  }

  @Test
  fun `AfterpayCheckoutV3Activity intercepts external schemes and allows https`() {
    val intent = Intent(RuntimeEnvironment.getApplication(), AfterpayCheckoutV3Activity::class.java)
      .putCheckoutV3OptionsExtra(AfterpayCheckoutV3Options())

    Robolectric.buildActivity(AfterpayCheckoutV3Activity::class.java, intent).use { controller ->
      val activity = controller.create().get()
      val webView = activity.findViewById<WebView>(R.id.afterpay_webView)
      val client = shadowOf(webView).webViewClient

      assertFalse(client.shouldOverrideUrlLoading(webView, requestFor("https://portal.sandbox.afterpay.com/v3")))
      assertNull(shadowOf(activity).nextStartedActivity)

      val externalUrl = "cashme://cash.app/auth?token=v3"
      assertTrue(client.shouldOverrideUrlLoading(webView, requestFor(externalUrl)))

      val started = shadowOf(activity).nextStartedActivity
      assertNotNull(started)
      assertEquals(Intent.ACTION_VIEW, started.action)
      assertEquals(Uri.parse(externalUrl), started.data)
      assertTrue(started.hasCategory(Intent.CATEGORY_BROWSABLE))
    }
  }

  private fun requestFor(
    url: String,
    isForMainFrame: Boolean = true,
  ): WebResourceRequest = mockk {
    every { getUrl() } returns Uri.parse(url)
    every { isForMainFrame() } returns isForMainFrame
  }
}
