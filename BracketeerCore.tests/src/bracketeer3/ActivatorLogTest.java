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
package bracketeer3;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import org.junit.jupiter.api.Test;

class ActivatorLogTest {

    @Test
    void logAfterStopDoesNotThrow() {
        final Activator saved = Activator.getDefault();
        Activator.setDefaultForTest(null);
        try {
            assertDoesNotThrow(() -> Activator.log("x")); //$NON-NLS-1$
            assertDoesNotThrow(() -> Activator.warn("x")); //$NON-NLS-1$
            assertDoesNotThrow(() -> Activator.trace("x")); //$NON-NLS-1$
            assertDoesNotThrow(() -> Activator.log(new RuntimeException("x"))); //$NON-NLS-1$
        } finally {
            Activator.setDefaultForTest(saved);
        }
    }
}
