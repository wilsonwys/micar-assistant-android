package com.ldstudio.micarassistant.domain

/** 卡片网格中的一个单元格：width 为最终宽度档位，height 为单元格实际高度档位，contentHeight 为内容展示档位 */
data class CardGridCellPlan(
    val index: Int,
    val width: CardWidth,
    val height: CardHeight,
    val contentHeight: CardHeight
)

/** 卡片网格中的一行：wide 为整行图表卡片（高度随内容），rowHeight 为同行统一高度（null 表示随内容） */
data class CardGridRowPlan(
    val cells: List<CardGridCellPlan>,
    val rowHeight: CardHeight?,
    val wide: Boolean
)

/**
 * 卡片网格排布规划（纯函数，便于单元测试）：
 * - 整行卡片与手动设为「宽」的小卡片独占一行；
 * - 自适应宽度：与相邻小卡片成对时半宽，独占一行时铺满全宽；
 * - 自适应高度：与同一行最高的卡片对齐（自身内容仍按自然高度展示，多余高度留在卡片底部）；
 * - 全宽 KPI 卡片合并第二、三行后只需两行高度，自适应时按低档排布；
 * - 手动指定的高度保持固定，不随同行拉伸。
 */
object CardGridPlanner {
    fun plan(cards: List<LayoutCard>, find: (String) -> CardDef? = CardCatalog::find): List<CardGridRowPlan> {
        val rows = mutableListOf<CardGridRowPlan>()
        var i = 0
        while (i < cards.size) {
            val def = find(cards[i].key)
            if (def == null) {
                i++
                continue
            }
            val card = cards[i]
            if (def.size == CardSize.Wide) {
                rows += CardGridRowPlan(
                    cells = listOf(CardGridCellPlan(i, CardWidth.Full, CardHeight.Auto, CardHeight.Auto)),
                    rowHeight = null,
                    wide = true
                )
                i++
                continue
            }
            if (card.width == CardWidth.Full) {
                rows += fullRow(cards, def, i)
                i++
                continue
            }
            val next = cards.getOrNull(i + 1)?.let { find(it.key) }
            val canPair = next != null &&
                next.size != CardSize.Wide &&
                cards[i + 1].width != CardWidth.Full
            if (canPair) {
                val defs = listOf(def, next!!)
                val items = listOf(card, cards[i + 1])
                rows += halfRow(items, defs, listOf(i, i + 1))
                i += 2
            } else {
                if (card.width == CardWidth.Auto) {
                    rows += fullRow(cards, def, i)
                } else {
                    // 手动窄且独占一行：保持半宽，右侧留空
                    rows += halfRow(listOf(card), listOf(def), listOf(i))
                }
                i++
            }
        }
        return rows
    }

    private fun fullRow(cards: List<LayoutCard>, def: CardDef, index: Int): CardGridRowPlan {
        val card = cards[index]
        return if (card.height == CardHeight.Auto) {
            // 全宽 KPI 合并第二、三行后只需两行高度，自适应高度直接落到低档
            val natural = CardCatalog.effectiveNaturalHeight(def, CardWidth.Full)
            CardGridRowPlan(
                cells = listOf(CardGridCellPlan(index, CardWidth.Full, natural, natural)),
                rowHeight = natural,
                wide = false
            )
        } else {
            val content = contentMode(card.height)
            CardGridRowPlan(
                cells = listOf(CardGridCellPlan(index, CardWidth.Full, card.height, content)),
                rowHeight = card.height,
                wide = false
            )
        }
    }

    private fun halfRow(
        cards: List<LayoutCard>,
        defs: List<CardDef>,
        indices: List<Int>
    ): CardGridRowPlan {
        val desired = cards.mapIndexed { idx, card ->
            if (card.height == CardHeight.Auto) CardCatalog.naturalHeight(defs[idx]) else card.height
        }
        val rowHeight = desired.maxByOrNull { heightRank(it) } ?: CardHeight.Low
        val cells = cards.mapIndexed { idx, card ->
            val natural = CardCatalog.naturalHeight(defs[idx])
            if (card.height == CardHeight.Auto) {
                CardGridCellPlan(indices[idx], CardWidth.Half, rowHeight, natural)
            } else {
                CardGridCellPlan(indices[idx], CardWidth.Half, card.height, contentMode(card.height))
            }
        }
        return CardGridRowPlan(cells = cells, rowHeight = rowHeight, wide = false)
    }

    /** 展示档位：超高（停车地图双倍高度）按 3 行内容布局 */
    private fun contentMode(height: CardHeight): CardHeight =
        if (height == CardHeight.Low) CardHeight.Low else CardHeight.High

    private fun heightRank(height: CardHeight): Int = when (height) {
        CardHeight.Auto, CardHeight.Low -> 0
        CardHeight.High -> 1
        CardHeight.Tall -> 2
    }
}
