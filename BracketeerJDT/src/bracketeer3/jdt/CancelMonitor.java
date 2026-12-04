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
package bracketeer3.jdt;

import org.eclipse.core.runtime.NullProgressMonitor;

import bracketeer3.common.MutableBool;

/** A progress monitor that reports cancellation when the processor's cancel flag is set. */
final class CancelMonitor extends NullProgressMonitor {
    private final MutableBool _cancel;

    CancelMonitor(final MutableBool cancel) {
        _cancel = cancel;
    }

    @Override
    public boolean isCanceled() {
        return _cancel.get();
    }
}
