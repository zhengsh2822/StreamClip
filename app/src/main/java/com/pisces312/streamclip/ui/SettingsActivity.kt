package com.pisces312.streamclip.ui

import android.os.Bundle
import android.view.ViewGroup
import androidx.appcompat.widget.Toolbar
import com.pisces312.streamclip.BaseActivity
import com.pisces312.streamclip.R
import com.pisces312.streamclip.fragment.SettingsTabFragment

/**
 * 设置页容器。
 *
 * 设计规范：「设置」不放进顶部胶囊导航，改由主界面右上角齿轮按钮打开，
 * 避免导航栏出现与功能模块并列的「设置」标签。
 */
class SettingsActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setBackgroundColor(androidx.core.content.ContextCompat.getColor(context, R.color.lc_canvas))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val toolbar = Toolbar(this).apply {
            setBackgroundColor(androidx.core.content.ContextCompat.getColor(context, R.color.lc_canvas))
            setTitleTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.lc_ink_primary))
            navigationIcon?.setTint(androidx.core.content.ContextCompat.getColor(context, R.color.lc_ink_primary))
            title = getString(R.string.title_menu)
        }
        root.addView(
            toolbar,
            android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val container = android.widget.FrameLayout(this).apply { id = CONTAINER_ID }
        root.addView(
            container,
            android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(root)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { finish() }

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(CONTAINER_ID, SettingsTabFragment())
                .commit()
        }
    }

    companion object {
        private const val CONTAINER_ID = 0x5E77
    }
}
