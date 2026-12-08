package com.example

import com.example.ui.components.CookingVoiceCommand
import com.example.ui.components.cookingVoiceCommand
import com.example.ui.components.cookingVoiceNextIndex
import org.junit.Assert.*
import org.junit.Test

class CookingVoiceTest {
    @Test fun recognizesOnlySupportedPolishCommands() {
        assertEquals(CookingVoiceCommand.NEXT, cookingVoiceCommand("  NASTĘPNY   KROK! "))
        assertEquals(CookingVoiceCommand.REPEAT, cookingVoiceCommand("Powtórz."))
        assertEquals(CookingVoiceCommand.INGREDIENTS, cookingVoiceCommand("Pokaż składniki"))
        assertNull(cookingVoiceCommand("nie przechodź do następnego kroku"))
        assertNull(cookingVoiceCommand("następny krok a potem gotowe"))
        assertNull(cookingVoiceCommand("Zatwierdź zamianę"))
        assertNull(cookingVoiceCommand("Gotowe"))
    }

    @Test fun nextCommandNeverFinishesOrWritesMeal() {
        assertEquals(1, cookingVoiceNextIndex(0, 3))
        assertEquals(2, cookingVoiceNextIndex(1, 3))
        assertNull(cookingVoiceNextIndex(2, 3))
        assertNull(cookingVoiceNextIndex(0, 1))
        assertNull(cookingVoiceNextIndex(-1, 0))
    }
}
