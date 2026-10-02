package org.futo.inputmethod.latin.utils;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.ContextWrapper;

import org.futo.inputmethod.latin.BuildConfig;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.Arrays;

/**
 * Plume : le journal des corrections (typo_log.jsonl) n'existe qu'en version privée.
 * En version publique : rien n'est écrit, le fichier d'une version antérieure est supprimé
 * au démarrage, et il n'entre ni dans l'export ni dans l'import de la configuration.
 */
public class TypoLoggerTest {
    @Rule
    public TemporaryFolder mFolder = new TemporaryFolder();

    private static String[] names(final File dir) {
        final String[] names = dir.list();
        Arrays.sort(names);
        return names;
    }

    private File dirWithOldJournal() throws Exception {
        final File dir = mFolder.newFolder("files");
        assertTrue(new File(dir, "typo_log.jsonl").createNewFile());
        assertTrue(new File(dir, "typo_log.jsonl.1").createNewFile());
        assertTrue(new File(dir, "plume_vocab.tsv").createNewFile());
        assertTrue(new File(dir, "main_fr.dict").createNewFile());
        return dir;
    }

    private static Context contextWithFilesDir(final File dir) {
        return new ContextWrapper(null) {
            @Override public File getExternalFilesDir(final String type) { return dir; }
            @Override public Context getApplicationContext() { return this; }
        };
    }

    @Test
    public void journalFilesAreRecognised() {
        assertTrue(TypoLogger.isJournalFile("typo_log.jsonl"));
        assertTrue(TypoLogger.isJournalFile("typo_log.jsonl.1"));
        assertFalse(TypoLogger.isJournalFile("plume_vocab.tsv"));
        assertFalse(TypoLogger.isJournalFile("main_fr.dict"));
        assertFalse(TypoLogger.isJournalFile(null));
    }

    @Test
    public void deleteRemovesTheJournalAndNothingElse() throws Exception {
        final File dir = dirWithOldJournal();
        TypoLogger.deleteJournalFiles(dir);
        assertArrayEquals(new String[] { "main_fr.dict", "plume_vocab.tsv" }, names(dir));
    }

    @Test
    public void deleteAcceptsAMissingFolder() {
        TypoLogger.deleteJournalFiles(null);
        TypoLogger.deleteJournalFiles(new File(mFolder.getRoot(), "absent"));
    }

    @Test
    public void onlyThePublicEditionKeepsTheJournalOutOfBackups() {
        assertEquals(BuildConfig.PLUME_PUBLIC, TypoLogger.isExcludedFromBackups("typo_log.jsonl"));
        assertEquals(BuildConfig.PLUME_PUBLIC, TypoLogger.isExcludedFromBackups("typo_log.jsonl.1"));
        assertFalse(TypoLogger.isExcludedFromBackups("plume_vocab.tsv"));
    }

    @Test
    public void publicEditionDeletesAnOldJournalAtStartAndWritesNothing() throws Exception {
        assumeTrue(BuildConfig.PLUME_PUBLIC);
        final File dir = dirWithOldJournal();

        TypoLogger.init(contextWithFilesDir(dir));
        assertArrayEquals(new String[] { "main_fr.dict", "plume_vocab.tsv" }, names(dir));

        TypoLogger.log("bonjuor", "bonjour", "fr", "auto_correct");
        TypoLogger.log("bonjour", "bonjuor", "fr", "revert");
        for (int i = 0; i < 400; i++) TypoLogger.countWord();   // une ligne « stats » tous les 200 mots
        Thread.sleep(500);
        assertArrayEquals(new String[] { "main_fr.dict", "plume_vocab.tsv" }, names(dir));
    }
}
