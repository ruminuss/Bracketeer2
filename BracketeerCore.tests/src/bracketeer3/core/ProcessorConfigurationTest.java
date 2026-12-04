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
package bracketeer3.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import bracketeer3.preferences.PreferencesConstants;

class ProcessorConfigurationTest {
    private static final String TEXT = "abcdefgh"; //$NON-NLS-1$

    @Test
    void ellipsisWithTinyMaxLenDoesNotThrow() {
        for (final String mode : new String[] { PreferencesConstants.Hints.Display.Ellipsis.VAL_END,
                PreferencesConstants.Hints.Display.Ellipsis.VAL_MID }) {
            for (int maxLen = 0; maxLen <= 3; maxLen++) {
                final String result = ProcessorConfiguration.performEllipsis(TEXT, maxLen, mode);
                assertTrue(result.length() <= 4, mode + "/" + maxLen + ": " + result); //$NON-NLS-1$ //$NON-NLS-2$
            }
        }
    }

    @Test
    void ellipsisWithoutConfigReturnsText() {
        assertEquals(TEXT, ProcessorConfiguration.performEllipsis(TEXT, 4, null));
    }

    @Test
    void ellipsisShortensAsBefore() {
        assertEquals("ab...gh", ProcessorConfiguration.performEllipsis(TEXT, 7, PreferencesConstants.Hints.Display.Ellipsis.VAL_MID)); //$NON-NLS-1$
        assertEquals("abcd...", ProcessorConfiguration.performEllipsis(TEXT, 7, PreferencesConstants.Hints.Display.Ellipsis.VAL_END)); //$NON-NLS-1$
    }
}
