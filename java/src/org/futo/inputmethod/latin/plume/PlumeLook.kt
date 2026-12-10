package org.futo.inputmethod.latin.plume

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import org.futo.inputmethod.latin.uix.Action
import org.futo.inputmethod.latin.uix.SettingsKey
import org.futo.inputmethod.latin.uix.actions.KeyboardModeAction
import org.futo.inputmethod.latin.uix.actions.SwitchLanguageAction
import org.futo.inputmethod.latin.uix.actions.ThemeAction
import org.futo.inputmethod.latin.uix.getSettingBlocking

/**
 * Plume : verrou d'apparence. Quand il est mis, rien de ce qu'on touche SUR le clavier ne peut en
 * changer l'apparence ni la disposition (thème, taille, modes une main / flottant / scindé,
 * rangée d'actions dépliée ou non, disposition de la barre d'actions, passage à un autre clavier).
 * Les réglages de l'application restent le seul chemin : le verrou s'y met et s'y enlève, et
 * l'écran « Taille et modes du clavier » des réglages continue de fonctionner.
 *
 * Tout ce qui est bloqué passe par ici : une nouvelle façon de changer l'apparence depuis le
 * clavier doit consulter [isLocked] (ou UixManager.plumeLookLocked, qui exclut l'écran « Taille »).
 */
object PlumeLook {
    val LockSetting = SettingsKey(booleanPreferencesKey("plume_lock_look"), false)

    /** Actions qui ne servent qu'à changer l'apparence ou la disposition du clavier. */
    val lookActions: Set<Action>
        get() = setOf(ThemeAction, KeyboardModeAction)

    @JvmStatic
    fun isLocked(context: Context): Boolean = context.getSettingBlocking(LockSetting)

    fun isLookAction(action: Action): Boolean = action in lookActions

    /**
     * Une seule langue au clavier : rien de ce qu'on touche SUR le clavier ne change de langue.
     * Le bouton rond « EN » / « FR » disparaît, le glissement sur la barre d'espace ne bascule
     * plus, la liste des langues (appui long) ne s'ouvre plus, et la barre ne propose plus de
     * « passer en anglais ». La langue se choisit dans les réglages. Un seul réglage, parce que
     * masquer le bouton en laissant le glissement ouvert ne protège de rien.
     *
     * Tout passe par ici : une nouvelle façon de changer de langue depuis le clavier doit
     * consulter [oneLanguage] (Subtypes.switchToNextLanguage le fait déjà pour toutes les bascules).
     */
    val OneLanguageSetting = SettingsKey(booleanPreferencesKey("plume_one_language"), false)

    @JvmStatic
    fun oneLanguage(context: Context): Boolean = context.getSettingBlocking(OneLanguageSetting)

    /**
     * Les actions à montrer sur le clavier : sous verrou, celles d'apparence disparaissent ; avec
     * une seule langue, celle qui en change.
     */
    fun visibleActions(actions: List<Action>, locked: Boolean, oneLanguage: Boolean = false): List<Action> =
        actions.filter { !(locked && isLookAction(it)) && !(oneLanguage && it == SwitchLanguageAction) }
}
