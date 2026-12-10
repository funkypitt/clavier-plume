package org.futo.inputmethod.latin.plume

import org.futo.inputmethod.latin.SuggestedWords.SuggestedWordInfo
import java.text.Normalizer
import java.util.Locale

/**
 * Mots composés à trait d'union (2.2.1 : « Aix-en-Provence » n'était jamais proposé).
 * Le trait d'union est un séparateur : le clavier voit « tir », puis « federal », et corrige chaque morceau
 * seul (« provence »), sans jamais regarder l'entrée « Aix-en-Provence » du dictionnaire. Ici, au moment où le
 * dernier morceau est validé, on relit toute la chaîne tapée (« aix-en-provence ») : si le dictionnaire a une
 * entrée composée qui ne diffère d'elle que par les majuscules et les accents, c'est elle qui s'écrit.
 * Rien d'autre ne change : une chaîne déjà valable telle quelle (« rond-point »), une chaîne sans entrée
 * (« tir-au-vol ») ou une faute de lettre gardent le comportement d'avant.
 */
object PlumeCompound {
    private const val MAX_LENGTH = 48
    private const val MAX_PARTS = 4

    @JvmStatic
    fun skeleton(s: String): String =
        Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }

    /**
     * La chaîne composée en cours (« aix-en-provence ») quand le mot [typed] suit « lettres- » dans [before]
     * (texte avant le curseur, mot en cours compris) ; null sinon.
     */
    @JvmStatic
    fun typedCompound(before: CharSequence?, typed: String?): String? {
        if (before == null || typed.isNullOrEmpty()) return null
        if (!typed.all { it.isLetter() }) return null
        val b = before.toString()
        if (!b.endsWith(typed)) return null
        val wordStart = b.length - typed.length
        if (wordStart < 2 || b[wordStart - 1] != '-') return null
        var start = wordStart
        while (start > 0 && (b[start - 1].isLetter() || b[start - 1] == '-')) start--
        val chain = b.substring(start)
        if (chain.length > MAX_LENGTH) return null
        // ni segment d'adresse, de chemin, de numéro ou d'identifiant (« a.b-c », « 12-bis », « x_y-z »)
        if (start > 0 && (b[start - 1].isDigit() || b[start - 1] in ".@/\\_:#&=+")) return null
        val parts = chain.split('-')
        if (parts.size < 2 || parts.size > MAX_PARTS) return null
        if (parts.any { p -> p.isEmpty() || p.count { it.isUpperCase() } > 1 }) return null   // « -- », « AIX-EN-PROVENCE »
        return chain
    }

    /**
     * L'entrée composée du dictionnaire qui a les mêmes lettres que [typed], aux majuscules et aux accents
     * près ; null s'il n'y en a pas ou si elle est identique à la frappe.
     */
    @JvmStatic
    fun choose(typed: String, candidates: Iterable<SuggestedWordInfo>): String? {
        val target = skeleton(typed)
        val hyphens = typed.count { it == '-' }
        var best: SuggestedWordInfo? = null
        for (c in candidates) {
            val w = c.mWord ?: continue
            if (w.count { it == '-' } != hyphens || skeleton(w) != target) continue
            if (best == null || c.mScore > best.mScore) best = c
        }
        var word = best?.mWord ?: return null
        if (typed[0].isUpperCase() && word[0].isLowerCase()) {
            word = word.substring(0, 1).uppercase(Locale.ROOT) + word.substring(1)
        }
        return if (word == typed) null else word
    }
}
