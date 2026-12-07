package com.example.viewmodel

import com.example.data.BeverageLogEntity
import java.util.Locale

internal enum class BeverageKind { WATER, OTHER, UNKNOWN }
internal data class BeverageSaveFeedback(val date: String, val amountMl: Int)
internal data class BeverageBalance(val waterMl: Int = 0, val otherMl: Int = 0, val unknownMl: Int = 0) {
    val totalMl: Int get() = waterMl + otherMl + unknownMl
}

internal object BeverageBalanceSupport {
    private val water = setOf("woda", "woda gazowana", "woda niegazowana", "water", "sparkling water", "still water")
    private val other = setOf("kawa", "herbata", "napój zero", "zioła / napar", "sok", "mleko", "kefir",
        "napój izotoniczny", "coffee", "tea", "juice", "milk")

    fun kind(type: String): BeverageKind = when (type.trim().lowercase(Locale.ROOT)) {
        in water -> BeverageKind.WATER
        in other -> BeverageKind.OTHER
        else -> BeverageKind.UNKNOWN
    }

    fun current(logs: List<BeverageLogEntity>): BeverageBalance {
        fun total(category: BeverageKind) = logs.sumOf {
            if (kind(it.type) == category) it.amountMl.coerceAtLeast(0).toLong() else 0L
        }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val w = total(BeverageKind.WATER)
        val o = total(BeverageKind.OTHER).coerceAtMost(Int.MAX_VALUE - w)
        return BeverageBalance(w, o, total(BeverageKind.UNKNOWN).coerceAtMost(Int.MAX_VALUE - w - o))
    }

    /** Day snapshots remain authoritative; do not invent a split from missing or contradictory details. */
    fun archived(totalMl: Int, logs: List<BeverageLogEntity>): BeverageBalance {
        val saved = totalMl.coerceAtLeast(0)
        val known = current(logs)
        if (known.totalMl > saved) return BeverageBalance(unknownMl = saved)
        return known.copy(unknownMl = saved - known.waterMl - known.otherMl)
    }
}
