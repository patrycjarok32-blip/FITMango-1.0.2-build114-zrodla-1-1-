package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.LocalReducedMangoMotion
import com.example.ui.components.MangoTreeCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.MangoPremium6
import com.example.viewmodel.MangoTreeLevel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class MangoTreeCardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun illustratesTheOriginalGrowthMilestones() {
        assertEquals(
            listOf(MangoTreeLevel.SEED, MangoTreeLevel.SPROUT, MangoTreeLevel.YOUNG, MangoTreeLevel.FRUITING),
            listOf(4, 5, 14, 30).map { MangoPremium6.treeStage(it).level },
        )
    }

    @Test fun fruitingStageIsVisibleAndStaysStillWithReducedMotion() {
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    MangoTreeCard(MangoPremium6.treeStage(31))
                }
            }
        }
        compose.onNodeWithTag("premium6_mango_tree").assertExists()
        compose.onNodeWithText("Owocujące drzewko").assertExists()
        compose.onNodeWithTag("mango_tree_still").assertExists()
        compose.onNodeWithTag("mango_tree_moving").assertDoesNotExist()
        compose.onAllNodes(hasClickAction()).assertCountEquals(0)
    }

    @Test fun replayMovesBrieflyThenReturnsToStill() {
        compose.setContent { MojaDietaAiTheme { MangoTreeCard(MangoPremium6.treeStage(31)) } }
        compose.onNodeWithTag("mango_tree_still", useUnmergedTree = true).assertExists()
        compose.mainClock.autoAdvance = false
        compose.onNode(hasClickAction()).performClick()
        compose.mainClock.advanceTimeBy(160)
        compose.onNodeWithTag("mango_tree_moving", useUnmergedTree = true).assertExists()
        compose.mainClock.advanceTimeBy(1_100)
        compose.onNodeWithTag("mango_tree_still", useUnmergedTree = true).assertExists()
    }
}
