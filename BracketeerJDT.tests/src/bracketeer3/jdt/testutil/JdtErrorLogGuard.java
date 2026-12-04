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
package bracketeer3.jdt.testutil;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.core.runtime.ILogListener;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;

/**
 * Records WARNING and ERROR log entries of the bracketeer3.jdt and bracketeer3.core plug-ins while open. Both
 * severities count because {@code Activator.log(Throwable)} logs exceptions as warnings.
 */
public class JdtErrorLogGuard implements ILogListener, AutoCloseable {
    private static final Set<String> PLUGIN_IDS = Set.of("bracketeer3.jdt", "bracketeer3.core"); //$NON-NLS-1$ //$NON-NLS-2$

    private final List<String> _problems = new CopyOnWriteArrayList<>();
    private final List<String> _allowed = new CopyOnWriteArrayList<>();

    public JdtErrorLogGuard() {
        Platform.addLogListener(this);
    }

    /** Entries whose message contains the given text are expected and not counted by {@link #errors()}. */
    public void allow(final String messageSubstring) {
        _allowed.add(messageSubstring);
    }

    @Override
    public void logging(final IStatus status, final String plugin) {
        if ((status.getSeverity() & (IStatus.WARNING | IStatus.ERROR)) != 0 && PLUGIN_IDS.contains(status.getPlugin())) {
            _problems.add(String.valueOf(status.getMessage()));
        }
    }

    /** Number of WARNING and ERROR entries that are not allowed. */
    public int errors() {
        return notAllowed().size();
    }

    /** Messages of the entries counted by {@link #errors()}, for assertion messages. */
    public List<String> notAllowed() {
        final List<String> ret = new ArrayList<>();
        for (final String m : _problems) {
            if (!isAllowed(m)) {
                ret.add(m);
            }
        }
        return ret;
    }

    private boolean isAllowed(final String message) {
        for (final String a : _allowed) {
            if (message.contains(a)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void close() {
        Platform.removeLogListener(this);
    }
}
