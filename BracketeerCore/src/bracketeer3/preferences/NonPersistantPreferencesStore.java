/*******************************************************************************
 * Copyright (c) Gil Barash - chookapp@yahoo.com
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * http://www.eclipse.org/legal/epl-v10.html
 *
 * Contributors:
 *    Gil Barash - initial API and implementation
 *******************************************************************************/
package bracketeer3.preferences;

import org.eclipse.jface.preference.PreferenceStore;

public class NonPersistantPreferencesStore extends PreferenceStore {
    public NonPersistantPreferencesStore() {
    }

    @Override
    public boolean needsSaving() {
        return false;
    }
}
