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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import bracketeer3.Activator;

/**
 * Opt-in timing recorder for measuring the processing pipeline. Active only when the system property
 * {@code -Dbracketeer3.timing=<csv file>} is set; otherwise every method returns immediately.
 * <p>
 * Events: T0 last documentChanged, T1 process() start, T2 process() end, T3 UI updated, U nanoseconds spent on the UI
 * thread (value column), H highlighter attached to an editor, P nanoseconds spent in one {@code paintControl} (value
 * column). CSV line: {@code nanoTime,event,identityHash(source),value}.
 */
final class ProcessingTimer {
    static final String PROPERTY = "bracketeer3.timing"; //$NON-NLS-1$

    private static volatile Path _file = readProperty();
    private static ExecutorService _writer;
    private static volatile boolean _writeFailureReported;

    private ProcessingTimer() {
    }

    private static Path readProperty() {
        final String p = System.getProperty(PROPERTY);
        if (p == null || p.isEmpty()) {
            return null;
        }
        try {
            return Paths.get(p);
        } catch (final InvalidPathException e) {
            warnOnce("Invalid -D" + PROPERTY + " value, timing disabled: " + p); //$NON-NLS-1$ //$NON-NLS-2$
            return null;
        }
    }

    private static void warnOnce(final String message) {
        try {
            Activator.warn(message);
        } catch (final Throwable t) {
            // never let diagnostics break the editor
        }
    }

    static boolean enabled() {
        return _file != null;
    }

    static void mark(final String event, final Object source) {
        mark(event, source, 0L);
    }

    static void mark(final String event, final Object source, final long value) {
        final Path file = _file;
        if (file == null) {
            return;
        }
        final String line = System.nanoTime() + "," + event + "," + System.identityHashCode(source) + "," + value //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                + System.lineSeparator();
        writer().execute(() -> {
            try {
                Files.write(file, line.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (final IOException e) {
                if (!_writeFailureReported) {
                    _writeFailureReported = true;
                    warnOnce("Cannot write timing file " + file + ": " + e); //$NON-NLS-1$ //$NON-NLS-2$
                }
            }
        });
    }

    private static synchronized ExecutorService writer() {
        if (_writer == null) {
            _writer = Executors.newSingleThreadExecutor(r -> {
                final Thread t = new Thread(r, "ProcessingTimer"); //$NON-NLS-1$
                t.setDaemon(true);
                return t;
            });
        }
        return _writer;
    }

    /** Waits until everything marked so far is written. */
    static void flush() throws Exception {
        final ExecutorService w;
        synchronized (ProcessingTimer.class) {
            w = _writer;
        }
        if (w != null) {
            w.submit(() -> { }).get(10, TimeUnit.SECONDS);
        }
    }

    static void resetForTest() {
        try {
            flush();
        } catch (final Exception e) {
            // ignore
        }
        _writeFailureReported = false;
        _file = readProperty();
    }
}
