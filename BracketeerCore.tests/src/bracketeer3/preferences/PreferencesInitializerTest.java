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

import java.lang.reflect.Proxy;

import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.jface.preference.PreferenceStore;
import org.junit.jupiter.api.Test;

class PreferencesInitializerTest {

    @Test
    void defaultPairHasHighlightType() {
        final PreferenceStore store = new PreferenceStore();
        PreferencesInitializer.defualtHighlights(store, element(), "Test"); //$NON-NLS-1$

        final String key = PreferencesConstants.preferencePath("Test") + PreferencesConstants.Highlights.getAttrPath(0, false) //$NON-NLS-1$
                + PreferencesConstants.Highlights.HighlightTypeAttr;
        assertEquals(PreferencesConstants.Highlights.HighlightTypeValSolid, store.getDefaultString(key));
    }

    /** Only getAttribute is used by the defaults; it answers an empty string. */
    private static IConfigurationElement element() {
        return (IConfigurationElement) Proxy.newProxyInstance(IConfigurationElement.class.getClassLoader(),
                new Class<?>[] { IConfigurationElement.class }, (proxy, method, args) -> ""); //$NON-NLS-1$
    }
}
