package com.pisces312.streamclip.ui.widget

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.LinearLayout
import android.widget.Spinner
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.spring.SpringSheet
import com.pisces312.streamclip.ui.squircle.SquircleDrawable
import com.pisces312.streamclip.ui.squircle.textSizeSp

/**
 * 参数行选择器绑定器。
 *
 * 把「可见的 [LcParamRow]」与「数据载体（Spinner / 选项列表）」绑定：
 * - 点击参数行 → 弹出底部弹簧选择面板（可跟手拖拽、展开/回收均可连续打断）；
 * - 选中后写回数据载体并刷新行内值胶囊。
 *
 * 这样既保留了原有 Spinner 驱动的业务逻辑（buildConfig 等完全不用改），
 * 又把选择交互统一成设计规范要求的「底部弹出选择器」。
 *
 * ## 用法
 * ```kotlin
 * LcParamPicker.bindSpinner(binding.rowEncoder, binding.spinnerEncoder, requireActivity())
 * LcParamPicker.bindOptions(binding.rowFormat, listOf("AAC","MP3"), { current }, { pick(it) }, requireActivity())
 * ```
 */
object LcParamPicker {

    /**
     * 每个 Activity 只允许存在一个参数选择面板。
     *
     * 之前每次点击都 new 一个 SpringSheet 塞进 decorView：快速连点时上一个还在
     * 关闭动画中，新的又叠上去，最终可能留下一个"面板已滑出屏幕、遮罩 alpha=0、
     * 但仍 VISIBLE 的全屏 View"——它吞掉所有触摸，页面看起来正常却点不动（卡死）。
     */
    private val activeSheets = java.util.WeakHashMap<android.app.Activity, SpringSheet>()

