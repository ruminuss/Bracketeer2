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
import java.util.Deque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;

import bracketeer3.common.BracketsPair;
import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.common.SingleBracket;
import bracketeer3.extensionpoint.BracketeerProcessor;

/** A scriptable processor for tests. Handles only '(' and ')'. */
public class FakeProcessor extends BracketeerProcessor {
    public enum Mode {
        NORMAL, THROW, SELF_CANCEL
    }

    public final AtomicInteger runs = new AtomicInteger();
    private volatile Mode _mode;
    private volatile CountDownLatch _entered = new CountDownLatch(0);
    private volatile CountDownLatch _gate = new CountDownLatch(0);
    private volatile boolean _hold;

    public FakeProcessor(final IDocument doc, final Mode mode) {
        super(doc);
        _mode = mode;
    }

    public void setMode(final Mode mode) {
        _mode = mode;
    }

    /** Makes the next run block (after signalling entry) until {@link #release()}. */
    public void holdNextRun() {
        _gate = new CountDownLatch(1);
        _hold = true;
    }

    public void release() {
        _hold = false;
        _gate.countDown();
    }

    /** Waits until the processor was entered n more times (counted from the first call). */
    public boolean awaitEntered(final int n, final long ms) throws InterruptedException {
        final long end = System.currentTimeMillis() + ms;
        while (runs.get() < n) {
            if (System.currentTimeMillis() >= end) {
                return false;
            }
            Thread.sleep(5);
        }
        return true;
    }

    @Override
    public void processDocument(final IDocument doc, final IBracketeerProcessingContainer container) {
        runs.incrementAndGet();
        if (_hold) {
            try {
                _gate.await(30, TimeUnit.SECONDS);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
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
            for (int i = 0; i < doc.getLength(); i++) {
                final char c = doc.getChar(i);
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
}
