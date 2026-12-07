package com.example

import com.example.data.BeverageLogEntity
import com.example.viewmodel.BeverageBalance
import com.example.viewmodel.BeverageBalanceSupport
import org.junit.Assert.assertEquals
import org.junit.Test

class BeverageBalanceSupportTest {
    private fun log(type: String, amount: Int) = BeverageLogEntity(date = "2026-12-07", type = type, amountMl = amount)

    @Test fun dailySplitKeepsTotalsAndDoesNotCountZeroSodaAsWater() {
        val rows = listOf(log(" WODA ", 250), log("Woda niegazowana", 250), log("Napój zero", 330),
            log("Kawa", 150), log("Stary wpis", 200))
        val balance = BeverageBalanceSupport.current(rows)
        assertEquals(BeverageBalance(waterMl = 500, otherMl = 480, unknownMl = 200), balance)
        assertEquals(1180, balance.totalMl)
    }

    @Test fun missingLegacyDetailKeepsUncategorizedRemainderAndPreservesReportedTotal() {
        assertEquals(BeverageBalance(unknownMl = 1800), BeverageBalanceSupport.archived(1800, emptyList()))
        val withPartialDescription = BeverageBalanceSupport.archived(1000, listOf(log("Herbata", 200), log("Woda", 300)))
        assertEquals(BeverageBalance(300, 200, 500), withPartialDescription)
        assertEquals(1000, withPartialDescription.totalMl)
        assertEquals(BeverageBalance(unknownMl = 100), BeverageBalanceSupport.archived(100, listOf(log("Woda", 200))))
    }
}