    /**
     * 绑定参数行与 Spinner。
     *
     * @param keepListener 是否保留 Spinner 原有的 onItemSelectedListener（默认保留）
     */
    fun bindSpinner(
        row: LcParamRow,
        spinner: Spinner,
        activity: FragmentActivity,
        keepListener: Boolean = true
    ) {
        fun refresh() {
            val adapter = spinner.adapter
            val count = adapter?.count ?: 0
            val pos = spinner.selectedItemPosition
            row.value = if (pos in 0 until count) {
                adapter.getItem(pos)?.toString().orEmpty()
            } else {
                ""
            }
        }

        val prev = if (keepListener) spinner.onItemSelectedListener else null
        val dispatcher = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                refresh()
                prev?.onItemSelected(parent, view, position, id)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                prev?.onNothingSelected(parent)
            }
        }
        spinner.onItemSelectedListener = dispatcher

        row.setOnClickListener {
            val adapter = spinner.adapter ?: return@setOnClickListener
            val count = adapter.count
            if (count == 0) return@setOnClickListener
            val options = (0 until count).map { adapter.getItem(it)?.toString().orEmpty() }
            showSheet(
                activity,
                row.label?.toString().orEmpty(),
                options,
                spinner.selectedItemPosition
            ) { index ->
                val previous = spinner.selectedItemPosition
                spinner.setSelection(index)
                refresh()
                // Spinner 只是数据载体、被放在 visibility=gone 的容器里，不参与布局；
                // 而 onItemSelected 是在 layout 阶段（selectionChanged）派发的，
                // 所以 setSelection 永远不会回调。不手动补发的话，各页面挂在 Spinner 上的
                // 联动逻辑全部失效（示例命令不切换、音频详细选项不展开等）。
                if (previous != index) {
                    val current = spinner.onItemSelectedListener
                    if (current == null || current === dispatcher) {
                        dispatcher.onItemSelected(spinner, null, index, spinner.selectedItemId)
                    } else {
                        // 业务侧在 bind 之后又替换了监听器（如音频选项展开），直接通知它
                        current.onItemSelected(spinner, null, index, spinner.selectedItemId)
                    }
                }
            }
        }

        // adapter 可能稍后才设置，布局完成后补刷一次
        row.post { refresh() }
    }

    /**
     * 绑定参数行与纯选项列表。
     *
     * @param selectedIndex 当前选中项索引的取值函数（每次点击时读取）
     * @param onPick        选中回调
     */
    fun bindOptions(
        row: LcParamRow,
        options: List<String>,
        selectedIndex: () -> Int,
        activity: FragmentActivity,
        onPick: (Int) -> Unit
    ) {
        row.value = options.getOrNull(selectedIndex()).orEmpty()
        row.setOnClickListener {
            if (options.isEmpty()) return@setOnClickListener
            showSheet(activity, row.label?.toString().orEmpty(), options, selectedIndex()) { index ->
                onPick(index)
                row.value = options.getOrNull(index).orEmpty()
            }
        }
    }

    /**
     * 弹出底部弹簧选择面板。
     *
     * 面板由 [SpringSheet] 驱动：跟手拖拽回收、展开/回收均可连续打断。
     */
    fun showSheet(
        activity: FragmentActivity,
        title: String,
        options: List<String>,
        selectedIndex: Int,
        onPick: (Int) -> Unit
    ) {
        val context: Context = activity
        val density = context.resources.displayMetrics.density

        // 先把同一 Activity 上残留/正在关闭的选择面板立即移除，保证永远只有一层
        activeSheets[activity]?.let { it.dismissNow() }
        activeSheets.remove(activity)

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        // 标题
        container.addView(AppCompatTextView(context).apply {
            text = activity.getString(R.string.compress_pick_title, title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, context.textSizeSp(R.dimen.text_body))
            setTextColor(ContextCompat.getColor(context, R.color.lc_ink_primary))
            typeface = Typeface.create(typeface, Typeface.BOLD)
            includeFontPadding = false
            setPadding(0, 0, 0, (12 * density).toInt())
        })

        val sheet = SpringSheet(context)

        // 选项：选中项冰川蓝底 + 晴空蓝字 + 加粗
        options.forEachIndexed { index, option ->
            val active = index == selectedIndex
            val item = AppCompatTextView(context).apply {
                text = option
                setTextSize(TypedValue.COMPLEX_UNIT_SP, context.textSizeSp(R.dimen.text_caption))
                includeFontPadding = false
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    (16 * density).toInt(),
                    (14 * density).toInt(),
                    (16 * density).toInt(),
                    (14 * density).toInt()
                )
                setTextColor(
                    ContextCompat.getColor(
                        context,
                        if (active) R.color.lc_blue else R.color.lc_ink_primary
                    )
                )
                typeface = Typeface.create(
                    typeface,
                    if (active) Typeface.BOLD else Typeface.NORMAL
                )
                background = SquircleDrawable(
                    ContextCompat.getColor(
                        context,
                        if (active) R.color.lc_blue_soft else R.color.lc_inset_soft
                    ),
                    16f * density
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    onPick(index)
                    sheet.dismiss()
                }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            if (index > 0) lp.topMargin = (8 * density).toInt()
            container.addView(item, lp)
        }

        // 选项多时（编码器 / 分辨率等列表可能十几项）限制最大高度并可滚动，
        // 否则面板会一路顶到状态栏，看起来"弹窗撑满整屏"。
        val scroll = android.widget.ScrollView(context).apply {
            isFillViewport = false
            addView(
                container,
                android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        val dm = context.resources.displayMetrics
        // 面板左右 margin 14dp×2 + 内容 padding 20dp×2 = 68dp
        val availableWidth = (dm.widthPixels - (68 * density).toInt()).coerceAtLeast(1)
        val maxH = (dm.heightPixels * 0.55f).toInt()
        scroll.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(
                availableWidth, android.view.View.MeasureSpec.AT_MOST
            ),
            android.view.View.MeasureSpec.makeMeasureSpec(maxH, android.view.View.MeasureSpec.AT_MOST)
        )
        // 交给 SpringSheet 固定高度（setContent 会读取这里设置的高度）
        scroll.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            scroll.measuredHeight.coerceIn(1, maxH)
        )

        sheet.setContent(scroll)
        // 关闭后清理登记，避免下次误移除一个已销毁的实例
        sheet.onDismiss = {
            if (activeSheets[activity] === sheet) activeSheets.remove(activity)
        }
        activeSheets[activity] = sheet
        // 挂 decorView：遮罩覆盖状态栏与手势条，实现真正沉浸（content 带 padding 盖不到）
        val root = activity.window.decorView as ViewGroup
        root.addView(
            sheet,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        sheet.show()
    }
}
