/*******************************************************************************
 * Copyright (c) 2026 Bracketeer3 contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * http://www.eclipse.org/legal/epl-v10.html
 *
 * Contributors:
 *    Bracketeer3 contributors - initial API and implementation
 *******************************************************************************/
package bracketeer3.preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.eclipse.core.runtime.preferences.InstanceScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.osgi.service.prefs.BackingStoreException;
import org.osgi.service.prefs.Preferences;

public class LegacyPreferencesImporterTest {

    private Preferences root;
    private Preferences legacy;
    private Preferences current;
    private Preferences editors;

    @BeforeEach
    void setUp() {
        root = InstanceScope.INSTANCE.getNode("bracketeer3.test." + UUID.randomUUID());
        legacy = root.node("legacy");
        current = root.node("current");
        editors = root.node("editors");
    }

    @AfterEach
    void tearDown() throws BackingStoreException {
        root.removeNode();
    }

    @Test
    void copiesAllKeysWhenCurrentEmpty() throws BackingStoreException {
        legacy.put("JDT.Surrounding.Enable", "false");
        legacy.put("CDT.Hints.Globals.ShowInEditor", "true");

        assertTrue(LegacyPreferencesImporter.importIfNeeded(legacy, current, editors));

        assertEquals("false", current.get("JDT.Surrounding.Enable", null));
        assertEquals("true", current.get("CDT.Hints.Globals.ShowInEditor", null));
    }

    @Test
    void doesNotOverwriteExistingNewSettings() throws BackingStoreException {
        current.put("JDT.Surrounding.Enable", "true");
        legacy.put("JDT.Surrounding.Enable", "false");

        LegacyPreferencesImporter.importIfNeeded(legacy, current, editors);

        assertEquals("true", current.get("JDT.Surrounding.Enable", null));
    }

    @Test
    void copiesAnnotationPreferenceKeys() throws BackingStoreException {
        editors.put(LegacyPreferencesImporter.LEGACY_ANNOTATION_PREFIX + "color", "255,0,0");

        assertTrue(LegacyPreferencesImporter.importIfNeeded(legacy, current, editors));

        assertEquals("255,0,0", editors.get("bracketeer3.unmatchedBracket.annotation.color", null));
    }

    @Test
    void marksDoneEvenWithoutLegacyData() throws BackingStoreException {
        assertFalse(LegacyPreferencesImporter.importIfNeeded(legacy, current, editors));

        assertEquals("true", current.get(LegacyPreferencesImporter.DONE_KEY, null));
    }

    @Test
    void doesNotReimportAfterUserClearsSettings() throws BackingStoreException {
        legacy.put("JDT.Surrounding.Enable", "false");
        assertTrue(LegacyPreferencesImporter.importIfNeeded(legacy, current, editors));

        for (String key : current.keys()) {
            if (!LegacyPreferencesImporter.DONE_KEY.equals(key)) {
                current.remove(key);
            }
        }

        assertFalse(LegacyPreferencesImporter.importIfNeeded(legacy, current, editors));
        assertNull(current.get("JDT.Surrounding.Enable", null));
    }
}
