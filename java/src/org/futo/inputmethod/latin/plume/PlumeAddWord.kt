package org.futo.inputmethod.latin.plume

import android.content.Context
import android.provider.UserDictionary
import android.util.Log
import org.futo.inputmethod.latin.DictionaryFacilitator
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.SuggestedWords
import org.futo.inputmethod.latin.SuggestedWords.SuggestedWordInfo
import java.util.Locale
import java.util.concurrent.Executors

/**
 * « ＋ Ajouter » (2.3.0) : ajouter un mot au dictionnaire personnel depuis le clavier, d'un toucher.
 *
 * Juste après la validation d'un mot que le clavier ne connaît pas (espace, mot choisi entre guillemets,
 * correction annulée), la barre de suggestions commence par « ＋ Ajouter Vrabenko ». Un toucher met le mot
 * au dictionnaire personnel d'Android (permanent, même endroit que « Garder pour de bon ») et la barre
 * répond « ✓ Vrabenko ajouté · Annuler ». Ne pas y toucher ne change rien : le mot reste compté pour la
 * troisième validation, comme avant.
 *
 * En tête de phrase la majuscule peut venir du clavier : les deux formes sont alors proposées
 * (« ＋ Ajouter Vrabenko » et « ＋ vrabenko »). Un mot composé à trait d'union absent du dictionnaire
 * (« Val-Fleuri ») est proposé en entier, sauf si sa suite est un pronom (« donne-moi », « celui-là »).
 *
 * Jamais proposé : champs sensibles ou sans apprentissage, segments d'adresse, mots à chiffres, mots de
 * l'autre langue installée, mots déjà appris par le clavier, saisie par glissement.
 */
object PlumeAddWord {
    private const val TAG = "PlumeAddWord"
    private const val FREQUENCY = 250          // comme PlumeWordListImport : dictionnaire personnel Android, 1..255
    private const val MAX_LENGTH = 48

    /** Fins de trait d'union qui ne font pas un mot à retenir (« dis-moi », « vas-y », « celui-là », « moi-même »). */
    private val CLITICS = setOf(
        "je", "tu", "il", "elle", "on", "nous", "vous", "ils", "elles", "ce", "t",
        "moi", "toi", "le", "la", "les", "lui", "leur", "y", "en", "là", "ci", "même", "mêmes"
    )

    /** [words] : formes proposées, la première en grand ; [anchor] : le mot tel qu'il est écrit dans le champ. */
    data class Offer(val words: List<String>, val anchor: String, val lang: String)
    private data class Added(val word: String, val anchor: String, val lang: String, val from: Offer)

    @Volatile private var offer: Offer? = null
    @Volatile private var added: Added? = null
    /** Libellés affichés → mot à ajouter ; un libellé ne s'écrit jamais dans le champ (cf. PlumeLanguageHint). */
    @Volatile private var addLabels: Map<String, String> = emptyMap()
    @Volatile private var undoLabel: String? = null
    /** Dernier mot ajouté : s'il est encore en cours de frappe, l'espace ne doit pas le corriger. */
    @Volatile private var lastAdded: String? = null

