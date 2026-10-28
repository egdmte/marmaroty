package com.avtgelt.marmaroty.ui.plus

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.commit
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R

/**
 * The Plus paywall on its own, for the old screens (Aile Takibi, fare usage) that used to open
 * SubscriptionActivity; back returns to them. The Automations tab shows PaywallFragment inside
 * the main screen instead.
 */
class PaywallActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        val container = FrameLayout(this).apply { id = R.id.paywall_container }
        setContentView(container)
        if (savedInstanceState == null) {
            supportFragmentManager.commit {
                replace(container.id, PaywallFragment::class.java, PaywallFragment.args(standalone = true))
            }
        }
    }
}
