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

import org.osgi.service.prefs.BackingStoreException;
import org.osgi.service.prefs.Preferences;

/**
 * One-time import of settings stored by the original Bracketeer2 plug-in.
 */
public final class LegacyPreferencesImporter {

    static final String LEGACY_NODE = "me.glindholm.plugin.bracketeer2.core"; //$NON-NLS-1$
    static final String LEGACY_ANNOTATION_PREFIX = "me.glindholm.plugin.bracketeer2.unmatchedBracket.annotation."; //$NON-NLS-1$
    static final String NEW_ANNOTATION_PREFIX = "bracketeer3.unmatchedBracket.annotation."; //$NON-NLS-1$
    static final String DONE_KEY = "Legacy.ImportDone"; //$NON-NLS-1$

    private LegacyPreferencesImporter() {
    }

    /**
     * @return true if anything was copied
     */
    public static boolean importIfNeeded(final Preferences legacy, final Preferences current, final Preferences editors)
            throws BackingStoreException {
        if ("true".equals(current.get(DONE_KEY, null))) { //$NON-NLS-1$
            return false;
        }
        boolean copied = false;
        for (final String key : legacy.keys()) {
            if (current.get(key, null) == null) {
                final String value = legacy.get(key, null);
                if (value != null) {
                    current.put(key, value);
                    copied = true;
                }
            }
        }
        for (final String key : editors.keys()) {
            if (key.startsWith(LEGACY_ANNOTATION_PREFIX)) {
                final String newKey = NEW_ANNOTATION_PREFIX + key.substring(LEGACY_ANNOTATION_PREFIX.length());
                final String value = editors.get(key, null);
                if (value != null && editors.get(newKey, null) == null) {
                    editors.put(newKey, value);
                    copied = true;
                }
            }
        }
        current.put(DONE_KEY, "true"); //$NON-NLS-1$
        current.flush();
        editors.flush();
        return copied;
    }

    /** Runs the import against the instance scope; never throws. */
    public static void runAtStartup() {
        try {
            final org.eclipse.core.runtime.preferences.IScopeContext scope = org.eclipse.core.runtime.preferences.InstanceScope.INSTANCE;
            importIfNeeded(scope.getNode(LEGACY_NODE), scope.getNode(bracketeer3.Activator.PLUGIN_ID),
                    scope.getNode("org.eclipse.ui.editors")); //$NON-NLS-1$
        } catch (final Exception e) {
            bracketeer3.Activator.log(e);
        }
    }
}
