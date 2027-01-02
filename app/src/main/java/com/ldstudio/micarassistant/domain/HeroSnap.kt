package com.ldstudio.micarassistant.domain

/**
 * 总览顶部大框滚动吸附规则：
 * - 展开状态下向上滚动达到大框高度的 20% 即吸附到完全收起；未达到则回弹展开；
 * - 收起状态下下拉使滚动位移小于大框高度的 50% 即吸附回完全展开，否则回到完全收起；
 * - 超出收起位置（用户继续浏览下方卡片）或已经处于端点时不干预，返回 null。
 */
object HeroSnap {
    const val COLLAPSE_FRACTION = 0.20f
    const val EXPAND_FRACTION = 0.50f

    fun target(scroll: Int, heroPx: Float, collapsePx: Int, expanded: Boolean): Int? {
        if (collapsePx <= 0) return null
        if (scroll <= 0 || scroll >= collapsePx) return null
        val threshold = heroPx * if (expanded) COLLAPSE_FRACTION else EXPAND_FRACTION
        val collapse = if (expanded) scroll >= threshold else scroll > threshold
        val target = if (collapse) collapsePx else 0
        return if (target == scroll) null else target
    }
}
