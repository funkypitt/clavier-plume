package org.futo.inputmethod.latin.plume

import androidx.test.filters.SmallTest
import androidx.test.runner.AndroidJUnit4
import org.junit.Assert
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class PlumeAddWordTests {
    @Test
    fun eligibleWords() {
        Assert.assertTrue(PlumeAddWord.eligible("Vrabenko"))
        Assert.assertTrue(PlumeAddWord.eligible("Val-Fleuri"))
        Assert.assertTrue(PlumeAddWord.eligible("aujourd'hui"))
        Assert.assertFalse(PlumeAddWord.eligible("a"))
        Assert.assertFalse(PlumeAddWord.eligible("pce2"))
        Assert.assertFalse(PlumeAddWord.eligible("l'"))
        Assert.assertFalse(PlumeAddWord.eligible("-moi"))
        Assert.assertFalse(PlumeAddWord.eligible("a.b"))
    }

    @Test
    fun compoundIsOfferedWhole() {
        Assert.assertEquals("Val-Fleuri", PlumeAddWord.compound("rendez-vous au Val-Fleuri", "Fleuri"))
        Assert.assertEquals("Aix-en-Provence", PlumeAddWord.compound("Aix-en-Provence", "Provence"))
        Assert.assertEquals("Yverdon-les-Bains", PlumeAddWord.compound("à Yverdon-les-Bains", "Bains"))
        Assert.assertNull(PlumeAddWord.compound("au Val Fleuri", "Fleuri"))
    }

    @Test
    fun pronounTailsAreNotCompounds() {
        Assert.assertNull(PlumeAddWord.compound("donne-moi", "moi"))
        Assert.assertNull(PlumeAddWord.compound("celui-là", "là"))
        Assert.assertNull(PlumeAddWord.compound("dites-le-lui", "lui"))
        Assert.assertNull(PlumeAddWord.compound("vas-y", "y"))
        Assert.assertNull(PlumeAddWord.compound("allez-vous-en", "en"))
        Assert.assertNull(PlumeAddWord.compound("y a-t-il", "il"))
    }

    @Test
    fun addressesAreNotCompounds() {
        Assert.assertNull(PlumeAddWord.compound("www.mon-site", "site"))
        Assert.assertNull(PlumeAddWord.compound("12-bis", "bis"))
    }

    @Test
    fun anchoredOnlyRightAfterTheWord() {
        Assert.assertTrue(PlumeAddWord.anchored("voici Vrabenko", "Vrabenko"))
        Assert.assertTrue(PlumeAddWord.anchored("voici Vrabenko ", "Vrabenko"))
        Assert.assertTrue(PlumeAddWord.anchored("voici Vrabenko ? ", "Vrabenko"))
        Assert.assertTrue(PlumeAddWord.anchored("l’Vrabenko ", "Vrabenko"))
        Assert.assertFalse(PlumeAddWord.anchored("voici Vrabenko et", "Vrabenko"))
        Assert.assertFalse(PlumeAddWord.anchored("voici", "Vrabenko"))
        Assert.assertFalse(PlumeAddWord.anchored("Saint-Vrabenko ", "Vrabenko"))
        Assert.assertFalse(PlumeAddWord.anchored(null, "Vrabenko"))
    }
}
