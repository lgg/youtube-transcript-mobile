package io.github.lgg.youtubetranscript

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** Keep the active task independent of the switchable launcher aliases. */
class LauncherActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Branding(this).refreshDiscoveryShortcut(Storage(this).brandIcon)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
