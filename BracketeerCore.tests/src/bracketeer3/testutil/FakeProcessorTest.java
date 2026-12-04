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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.text.Document;
import org.junit.jupiter.api.Test;

import bracketeer3.common.BracketsPair;
import bracketeer3.common.Hint;
import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.common.SingleBracket;

public class FakeProcessorTest {

    static class ListContainer implements IBracketeerProcessingContainer {
        final List<BracketsPair> pairs = new ArrayList<>();
        final List<SingleBracket> singles = new ArrayList<>();
        final List<Hint> hints = new ArrayList<>();

        @Override
        public void add(final BracketsPair pair) {
            pairs.add(pair);
        }

        @Override
        public void add(final SingleBracket bracket) {
            singles.add(bracket);
        }

        @Override
        public void add(final Hint hint) {
            hints.add(hint);
        }

        @Override
        public BracketsPair getMatchingPair(final int openOffset, final int closeOffset) {
            for (final BracketsPair p : pairs) {
                if (p.getOpeningBracket().getPosition().getOffset() == openOffset
                        && p.getClosingBracket().getPosition().getOffset() == closeOffset) {
                    return p;
                }
            }
            return null;
        }

        @Override
        public List<Hint> getHints() {
            return hints;
        }
    }

    @Test
    void normalModePairsBracketsWithStack() {
        final Document doc = new Document("a(b)c)");
        final FakeProcessor processor = new FakeProcessor(doc, FakeProcessor.Mode.NORMAL);
        final ListContainer container = new ListContainer();

        processor.processDocument(doc, container);

        assertEquals(1, container.pairs.size());
        assertEquals(1, container.pairs.get(0).getOpeningBracket().getPosition().getOffset());
        assertEquals(3, container.pairs.get(0).getClosingBracket().getPosition().getOffset());
        assertEquals(1, container.singles.size());
        assertEquals(5, container.singles.get(0).getPosition().getOffset());
        assertEquals(1, processor.runs.get());
    }

    private static Thread runInThread(final FakeProcessor processor, final Document doc) {
        final Thread t = new Thread(() -> {
            try {
                processor.processDocument(doc, new ListContainer());
            } catch (final RuntimeException e) {
                // a timed-out hold throws; the test checks the counters
            }
        }, "FakeProcessorTest"); //$NON-NLS-1$
        t.setDaemon(true);
        t.start();
        return t;
    }

    @Test
    void awaitEnteredReturnsWhenRunIsEntered() throws InterruptedException {
        final Document doc = new Document("(a)"); //$NON-NLS-1$
        final FakeProcessor processor = new FakeProcessor(doc, FakeProcessor.Mode.NORMAL);

        assertFalse(processor.awaitEntered(1, 50));
        final Thread t = runInThread(processor, doc);

        assertTrue(processor.awaitEntered(1, 5000));
        t.join(5000);
        assertFalse(t.isAlive());
    }

    @Test
    void holdBlocksOnlyTheNextRun() throws InterruptedException {
        final Document doc = new Document("(a)"); //$NON-NLS-1$
        final FakeProcessor processor = new FakeProcessor(doc, FakeProcessor.Mode.NORMAL);
        try {
            processor.holdNextRun();
            processor.holdNextRun(); // a second call must not arm another hold
            final Thread first = runInThread(processor, doc);
            assertTrue(processor.awaitEntered(1, 5000));

            final Thread second = runInThread(processor, doc);
            second.join(2000);
            assertFalse(second.isAlive(), "second run must not be held"); //$NON-NLS-1$
            assertTrue(first.isAlive(), "first run must still be held"); //$NON-NLS-1$

            processor.release();
            first.join(5000);
            assertFalse(first.isAlive());
            assertEquals(2, processor.runs.get());
        } finally {
            processor.release();
        }
    }

    @Test
    void releaseBeforeRunDisarmsTheHold() throws InterruptedException {
        final Document doc = new Document("(a)"); //$NON-NLS-1$
        final FakeProcessor processor = new FakeProcessor(doc, FakeProcessor.Mode.NORMAL);
        processor.holdNextRun();
        processor.release();

        final Thread t = runInThread(processor, doc);
        t.join(5000);
        assertFalse(t.isAlive());
    }

    @Test
    void holdThatTimesOutFailsLoudly() throws InterruptedException {
        final Document doc = new Document("(a)"); //$NON-NLS-1$
        final FakeProcessor processor = new FakeProcessor(doc, FakeProcessor.Mode.NORMAL);
        processor.setHoldTimeout(100);
        processor.holdNextRun();
        final ListContainer container = new ListContainer();

        final IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> processor.processDocument(doc, container));

        assertTrue(e.getMessage().contains("never released")); //$NON-NLS-1$
        assertEquals(1, processor.holdTimeouts());
        assertTrue(container.pairs.isEmpty(), "a timed-out run must not go on"); //$NON-NLS-1$
    }
}
