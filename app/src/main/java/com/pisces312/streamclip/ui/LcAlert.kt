package com.pisces312.streamclip.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.spring.SpringSheet
import com.pisces312.streamclip.ui.widget.LcButtonBase
import com.pisces312.streamclip.ui.widget.LcPrimaryButton
import com.pisces312.streamclip.ui.squircle.dp
import com.pisces312.streamclip.ui.squircle.lc
import com.pisces312.streamclip.ui.squircle.textSizeSp

/**
 * 弹簧弹窗（替代系统 AlertDialog）。
 *
 * ## 为什么替换
 * 系统 `AlertDialog` 的入场是固定窗口动画，**不支持拖拽关闭**；
 * 本组件基于 [SpringSheet]，具备与青龙 `spring_sheet` 一致的交互：
 * - 弹簧入场 / 退场（动画途中可打断）
 * - **按住弹窗顶部区域向下拖拽即可关闭**（松手时按速度判定）
 * - **点击遮罩空白处关闭**
 *
 * ## 用法
 * ```kotlin
 * LcAlert.show(
 *     context = this,
 *     title = "提示",
 *     message = "确定继续吗？",
 *     positive = "确定",
 *     negative = "取消",
 *     onPositive = { doIt() }
 * )
 * ```
 */
object LcAlert {

    /**
     * 弹窗正文区的最大高度（px）= 屏幕高度 55%。
     *
     * 为什么不是"内容多高就多高"：标题 + 按钮 + 面板上下留白另计约 180dp，
     * 若正文不限高，长文案（如「使用帮助」19 条说明、开源许可列表）会把面板撑到全屏，
     * 用户看不到"这是弹窗"，底部按钮也可能被顶出可用区。
     * 超出部分统一交给内部 [ScrollView] 滚动查看。
     */
    fun contentMaxHeight(context: Context): Int =
        (context.resources.displayMetrics.heightPixels * 0.55f).toInt()

    /**
     * 弹窗正文的可用宽度（px）= 屏宽 − 面板左右 margin 14dp×2 − 内容容器 padding 20dp×2。
     *
     * 供调用方给内容预设尺寸（如把二维码放大到正文宽度）。
     */
    fun contentWidth(context: Context): Int {
        val density = context.resources.displayMetrics.density
        return (context.resources.displayMetrics.widthPixels - (68 * density).toInt())
            .coerceAtLeast(1)
    }

    /**
     * 内容是否本身就是纵向滚动容器（是则直接复用，避免嵌套同向滚动）。
     *
     * 注意：不能叫 `isScrollContainer` —— `View` 已有同名成员方法，扩展会被成员遮蔽、
     * 悄悄调用到系统实现（编译期只报 shadowed 警告，行为却是错的）。
     */
    private fun View.isVerticalScrollable(): Boolean =
        this is android.widget.ScrollView ||
            this is androidx.core.widget.NestedScrollView ||
            this is androidx.recyclerview.widget.RecyclerView

    /**
     * 把内容包进滚动容器并限制最大高度。
     *
     * - 内容本身是滚动容器 → 直接用它，只限高；
     * - 否则套一层 [ScrollView]（内部子 View 必须用 FrameLayout.LayoutParams，
     *   否则 onMeasure 强转会 ClassCastException —— 曾导致点「帮助」直接崩溃）。
     *
     * 返回的 View 已设置好 `layoutParams`，高度即最终高度（可能小于内容自然高度）。
     */
    private fun wrapScrollable(context: Context, content: View, maxHeight: Int): View {
        // 面板左右 margin 14dp×2 + 内容容器 padding 20dp×2 = 68dp，预测量必须按真实可用宽度，
        // 否则行数算少、高度偏小，文字会被提前截断。
        val availableWidth =
            (context.resources.displayMetrics.widthPixels - 68f.dp.toInt()).coerceAtLeast(1)
        val widthSpec = View.MeasureSpec.makeMeasureSpec(availableWidth, View.MeasureSpec.AT_MOST)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST)

