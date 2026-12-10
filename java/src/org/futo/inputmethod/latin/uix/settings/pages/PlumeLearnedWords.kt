package org.futo.inputmethod.latin.uix.settings.pages

import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.plume.PlumeLanguageHint
import org.futo.inputmethod.latin.plume.PlumeVocab
import org.futo.inputmethod.latin.uix.settings.ScreenTitle
import org.futo.inputmethod.latin.uix.settings.ScrollableList
import org.futo.inputmethod.latin.uix.settings.SectionHeader
import org.futo.inputmethod.latin.uix.settings.SettingItem
import org.futo.inputmethod.latin.uix.settings.Tip
import java.util.Locale

/**
 * Plume : « Mots appris » — les mots absents du dictionnaire que le clavier a retenus
 * (troisième validation), lus dans plume_vocab.tsv. « Oublier » les retire de l'historique
 * (file vidée par le clavier à sa prochaine ouverture) sans les mettre en liste noire.
 *
 * 2.1.6 : les mots validés une ou deux fois sont listés « en cours d'apprentissage », pour que
 * l'on voie ce que le clavier a compté ; les mots appris qui appartiennent à l'autre langue
 * installée (appris avant la 2.1.6) sont signalés et s'oublient d'un seul geste.
 */
@Composable
fun LearnedWordsScreen(navController: NavHostController = rememberNavController()) {
    val context = LocalContext.current
    var entries by remember { mutableStateOf<List<PlumeVocab.Entry>?>(null) }
    var pending by remember { mutableStateOf<List<PlumeVocab.Entry>>(emptyList()) }
    var foreign by remember { mutableStateOf<Map<PlumeVocab.Entry, Locale>>(emptyMap()) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            PlumeVocab.ensureLoaded(context.applicationContext)
            val learned = PlumeVocab.learnedEntries()
            val other = PlumeLanguageHint.wordsOfOtherLanguage(context.applicationContext, learned)
            val waiting = PlumeVocab.pendingEntries()
            withContext(Dispatchers.Main) { entries = learned; foreign = other; pending = waiting }
        }
    }
    val uiLocale = context.resources.configuration.locales[0]
    ScrollableList {
        ScreenTitle(stringResource(R.string.plume_learned_words), showBack = true, navController)
        Tip(stringResource(R.string.plume_learned_words_tip))
        val list = entries ?: return@ScrollableList
        if (list.isEmpty() && pending.isEmpty()) {
            Tip(stringResource(R.string.plume_learned_words_none))
        }
        val foreignNow = list.filter { it in foreign }
        if (foreignNow.isNotEmpty()) {
            SettingItem(
                title = pluralStringResource(R.plurals.plume_learned_words_foreign_forget, foreignNow.size, foreignNow.size),
                subtitle = stringResource(R.string.plume_learned_words_foreign_hint),
                onClick = {
                    foreignNow.forEach { PlumeVocab.requestForget(it) }
                    entries = list.filter { it !in foreign }
                }
            ) {
                Icon(Icons.Default.Clear, contentDescription = null)
            }
        }
        list.forEach { entry ->
            val otherLanguage = foreign[entry]?.let { " · " + it.getDisplayLanguage(uiLocale) } ?: ""
            SettingItem(
                title = entry.word,
                subtitle = pluralStringResource(R.plurals.plume_learned_words_count, entry.count, entry.count)
                        + " · " + entry.lang + otherLanguage,
            ) {
                // Le contenu de SettingItem est une Box : sans Row, ★ et ✕ se superposaient (vu sur l'émulateur, 2.1.6)
                Row {
                    // Plume 2.1.0 : « Garder pour de bon » → dictionnaire personnel (permanent), retiré des mots appris
                    IconButton(onClick = {
                        org.futo.inputmethod.latin.plume.PlumeWordListImport.keepForGood(context, entry.word, entry.lang)
                        PlumeVocab.requestForget(entry)
                        entries = list.filter { it != entry }
                    }) {
                        Icon(Icons.Default.Star, contentDescription = stringResource(R.string.plume_learned_words_keep))
                    }
                    IconButton(onClick = {
                        PlumeVocab.requestForget(entry)
                        entries = list.filter { it != entry }
                    }) {
                        Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.plume_learned_words_forget))
                    }
                }
            }
        }
        if (pending.isNotEmpty()) {
            SectionHeader(stringResource(R.string.plume_learned_words_pending))
            pending.forEach { entry ->
                SettingItem(
                    title = entry.word,
                    subtitle = pluralStringResource(R.plurals.plume_learned_words_pending_count, entry.count,
                            entry.count, PlumeVocab.LEARN_AT) + " · " + entry.lang,
                ) {
                    IconButton(onClick = {
                        PlumeVocab.requestForget(entry)
                        pending = pending.filter { it != entry }
                    }) {
                        Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.plume_learned_words_pending_drop))
                    }
                }
            }
        }
    }
}
