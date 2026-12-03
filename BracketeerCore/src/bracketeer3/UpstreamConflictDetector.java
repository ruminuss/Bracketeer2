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

import java.util.List;
import java.util.function.Function;

import org.osgi.framework.Bundle;

/**
 * Detects whether the original Bracketeer2 (which this plugin was renamed from) is installed
 * alongside, in which case brackets would be highlighted twice.
 */
public final class UpstreamConflictDetector {

    /** Symbolic names of the original Core bundles (gnl42 fork, original author chookapp). */
    static final List<String> UPSTREAM_BUNDLES = List.of("me.glindholm.plugin.bracketeer2.core", //$NON-NLS-1$
            "com.chookapp.org.Bracketeer"); //$NON-NLS-1$

    private UpstreamConflictDetector() {
    }

    /**
     * @param bundleStateBySymbolicName returns the {@link Bundle#getState()} of the named bundle,
     *                                  or {@code null} when it is not installed
     * @return true if an original bundle is ACTIVE or STARTING (lazy activation pending)
     */
    public static boolean isUpstreamPresent(final Function<String, Integer> bundleStateBySymbolicName) {
        for (final String name : UPSTREAM_BUNDLES) {
            final Integer state = bundleStateBySymbolicName.apply(name);
            if (state != null && (state == Bundle.ACTIVE || state == Bundle.STARTING)) {
                return true;
            }
        }
        return false;
    }
}