        if (content.isVerticalScrollable()) {
            // 已是滚动容器：按上限量一次即可（ScrollView 自身会正确响应 AT_MOST）
            content.measure(widthSpec, heightSpec)
            content.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                content.measuredHeight.coerceIn(1, maxHeight)
            )
            return content
        }

        // 调用方已给定固定高度（如二维码按正文宽度等比放大）→ 直接按该高度布局，**不要套 ScrollView**。
        // 关键原因：`ScrollView.measureChild` 会忽略子 View 的 layoutParams.height，
        // 一律以 UNSPECIFIED 高度重新测量；ImageView 在 UNSPECIFIED 下只取图片像素高度
        // （捐赠二维码原图仅 229px），于是被压成"一条"、显示不全。
        val presetHeight = content.layoutParams?.height ?: 0
        if (presetHeight > 0) {
            content.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                presetHeight.coerceAtMost(maxHeight)
            )
            return content
        }

        // 其余内容（纯文本、表单等）：交给 ScrollView，超长时可滚动查看
        val scroll = android.widget.ScrollView(context).apply {
            isFillViewport = false
            addView(
                content,
                android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        scroll.measure(widthSpec, heightSpec)
        scroll.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            scroll.measuredHeight.coerceIn(1, maxHeight)
        )
        return scroll
    }

    /**
     * 显示一个自定义内容的弹窗（用于长文本 / 滚动内容）。
     *
     * 交互与 [show] 完全一致：弹簧入退场、按住标题区下拉关闭、点空白关闭。
     */
    fun showCustom(
        context: Context,
        content: View,
        positive: String? = null,
        onPositive: (() -> Unit)? = null,
        negative: String? = null,
        onNegative: (() -> Unit)? = null,
        cancelable: Boolean = true,
        dismissOnPositive: Boolean = true,
        maxHeightPx: Int = contentMaxHeight(context)
    ): SpringSheet {
        val sheet = SpringSheet(context)
        // 挂到 decorView 而不是 android.R.id.content：
        // content 带 systemBars padding，挂那里遮罩盖不到状态栏/手势条 → 看起来"不沉浸"。
        val root = (context as? android.app.Activity)?.window?.decorView as? android.view.ViewGroup
            ?: return sheet

        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        // 统一限高 + 内部滚动：内容再长也不会把面板撑成全屏。
        // 之前"先 measure 再定高"的做法只对自身带 ScrollView 的内容有效，
        // 像「使用帮助」这种纯 TextView 长文本仍会撑满屏幕。
        val host = wrapScrollable(context, content, maxHeightPx)
        column.addView(
            host,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                host.layoutParams.height
            )
        )

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val actLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        actLp.topMargin = 16f.dp.toInt()
        column.addView(actions, actLp)

        fun addButton(label: String, primary: Boolean, dismissAfter: Boolean = true, onClick: () -> Unit) {
            val btn: LcButtonBase = if (primary) {
                LcPrimaryButton(context).apply { this.text = label }
            } else {
                com.pisces312.streamclip.ui.widget.LcSecondaryButton(context).apply { this.text = label }
            }
            btn.setOnClickListener { onClick(); if (dismissAfter) sheet.dismiss() }
            val lp = LinearLayout.LayoutParams(0, 48f.dp.toInt(), 1f)
            if (actions.childCount > 0) lp.marginStart = 10f.dp.toInt()
            actions.addView(btn, lp)
        }

        if (negative != null) addButton(negative, primary = false) { onNegative?.invoke() }
        // positive 可空：为 null 时不显示按钮，避免与 content 内的按钮重叠
        if (positive != null) {
            addButton(positive, primary = true, dismissAfter = dismissOnPositive) { onPositive?.invoke() }
        }

        sheet.setContent(column)
        if (!cancelable) sheet.isCancelable = false

        root.addView(
            sheet,
            android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        sheet.show()
        return sheet
    }

    /**
     * 单选列表弹窗（替代 AlertDialog.setSingleChoiceItems）。
     *
     * 与系统对话框的差异：底部弹簧面板、圆点选用晴空蓝、行高统一、点击即选中并关闭。
     */
    fun showSingleChoice(
        context: Context,
        title: String,
        items: List<String>,
        selectedIndex: Int,
        onSelect: (Int) -> Unit
    ): SpringSheet {
        val sheet = SpringSheet(context)
        // 挂到 decorView 而不是 android.R.id.content：
        // content 带 systemBars padding，挂那里遮罩盖不到状态栏/手势条 → 看起来"不沉浸"。
        val root = (context as? android.app.Activity)?.window?.decorView as? android.view.ViewGroup
            ?: return sheet

        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        column.addView(TextView(context).apply {
            text = title
            setTextAppearance(R.style.Text_Lc_Title)
            textSize = context.textSizeSp(R.dimen.text_display)
            setTextColor(context.lc(R.color.lc_ink_primary))
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 6f.dp.toInt() })

        // 选项列表单独成列并限制最大高度：选项很多（如语言列表）时可滚动查看，
        // 不会把面板撑满屏幕，标题也始终固定可见。
        val listColumn = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        items.forEachIndexed { index, label ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                setPadding(4f.dp.toInt(), 0, 4f.dp.toInt(), 0)
                background = android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(context.lc(R.color.lc_ripple)),
                    null, null
                )
            }
            row.addView(RadioDot(context).apply { checked = index == selectedIndex })

            val text = TextView(context).apply {
                this.text = label
                setTextAppearance(R.style.Text_Lc_Body)
                setTextColor(context.lc(R.color.lc_ink_primary))
            }
            row.addView(text, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = 14f.dp.toInt() })

            row.setOnClickListener {
                onSelect(index)
                sheet.dismiss()
            }
            listColumn.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 54f.dp.toInt()
            ))
        }

        val listHost = wrapScrollable(context, listColumn, contentMaxHeight(context))
        column.addView(
            listHost,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                listHost.layoutParams.height
            )
        )

        sheet.setContent(column)
        root.addView(
            sheet,
            android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        sheet.show()
        return sheet
    }

    /** 单选圆点：外环 + 选中时实心蓝点（与设置页开关同一套主色）。 */
    private class RadioDot(context: Context) : View(context) {
        var checked: Boolean = false
            set(value) { field = value; invalidate() }

        private val ring = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 2f.dp
        }
        private val dot = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.FILL
        }
        private val accent = context.lc(R.color.lc_blue)
        private val off = context.lc(R.color.lc_ink_muted)

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val d = 22f.dp.toInt()
            setMeasuredDimension(d, d)
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            val r = width / 2f
            val cx = width / 2f
            val cy = height / 2f
            ring.color = if (checked) accent else off
            canvas.drawCircle(cx, cy, r - ring.strokeWidth / 2f, ring)
            if (checked) {
                dot.color = accent
                canvas.drawCircle(cx, cy, r * 0.48f, dot)
            }
        }
    }

    /**
     * 显示一个二按钮（或单按钮）文本弹窗。
     *
     * @param onPositive 点击主按钮后的回调（弹窗会自动关闭）
     * @param onNegative 点击次按钮后的回调；传 null 时使用默认"取消"
     * @param cancelable 是否允许拖拽 / 点击遮罩关闭
     * @return 弹窗实例，可自行调用 dismiss
     */
    fun show(
        context: Context,
        title: String,
        message: String,
        positive: String,
        negative: String? = null,
        onPositive: (() -> Unit)? = null,
        onNegative: (() -> Unit)? = null,
        cancelable: Boolean = true,
        dismissOnPositive: Boolean = true
    ): SpringSheet {
        val sheet = SpringSheet(context)
        // 挂到 decorView 而不是 android.R.id.content：
        // content 带 systemBars padding，挂那里遮罩盖不到状态栏/手势条 → 看起来"不沉浸"。
        val root = (context as? android.app.Activity)?.window?.decorView as? android.view.ViewGroup
            ?: return sheet

        // ---- 内容 ----
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val titleView = TextView(context).apply {
            text = title
            setTextAppearance(R.style.Text_Lc_Title)
            setTextColor(context.lc(R.color.lc_ink_primary))
        }
        // 弹窗标题比页面标题小一档，避免喧宾夺主
        titleView.textSize = context.textSizeSp(R.dimen.text_display)
        column.addView(titleView)

        val messageView = TextView(context).apply {
            text = message
            setTextAppearance(R.style.Text_Lc_Body)
            setTextColor(context.lc(R.color.lc_ink_secondary))
            setLineSpacing(0f, 1.45f)
        }
        // 正文限高 + 内部滚动：长文案（如「使用帮助」19 条说明）可滚动，不会撑满屏幕
        val msgScroll = wrapScrollable(context, messageView, contentMaxHeight(context))
        val msgLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            msgScroll.layoutParams.height
        )
        msgLp.topMargin = 8f.dp.toInt()
        column.addView(msgScroll, msgLp)

        // ---- 按钮区 ----
        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val actLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        actLp.topMargin = 18f.dp.toInt()
        column.addView(actions, actLp)

        fun addButton(label: String, primary: Boolean, dismissAfter: Boolean = true, onClick: () -> Unit) {
            val btn: LcButtonBase = if (primary) {
                LcPrimaryButton(context).apply { this.text = label }
            } else {
                com.pisces312.streamclip.ui.widget.LcSecondaryButton(context).apply { this.text = label }
            }
            btn.setOnClickListener {
                onClick()
                if (dismissAfter) sheet.dismiss()
            }
            val lp = LinearLayout.LayoutParams(0, 48f.dp.toInt(), 1f)
            if (actions.childCount > 0) lp.marginStart = 10f.dp.toInt()
            actions.addView(btn, lp)
        }

        if (negative != null) {
            addButton(negative, primary = false) { onNegative?.invoke() }
        }
        addButton(positive, primary = true, dismissAfter = dismissOnPositive) { onPositive?.invoke() }

        sheet.setContent(column)

        // 不可取消时屏蔽遮罩点击与拖拽关闭
        if (!cancelable) {
            sheet.isCancelable = false
        }

        // 挂到 Activity 根布局（与页面同一层级，保证能覆盖底部导航）
        root.addView(
            sheet,
            android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        sheet.show()
        return sheet
    }
}
