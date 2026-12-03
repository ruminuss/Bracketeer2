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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;

class UpstreamConflictDetectorTest {

    private static final String GNL42 = "me.glindholm.plugin.bracketeer2.core";
    private static final String CHOOKAPP = "com.chookapp.org.Bracketeer";

    @Test
    void activeUpstreamDetected() {
        assertTrue(UpstreamConflictDetector.isUpstreamPresent(Map.of(GNL42, Bundle.ACTIVE)::get));
    }

    @Test
    void lazyStartingUpstreamDetected() {
        assertTrue(UpstreamConflictDetector.isUpstreamPresent(Map.of(GNL42, Bundle.STARTING)::get));
    }

    @Test
    void chookappUpstreamDetected() {
        assertTrue(UpstreamConflictDetector.isUpstreamPresent(Map.of(CHOOKAPP, Bundle.ACTIVE)::get));
    }

    @Test
    void absentIsIgnored() {
        assertFalse(UpstreamConflictDetector.isUpstreamPresent(name -> null));
    }

    @Test
    void resolvedAndInstalledAreIgnored() {
        assertFalse(UpstreamConflictDetector.isUpstreamPresent(
                Map.of(GNL42, Bundle.RESOLVED, CHOOKAPP, Bundle.INSTALLED)::get));
    }
}
