package org.futo.inputmethod.latin.plume

import android.content.Context
import org.futo.inputmethod.latin.Dictionary
import org.futo.inputmethod.latin.DictionaryFacilitator
import org.futo.inputmethod.latin.DictionaryFactory
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.SuggestedWords
import org.futo.inputmethod.latin.SuggestedWords.SuggestedWordInfo
import org.futo.inputmethod.latin.Subtypes
import java.util.Locale

/**
 * Indice de langue (2.1.0, décision de l'utilisateur du 2026-09-15) : après trois mots consécutifs
 * connus de l'autre langue et inconnus de la langue active, la barre propose « Passer en anglais ? » ;
 * un tap bascule la langue (même geste que la touche EN/FR). Pas de clignotement, pas de bascule
 * automatique. Après un refus (on continue d'écrire), silence pendant vingt mots.
 *
 * En mode « une langue à la fois » l'autre dictionnaire n'est pas chargé par le moteur : on en ouvre
 * une copie en lecture seule, uniquement pour dire si un mot lui appartient.
 */
object PlumeLanguageHint {
    private const val WORDS_NEEDED = 3
    private const val COOLDOWN_AFTER_DISMISS = 20
    private const val COOLDOWN_AFTER_SWITCH = 5

    private var run = 0
    private var cooldown = 0
    @Volatile private var armed = false
    @Volatile private var lastLabel: String? = null      // libellé injecté : un tap dessus, par quelque chemin, bascule et n'écrit rien
    private var otherLocale: Locale? = null
    @Volatile private var otherDict: Dictionary? = null
    private var loading = false

    /** L'autre langue installée (exactement deux langues), sinon null. */
    private fun otherLanguage(context: Context, active: Locale): Locale? {
        val keys = Subtypes.installedLanguageKeys(context)
        PlumeRules.installedLanguages = keys.map { Subtypes.getLocale(it).language }.toSet()
        if (keys.size != 2) return null
        return keys.map { Subtypes.getLocale(it) }.firstOrNull { it.language != active.language }
    }

    private fun ensureOtherDict(context: Context, locale: Locale) {
        if (otherLocale?.language == locale.language && (otherDict != null || loading)) return
        otherLocale = locale; otherDict = null; loading = true
        Thread {
            val d = try { DictionaryFactory.createMainDictionaryFromManager(context.applicationContext, locale) } catch (e: Exception) { null }
            synchronized(this) { if (otherLocale?.language == locale.language) otherDict = d; loading = false }
        }.start()
    }

    /** À chaque mot validé (hors URL, hors champ sensible). */
    @JvmStatic
    fun onWordCommitted(context: Context, word: String, active: Locale, facilitator: DictionaryFacilitator) {
        if (word.isEmpty() || !word.any { it.isLetter() } || word.any { it.isDigit() }) return
        if (PlumeLook.oneLanguage(context)) { reset(); return }      // une seule langue au clavier : rien à proposer
        val other = otherLanguage(context, active) ?: run { reset(); return }
        if (armed) { armed = false; cooldown = COOLDOWN_AFTER_DISMISS; run = 0 }   // proposé, pas pris
        if (cooldown > 0) { cooldown--; return }
        // « The » en début de phrase : la majuscule automatique ne doit pas rendre le mot inconnu
        val forms = listOf(word, word.lowercase(active)).distinct()
        val inActive = forms.any { facilitator.isValidWordInLocale(it, active) }
        val inOther = forms.any { facilitator.isValidWordInLocale(it, other) } || run {
            ensureOtherDict(context, other); forms.any { otherDict?.isValidWord(it) == true }
        }
        when {
            inActive -> run = 0                 // un mot de la langue active remet le compteur à zéro
            inOther -> run++                    // connu de l'autre langue seulement
            else -> Unit                        // inconnu des deux : neutre (faute de frappe, nom…)
        }
        if (run >= WORDS_NEEDED) armed = true
    }

