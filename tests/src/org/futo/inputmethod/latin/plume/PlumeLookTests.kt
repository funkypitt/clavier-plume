package org.futo.inputmethod.latin.plume

import androidx.test.filters.SmallTest
import androidx.test.runner.AndroidJUnit4
import org.futo.inputmethod.latin.uix.actions.ActionCategory
import org.futo.inputmethod.latin.uix.actions.clipboard.ClipboardHistoryAction
import org.futo.inputmethod.latin.uix.actions.DefaultActionSettings
import org.futo.inputmethod.latin.uix.actions.EmojiAction
import org.futo.inputmethod.latin.uix.actions.KeyboardModeAction
import org.futo.inputmethod.latin.uix.actions.SwitchLanguageAction
import org.futo.inputmethod.latin.uix.actions.ThemeAction
import org.futo.inputmethod.latin.uix.actions.UndoAction
import org.futo.inputmethod.latin.uix.actions.VoiceInputAction
import org.futo.inputmethod.latin.uix.actions.ensureWellFormed
import org.futo.inputmethod.latin.uix.actions.flattenToActionEditorItems
import org.futo.inputmethod.latin.uix.actions.toActionMap
import org.junit.Assert
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class PlumeLookTests {
    private fun defaults() = DefaultActionSettings.flattenToActionEditorItems().ensureWellFormed().toActionMap()

    @Test
    fun unlockedShowsEveryAction() {
        val actions = listOf(UndoAction, ThemeAction, ClipboardHistoryAction, KeyboardModeAction)
        Assert.assertEquals(actions, PlumeLook.visibleActions(actions, locked = false))
    }

    @Test
    fun lockedHidesOnlyTheLookActions() {
        val actions = listOf(UndoAction, ThemeAction, ClipboardHistoryAction, KeyboardModeAction,
            EmojiAction, VoiceInputAction, SwitchLanguageAction)
        Assert.assertEquals(
            listOf(UndoAction, ClipboardHistoryAction, EmojiAction, VoiceInputAction, SwitchLanguageAction),
            PlumeLook.visibleActions(actions, locked = true)
        )
    }

    @Test
    fun oneLanguageHidesOnlyTheLanguageSwitch() {
        val actions = listOf(UndoAction, SwitchLanguageAction, VoiceInputAction, ThemeAction)
        Assert.assertEquals(listOf(UndoAction, VoiceInputAction, ThemeAction), PlumeLook.visibleActions(actions, locked = false, oneLanguage = true))
        Assert.assertEquals(listOf(UndoAction, VoiceInputAction), PlumeLook.visibleActions(actions, locked = true, oneLanguage = true))
        Assert.assertEquals(actions, PlumeLook.visibleActions(actions, locked = false, oneLanguage = false))
    }

    @Test
    fun theLanguageSwitchIsOneOfTheRoundButtonsByDefault() {
        Assert.assertTrue(defaults()[ActionCategory.PinnedKey]!!.contains(SwitchLanguageAction))
        Assert.assertEquals(listOf(VoiceInputAction),
            PlumeLook.visibleActions(defaults()[ActionCategory.PinnedKey]!!, locked = false, oneLanguage = true))
    }
}
