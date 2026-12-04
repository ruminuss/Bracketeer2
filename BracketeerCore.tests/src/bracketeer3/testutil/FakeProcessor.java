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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;

import bracketeer3.common.BracketsPair;
import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.common.SingleBracket;
import bracketeer3.extensionpoint.BracketeerProcessor;

/**
 * A scriptable processor for tests. Handles only '(' and ')'.
 * <p>
 * Each run takes a snapshot of the document text on entry, then signals the entry (see {@link #awaitEntered}), then
 * blocks if a hold was armed with {@link #holdNextRun()}, and finally parses the snapshot. Parsing the snapshot (not
 * the live document) models a real processor that works on an AST of the text it started with, so a run that was
 * overtaken by an edit produces stale offsets.
 */
public class FakeProcessor extends BracketeerProcessor {
    public enum Mode {
        NORMAL, THROW, SELF_CANCEL
    }

    /** Number of runs entered so far. Read-only for tests. */
    public final AtomicInteger runs = new AtomicInteger();
    private volatile Mode _mode;

    private final Object _lock = new Object();
    /** Armed by {@link #holdNextRun()}, taken by the next run. Guarded by _lock. */
    private CountDownLatch _pendingHold;
    /** Holds taken by runs and not yet released. Guarded by _lock. */
    private final List<CountDownLatch> _activeHolds = new ArrayList<>();
    private volatile long _holdTimeoutMs = 10_000;
    private final AtomicInteger _holdTimeouts = new AtomicInteger();
    private volatile boolean _cancelSeenAfterHold;

    public FakeProcessor(final IDocument doc, final Mode mode) {
        super(doc);
        _mode = mode;
    }

    public void setMode(final Mode mode) {
        _mode = mode;
    }

    /** How long a held run waits for {@link #release()} before giving up (default 10 s). */
    public void setHoldTimeout(final long ms) {
        _holdTimeoutMs = ms;
    }

    /**
     * Makes the next run (only that one) block after signalling its entry until {@link #release()}. Calling it again
     * before that run started has no further effect.
     */
    public void holdNextRun() {
        synchronized (_lock) {
            if (_pendingHold == null) {
                _pendingHold = new CountDownLatch(1);
            }
        }
    }

    /** Releases every blocked run and disarms a hold that no run has taken yet. Safe to call any time. */
    public void release() {
        synchronized (_lock) {
            if (_pendingHold != null) {
                _pendingHold.countDown();
                _pendingHold = null;
            }
            for (final CountDownLatch l : _activeHolds) {
                l.countDown();
            }
            _activeHolds.clear();
        }
    }

    /**
     * Number of held runs that gave up waiting for {@link #release()}. Such a run also throws an
     * {@link IllegalStateException} so it does not silently continue.
     */
    public int holdTimeouts() {
        return _holdTimeouts.get();
    }

    /** Whether the last held run saw the cancel flag set right after its release. */
    public boolean cancelSeenAfterHold() {
        return _cancelSeenAfterHold;
    }

    /** Waits (without pumping the UI) until at least n runs in total were entered. */
    public boolean awaitEntered(final int n, final long ms) throws InterruptedException {
        final long end = System.currentTimeMillis() + ms;
        synchronized (_lock) {
            while (runs.get() < n) {
                final long left = end - System.currentTimeMillis();
                if (left <= 0) {
                    return false;
                }
                _lock.wait(left);
            }
            return true;
        }
    }

    @Override
    public void processDocument(final IDocument doc, final IBracketeerProcessingContainer container) {
        final String text = doc.get();
        final CountDownLatch hold;
        synchronized (_lock) {
            runs.incrementAndGet();
            hold = _pendingHold;
            _pendingHold = null;
            if (hold != null) {
                _activeHolds.add(hold);
            }
            _lock.notifyAll();
        }
        if (hold != null) {
            waitForRelease(hold);
            _cancelSeenAfterHold = _cancelProcessing.get();
        }
        switch (_mode) {
        case THROW:
            throw new RuntimeException("FakeProcessor THROW mode"); //$NON-NLS-1$
        case SELF_CANCEL:
            _cancelProcessing.set(true);
            return;
        default:
            break;
        }

        final Deque<Integer> stack = new ArrayDeque<>();
        try {
            for (int i = 0; i < text.length(); i++) {
                final char c = text.charAt(i);
                if (c == '(') {
                    stack.push(i);
                } else if (c == ')') {
                    if (stack.isEmpty()) {
                        container.add(new SingleBracket(i, false, c));
                    } else {
                        container.add(new BracketsPair(stack.pop(), '(', i, c));
                    }
                }
            }
            while (!stack.isEmpty()) {
                container.add(new SingleBracket(stack.pop(), true, '('));
            }
        } catch (final BadLocationException e) {
            throw new IllegalStateException(e);
        }
    }

    private void waitForRelease(final CountDownLatch hold) {
        boolean released;
        try {
            released = hold.await(_holdTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            released = false;
        }
        if (!released) {
            synchronized (_lock) {
                _activeHolds.remove(hold);
            }
            _holdTimeouts.incrementAndGet();
            throw new IllegalStateException("FakeProcessor hold was never released"); //$NON-NLS-1$
        }
    }
}