    /**
     * 2.1.6 : vrai si [word] (ou sa minuscule) est un mot de l'autre langue installée et pas de la langue active.
     * Sert à ne pas apprendre « and » en français. En mode « une langue à la fois » l'autre dictionnaire s'ouvre
     * à la demande ; tant qu'il charge, la réponse est fausse (le mot attend alors sa validation suivante).
     */
    @JvmStatic
    fun isOtherLanguageWord(context: Context, word: String, active: Locale, facilitator: DictionaryFacilitator): Boolean {
        if (word.isEmpty()) return false
        val other = otherLanguage(context, active) ?: return false
        val forms = listOf(word, word.lowercase(active)).distinct()
        if (forms.any { facilitator.isValidWordInLocale(it, active) }) return false
        if (forms.any { facilitator.isValidWordInLocale(it, other) }) return true
        ensureOtherDict(context, other)
        return forms.any { otherDict?.isValidWord(it) == true }
    }

    /**
     * Écran « Mots appris » : parmi [entries], ceux qui appartiennent au dictionnaire de l'autre langue installée
     * (appris avant la 2.1.6), avec cette langue. Synchrone, ouvre les dictionnaires le temps de l'appel : à
     * appeler hors du fil principal.
     */
    @JvmStatic
    fun wordsOfOtherLanguage(context: Context, entries: List<PlumeVocab.Entry>): Map<PlumeVocab.Entry, Locale> {
        val keys = Subtypes.installedLanguageKeys(context)
        if (keys.size != 2) return emptyMap()
        val result = HashMap<PlumeVocab.Entry, Locale>()
        for (loc in keys.map { Subtypes.getLocale(it) }) {
            val candidates = entries.filter { it.lang != loc.language }
            if (candidates.isEmpty()) continue
            val dict = try { DictionaryFactory.createMainDictionaryFromManager(context.applicationContext, loc) } catch (e: Exception) { null } ?: continue
            try {
                for (e in candidates) if (dict.isValidWord(e.word) || dict.isValidWord(e.word.lowercase(loc))) result[e] = loc
            } finally {
                dict.close()
            }
        }
        return result
    }

    /** Le chip en tête de barre quand l'indice est armé. */
    @JvmStatic
    fun inject(words: SuggestedWords?, context: Context, active: Locale, composing: Boolean): SuggestedWords? {
        if (PlumeLook.oneLanguage(context)) return words
        if (!armed || composing) return words                   // entre deux mots seulement, comme le chip d'annulation
        val other = otherLanguage(context, active) ?: return words
        val ui = context.resources.configuration.locales[0]          // nom de la langue dans la langue de l'interface
        val label = context.getString(R.string.plume_hint_switch_language, other.getDisplayLanguage(ui))
        lastLabel = label
        val chip = SuggestedWordInfo(label, "", Int.MAX_VALUE, SuggestedWordInfo.KIND_PLUME_LANG_HINT,
            null, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE)
        val list = ArrayList<SuggestedWordInfo>(); list.add(chip)
        if (words != null && !words.isPunctuationSuggestions) for (i in 0 until words.size()) list.add(words.getInfo(i))
        return SuggestedWords(list, words?.mRawSuggestions, null, false, false, false,
            words?.mInputStyle ?: SuggestedWords.INPUT_STYLE_PREDICTION,
            words?.mSequenceNumber ?: SuggestedWords.NOT_A_SEQUENCE_NUMBER)
    }

    /** Tap sur le chip : bascule de langue (touche EN/FR). */
    @JvmStatic
    fun onPicked(context: Context) {
        Subtypes.switchToNextLanguage(context, 1)
        armed = false; run = 0; cooldown = COOLDOWN_AFTER_SWITCH
    }

    /** Vrai si [text] est le libellé du chip : il ne doit jamais finir dans le champ (bug du 2026-09-15 sur le téléphone). */
    @JvmStatic
    fun isLabel(text: CharSequence?): Boolean = text != null && lastLabel != null && text.toString() == lastLabel

    @JvmStatic
    fun onStartInput() { armed = false }

    private fun reset() { run = 0; armed = false }
}
