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
import android.widget.FrameLayout
import com.afterpay.android.Afterpay
import com.afterpay.android.AfterpayEnvironment
import com.afterpay.android.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class AfterpayPaymentButtonConfigurationTest {

  @Test
  fun `button text drawables follow the current configuration`() {
    configure(Locale.US, "USD")
    assertEquals(
      R.drawable.afterpay_cash_app_button_pay_with_fg_en_monochrome,
      AfterpayPaymentButton.ButtonText.PAY.monochromeDrawableResId,
    )

    configure(Locale.UK, "GBP")
    assertEquals(
      R.drawable.clearpay_button_pay_now_fg_en,
      AfterpayPaymentButton.ButtonText.PAY.monochromeDrawableResId,
    )

    configure(Locale("en", "AU"), "AUD")
    assertEquals(
      R.drawable.afterpay_button_pay_now_fg_en,
      AfterpayPaymentButton.ButtonText.PAY.monochromeDrawableResId,
    )
  }

  @Test
  fun `attached button redraws when the region changes`() = withAttachedButton { button, _ ->
    assertEquals("Pay now with After pay", button.contentDescription)
    assertEquals(
      R.drawable.afterpay_cash_app_button_pay_with_fg_en_polychrome,
      shadowOf(button.drawable).createdFromResId,
    )

    configure(Locale.UK, "GBP")

    assertEquals("Pay now with Clear pay", button.contentDescription)
    assertEquals(
      R.drawable.clearpay_button_pay_now_fg_en,
      shadowOf(button.drawable).createdFromResId,
    )
  }

  @Test
  fun `button picks up a region change made while it was detached`() =
    withAttachedButton { button, container ->
      container.removeView(button)
      configure(Locale.UK, "GBP")
      container.addView(button)

      assertEquals("Pay now with Clear pay", button.contentDescription)
      assertEquals(
        R.drawable.clearpay_button_pay_now_fg_en,
        shadowOf(button.drawable).createdFromResId,
      )
    }

  @Test
  fun `re-attaching without a region change does not redraw`() =
    withAttachedButton { button, container ->
      val drawable = button.drawable
      val background = button.background

      container.removeView(button)
      container.addView(button)

      assertSame(drawable, button.drawable)
      assertSame(background, button.background)
    }

  private fun withAttachedButton(block: (AfterpayPaymentButton, FrameLayout) -> Unit) {
    configure(Locale.US, "USD")
    val controller = Robolectric.buildActivity(Activity::class.java).setup()
    try {
      val activity = controller.get()
      activity.setTheme(androidx.appcompat.R.style.Theme_AppCompat_Light_NoActionBar)
      val container = FrameLayout(activity)
      val button = AfterpayPaymentButton(activity)
      container.addView(button)
      activity.setContentView(container)
      block(button, container)
    } finally {
      controller.pause().stop().destroy()
    }
  }

  private fun configure(locale: Locale, currencyCode: String) {
    Afterpay.setConfiguration(
      minimumAmount = "1.00",
      maximumAmount = "1000.00",
      currencyCode = currencyCode,
      locale = locale,
      environment = AfterpayEnvironment.SANDBOX,
      consumerLocale = locale,
    )
  }
}