    @JvmStatic
    fun justAdded(typed: String?): Boolean = typed != null && lastAdded != null && normalize(typed) == lastAdded

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "PlumeAddWord").apply { isDaemon = true }
    }

    private fun normalize(s: CharSequence) = s.toString().replace('’', '\'')

    /** Un mot qu'on peut proposer d'ajouter : des lettres, avec apostrophes ou traits d'union à l'intérieur. */
    @JvmStatic
    fun eligible(word: String): Boolean {
        if (word.length < 2 || word.length > MAX_LENGTH) return false
        if (!word.first().isLetter() || !word.last().isLetter()) return false
        if (word.count { it.isLetter() } < 2) return false
        return word.all { it.isLetter() || it == '\'' || it == '-' }
    }

    /**
     * Le mot composé qui se termine par [last] à la fin de [before] (« … au Val-Fleuri »), s'il mérite
     * d'être proposé ; null pour un mot simple, une adresse, ou une suite pronominale.
     */
    @JvmStatic
    fun compound(before: CharSequence?, last: String): String? {
        val chain = PlumeCompound.typedCompound(before, last) ?: return null
        val parts = chain.split('-')
        // seul le dernier morceau compte : « Aix-en-Provence », « Yverdon-les-Bains » sont des noms à retenir
        if (parts.last().lowercase(Locale.ROOT) in CLITICS) return null
        if (parts.first().length < 2 || parts.last().length < 2) return null
        return chain
    }

    /** Vrai si [before] (texte avant le curseur) se termine par [anchor], suivi au plus d'espaces et de ponctuation. */
    @JvmStatic
    fun anchored(before: CharSequence?, anchor: String): Boolean {
        if (before == null) return false
        val b = normalize(before)
        var end = b.length
        var skipped = 0
        while (end > 0 && !b[end - 1].isLetterOrDigit() && skipped < 4) { end--; skipped++ }
        if (end < anchor.length || !b.regionMatches(end - anchor.length, anchor, 0, anchor.length)) return false
        val start = end - anchor.length
        return start == 0 || !(b[start - 1].isLetterOrDigit() || b[start - 1] == '-')
    }

    /** [before] coupé juste après [word] (une espace ou un signe peuvent déjà le suivre). */
    private fun upToWord(before: CharSequence?, word: String): String? {
        val b = normalize(before ?: return null)
        val at = b.lastIndexOf(word)
        if (at < 0) return null
        val tail = b.substring(at + word.length)
        if (tail.length > 3 || tail.any { it.isLetterOrDigit() || it == '-' }) return null
        return b.substring(0, at + word.length)
    }

    private fun known(word: String, locale: Locale, facilitator: DictionaryFacilitator): Boolean {
        if (facilitator.isInShippedDictionary(word)) return true
        val lower = word.lowercase(locale)
        return lower != word && facilitator.isInShippedDictionary(lower)
    }

    /**
     * Un mot vient d'être validé. [before] est le texte avant le curseur, mot compris ; [blocked] est vrai
     * quand rien ne doit être proposé (champ sensible, sans apprentissage, adresse, glissement).
     */
    @JvmStatic
    fun onWordCommitted(context: Context, committed: CharSequence?, autoCapitalized: Boolean, locale: Locale?,
                        facilitator: DictionaryFacilitator, before: CharSequence?, blocked: Boolean) {
        offer = null; added = null; lastAdded = null
        if (blocked || committed == null || locale == null) return
        try {
            val word = normalize(committed).trim()
            if (!eligible(word)) return
            val lang = locale.language

            // mot composé : « Val-Fleuri » en entier plutôt que son dernier morceau
            if (!word.contains('-')) {
                val chain = compound(upToWord(before, word), word)
                if (chain != null) {
                    if (!known(chain, locale, facilitator) && !PlumeVocab.isLearned(chain, locale)) {
                        offer = Offer(listOf(chain), chain, lang)
                    }
                    return
                }
            }

            if (known(word, locale, facilitator)) return
            val lower = word.lowercase(locale)
            if (PlumeVocab.isLearned(word, locale) || PlumeVocab.isLearned(lower, locale)) return
            if (PlumeLanguageHint.isOtherLanguageWord(context, word, locale, facilitator)) return
            val forms = if (autoCapitalized && lower != word) listOf(word, lower) else listOf(word)
            offer = Offer(forms, word, lang)
        } catch (e: Exception) {
            Log.w(TAG, "offer", e)
        }
    }

    @JvmStatic
    fun onStartInput() { offer = null; added = null }

    private fun chip(label: String, kind: Int) = SuggestedWordInfo(label, "", Int.MAX_VALUE, kind,
        null, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE)

    /** Les boutons en tête de barre, entre deux mots seulement et tant que le curseur suit le mot. */
    @JvmStatic
    fun inject(words: SuggestedWords?, context: Context, before: CharSequence?, composing: Boolean): SuggestedWords? {
        if (composing) return words
        val chips = ArrayList<SuggestedWordInfo>()
        val done = added
        val pending = offer
        if (done != null && anchored(before, done.anchor)) {
            val label = context.getString(R.string.plume_add_word_done, done.word)
            undoLabel = label
            chips.add(chip(label, SuggestedWordInfo.KIND_PLUME_ADD_UNDO))
        } else if (pending != null && anchored(before, pending.anchor)) {
            val labels = LinkedHashMap<String, String>()
            pending.words.forEachIndexed { i, w ->
                val label = if (i == 0) context.getString(R.string.plume_add_word_chip, w)
                            else context.getString(R.string.plume_add_word_chip_other, w)
                labels[label] = w
                chips.add(chip(label, SuggestedWordInfo.KIND_PLUME_ADD_WORD))
            }
            addLabels = labels
        }
        if (chips.isEmpty()) return words
        if (words != null && !words.isPunctuationSuggestions) for (i in 0 until words.size()) chips.add(words.getInfo(i))
        return SuggestedWords(chips, words?.mRawSuggestions, null, false, false, false,
            words?.mInputStyle ?: SuggestedWords.INPUT_STYLE_PREDICTION,
            words?.mSequenceNumber ?: SuggestedWords.NOT_A_SEQUENCE_NUMBER)
    }

    /** Vrai si [info] est l'un de nos boutons (par son genre ou par son libellé). */
    @JvmStatic
    fun isChip(info: SuggestedWordInfo?): Boolean {
        if (info == null) return false
        return info.isKindOf(SuggestedWordInfo.KIND_PLUME_ADD_WORD)
                || info.isKindOf(SuggestedWordInfo.KIND_PLUME_ADD_UNDO)
                || isLabel(info.mWord)
    }

    /** Vrai si [text] est le libellé d'un de nos boutons : il ne doit jamais finir dans le champ. */
    @JvmStatic
    fun isLabel(text: CharSequence?): Boolean {
        val t = text?.toString() ?: return false
        return t == undoLabel || addLabels.containsKey(t)
    }

    /** Les boutons larges de la barre (« ＋ Ajouter … », « ✓ … ajouté · Annuler »), pas la seconde forme. */
    @JvmStatic
    fun isWide(info: SuggestedWordInfo?): Boolean {
        val t = info?.mWord ?: return false
        return t == undoLabel || addLabels.keys.firstOrNull() == t
    }

    /** Toucher sur l'un de nos boutons : ajoute le mot, ou annule l'ajout. Rien ne s'écrit dans le champ. */
    @JvmStatic
    fun onPicked(context: Context, label: CharSequence?) {
        val t = label?.toString() ?: return
        val done = added
        if (done != null && t == undoLabel) {
            remove(context, done.word, done.lang)
            added = null; offer = done.from; lastAdded = null
            return
        }
        val pending = offer ?: return
        val word = addLabels[t] ?: return
        add(context, word, Locale(pending.lang))
        offer = null
        added = Added(word, pending.anchor, pending.lang, pending)
    }

    /** Vrai si l'appui long sur [word] peut proposer « Ajouter au dictionnaire ». */
    @JvmStatic
    fun canAdd(word: String?, locale: Locale?, facilitator: DictionaryFacilitator?): Boolean {
        if (word == null || locale == null || facilitator == null) return false
        val w = normalize(word)
        return eligible(w) && !known(w, locale, facilitator)
    }

    /** Met [word] au dictionnaire personnel (permanent) ; le clavier le relit de lui-même. */
    @JvmStatic
    fun add(context: Context, word: String, locale: Locale) {
        val w = normalize(word)
        val app = context.applicationContext
        lastAdded = w
        PlumeVocab.settle(w, locale)
        executor.execute {
            try {
                // pas de doublon : la même entrée (mot, langue) est d'abord retirée
                app.contentResolver.delete(UserDictionary.Words.CONTENT_URI,
                    UserDictionary.Words.WORD + " = ? AND " + UserDictionary.Words.LOCALE + " = ?",
                    arrayOf(w, Locale(locale.language).toString()))
                UserDictionary.Words.addWord(app, w, FREQUENCY, null, Locale(locale.language))
            } catch (e: Exception) {
                Log.w(TAG, "add", e)
            }
        }
    }

    private fun remove(context: Context, word: String, lang: String) {
        val app = context.applicationContext
        executor.execute {
            try {
                app.contentResolver.delete(UserDictionary.Words.CONTENT_URI,
                    UserDictionary.Words.WORD + " = ? AND " + UserDictionary.Words.LOCALE + " = ?",
                    arrayOf(word, Locale(lang).toString()))
            } catch (e: Exception) {
                Log.w(TAG, "remove", e)
            }
        }
    }
}
