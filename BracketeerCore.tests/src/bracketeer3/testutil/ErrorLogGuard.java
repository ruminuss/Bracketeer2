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
package bracketeer3.testutil;

import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.core.runtime.ILogListener;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;

/** Counts ERROR log entries of the bracketeer3.core plug-in while open. */
public class ErrorLogGuard implements ILogListener, AutoCloseable {
    private final AtomicInteger _errors = new AtomicInteger();

    public ErrorLogGuard() {
        Platform.addLogListener(this);
    }

    @Override
    public void logging(final IStatus status, final String plugin) {
        if (status.getSeverity() == IStatus.ERROR && "bracketeer3.core".equals(status.getPlugin())) { //$NON-NLS-1$
            _errors.incrementAndGet();
        }
    }

    public int errors() {
        return _errors.get();
    }

    @Override
    public void close() {
        Platform.removeLogListener(this);
    }
}
