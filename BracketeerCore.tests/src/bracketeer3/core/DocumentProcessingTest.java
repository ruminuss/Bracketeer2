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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.Position;
import org.eclipse.swt.widgets.Display;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import bracketeer3.common.BracketsPair;
import bracketeer3.testutil.ErrorLogGuard;
import bracketeer3.testutil.FakeProcessor;
import bracketeer3.testutil.UiWait;

/**
 * Behaviour tests of the document processing, written against {@link IDocumentProcessing} only so that they hold for
 * any implementation behind {@link DocumentProcessingFactory}. Numbers refer to the tests of the stage 1 design.
 */
public class DocumentProcessingTest {
    private static final long WAIT_MS = 5000;

    /** Records every notification: the thread it came on and the pairs the container held at that moment. */
    private final class Recorder implements IProcessingContainerListener {
        final List<Thread> threads = new CopyOnWriteArrayList<>();
        final List<List<String>> states = new CopyOnWriteArrayList<>();

        @Override
        public void containerUpdated(final boolean bracketsPairsTouched, final boolean singleBracketsTouched, final boolean hintsTouched) {
            threads.add(Thread.currentThread());
            states.add(pairs());
        }

        int count() {
            return states.size();
        }

        List<String> last() {
            return states.isEmpty() ? null : states.get(states.size() - 1);
        }
    }

    private Display _display;
    private ErrorLogGuard _guard;
    private Document _doc;
    private FakeProcessor _fake;
    private IDocumentProcessing _p;
    private boolean _disposed;
    private Recorder _rec;
    private int _expectedErrors;

    @BeforeEach
    void setUp() {
        _display = Display.getDefault();
        _guard = new ErrorLogGuard();
        _expectedErrors = 0;
    }

    @AfterEach
    void tearDown() {
        try {
            if (_fake != null) {
                // lingering runs of the old thread must neither block nor log into the next test
                _fake.setMode(FakeProcessor.Mode.NORMAL);
                _fake.release();
            }
            if (_p != null && !_disposed) {
                _p.dispose();
            }
            UiWait.pump(_display, 300);
            if (_fake != null) {
                assertEquals(0, _fake.holdTimeouts(), "held runs that were never released"); //$NON-NLS-1$
            }
            assertEquals(_expectedErrors, _guard.errors(), () -> "logged problems: " + _guard.notAllowed()); //$NON-NLS-1$
        } finally {
            _guard.close();
        }
    }

    private void create(final String text, final FakeProcessor.Mode mode) {
        _doc = new Document(text);
        _fake = new FakeProcessor(_doc, mode);
        _p = DocumentProcessingFactory.create(_doc, _fake, _display);
        _rec = new Recorder();
        _p.addListener(_rec);
    }

    private void dispose() {
        _disposed = true;
        _p.dispose();
    }

    /** The pairs of the container as "open,close" offsets. */
    private List<String> pairs() {
        return pairsOf(_p);
    }

    private static List<String> pairsOf(final IDocumentProcessing p) {
        final List<String> ret = new ArrayList<>();
        final BracketeerProcessingContainer c = p.getContainer();
        if (c == null) {
            return ret;
        }
        for (final BracketsPair pair : c.getBracketPairs()) {
            final Position o = pair.getOpeningBracket().getPosition();
            final Position cl = pair.getClosingBracket().getPosition();
            ret.add((o == null ? "?" : o.getOffset()) + "," + (cl == null ? "?" : cl.getOffset())); //$NON-NLS-1$ //$NON-NLS-2$
        }
        return ret;
    }

    private void await(final String what, final BooleanSupplier cond) {
        assertTrue(UiWait.waitUntil(_display, cond, WAIT_MS), "timed out waiting for " + what); //$NON-NLS-1$
    }

    private void awaitProcessed(final String... expectedPairs) {
        final List<String> expected = List.of(expectedPairs);
        await("processing to show " + expected, () -> expected.equals(_rec.last())); //$NON-NLS-1$
    }

    private void awaitEntered(final int runs) {
        await("run " + runs + " to start", () -> _fake.runs.get() >= runs); //$NON-NLS-1$ //$NON-NLS-2$
    }

    /** 1 (Core-1) */
    @Test
    void listenerNotifiedOnUiThread() {
        create("(a)", FakeProcessor.Mode.NORMAL); //$NON-NLS-1$
        _p.start();

        await("a notification", () -> _rec.count() >= 1); //$NON-NLS-1$

        for (final Thread t : _rec.threads) {
            assertSame(_display.getThread(), t, "notified on " + t.getName()); //$NON-NLS-1$
        }
    }

    /** 2 (Core-3) */
    @Test
    void throwingProcessorRunsOnceAndClears() throws BadLocationException {
        create("(a)", FakeProcessor.Mode.NORMAL); //$NON-NLS-1$
        _p.start();
        awaitProcessed("0,2"); //$NON-NLS-1$

        _fake.setMode(FakeProcessor.Mode.THROW);
        _expectedErrors = 1;
        final int base = _fake.runs.get();
        _doc.replace(3, 0, " "); //$NON-NLS-1$
        awaitEntered(base + 1);
        UiWait.pump(_display, 2000);

        assertEquals(1, _fake.runs.get() - base, "runs after the edit"); //$NON-NLS-1$
        assertEquals(List.of(), pairs(), "pairs left after the failure"); //$NON-NLS-1$
        assertEquals(1, _guard.errors(), () -> "logged problems: " + _guard.notAllowed()); //$NON-NLS-1$
    }

    /** 3 (Core-3) */
    @Test
    void selfCancelingProcessorRunsAtMostTwice() {
        create("(a)", FakeProcessor.Mode.SELF_CANCEL); //$NON-NLS-1$
        _expectedErrors = 1; // the second cancel without a change is a failure, reported once
        _p.start();
        awaitEntered(1);

        UiWait.pump(_display, 2000);

        final int runs = _fake.runs.get();
        assertTrue(runs <= 2, "runs without any edit: " + runs); //$NON-NLS-1$
    }

    /** 4: the run overtaken by the edit parsed "(a)", so its pair (0,2) is stale in "((a)". */
    @Test
    void editDuringProcessingRerunsOnce() throws BadLocationException {
        create("(a)", FakeProcessor.Mode.NORMAL); //$NON-NLS-1$
        _fake.holdNextRun();
        _p.start();
        awaitEntered(1);

        _doc.replace(0, 0, "("); //$NON-NLS-1$
        _fake.release();
        awaitProcessed("1,3"); //$NON-NLS-1$
        UiWait.pump(_display, 1000);

        assertEquals(2, _fake.runs.get(), "runs"); //$NON-NLS-1$
        assertEquals(List.of("1,3"), pairs()); //$NON-NLS-1$
        for (final List<String> state : _rec.states) {
            assertFalse(state.contains("0,2"), "stale pair shown, states: " + _rec.states); //$NON-NLS-1$ //$NON-NLS-2$
        }
    }

    /** 5 (Core-2, Core-5) */
    @Test
    void disposeDuringProcessingIsQuiet() {
        _doc = new Document("(a)"); //$NON-NLS-1$
        final int categories = _doc.getPositionCategories().length;
        final int updaters = _doc.getPositionUpdaters().length;
        _fake = new FakeProcessor(_doc, FakeProcessor.Mode.NORMAL);
        _p = DocumentProcessingFactory.create(_doc, _fake, _display);
        _rec = new Recorder();
        _p.addListener(_rec);
        _fake.holdNextRun();
        _p.start();
        awaitEntered(1);

        dispose();
        final int seen = _rec.count();
        _fake.release();
        UiWait.pump(_display, 1000);

        assertAll(() -> assertEquals(seen, _rec.count(), "notifications after dispose"), //$NON-NLS-1$
                () -> assertEquals(0, _guard.errors(), () -> "logged problems: " + _guard.notAllowed()), //$NON-NLS-1$
                () -> assertTrue(_fake.cancelSeenAfterHold(), "held run was not asked to stop"), //$NON-NLS-1$
                () -> assertEquals(categories, _doc.getPositionCategories().length, "position categories"), //$NON-NLS-1$
                () -> assertEquals(updaters, _doc.getPositionUpdaters().length, "position updaters")); //$NON-NLS-1$
    }

    /** 6: positions keep following edits while the next run is still going. */
    @Test
    void pairsFollowEditsBetweenRuns() throws BadLocationException {
        create("x(a)", FakeProcessor.Mode.NORMAL); //$NON-NLS-1$
        _p.start();
        awaitProcessed("1,3"); //$NON-NLS-1$

        _fake.holdNextRun();
        final int base = _fake.runs.get();
        _doc.replace(0, 0, "yy"); //$NON-NLS-1$
        awaitEntered(base + 1);

        assertEquals(List.of("3,5"), pairs()); //$NON-NLS-1$
    }

    /** 7: no flicker - edits that do not touch the brackets never show an empty container. */
    @Test
    void noEmptyStateDuringUnrelatedEdits() throws BadLocationException {
        create("(a)", FakeProcessor.Mode.NORMAL); //$NON-NLS-1$
        _p.start();
        awaitProcessed("0,2"); //$NON-NLS-1$
        final int before = _rec.count();

        for (int i = 0; i < 10; i++) {
            final int base = _fake.runs.get();
            _doc.replace(_doc.getLength(), 0, "x"); //$NON-NLS-1$
            awaitEntered(base + 1);
            assertEquals(List.of("0,2"), pairs(), "container during run after edit " + i); //$NON-NLS-1$ //$NON-NLS-2$
        }
        UiWait.pump(_display, 1000);

        assertTrue(_rec.count() > before, "no notification after the edits"); //$NON-NLS-1$
        assertEquals(List.of("0,2"), _rec.last(), "last state"); //$NON-NLS-1$
        for (final List<String> state : _rec.states) {
            assertFalse(state.isEmpty(), "empty state shown, states: " + _rec.states); //$NON-NLS-1$
        }
    }

    /** 8a (Core-5) */
    @Test
    void openDisposeFiftyTimesDoesNotLeak() {
        _doc = new Document("(a)"); //$NON-NLS-1$
        final int categories = _doc.getPositionCategories().length;
        final int updaters = _doc.getPositionUpdaters().length;
        _fake = new FakeProcessor(_doc, FakeProcessor.Mode.NORMAL);

        for (int i = 0; i < 50; i++) {
            _p = DocumentProcessingFactory.create(_doc, _fake, _display);
            _disposed = false;
            _rec = new Recorder();
            _p.addListener(_rec);
            _p.start();
            await("processing " + i, () -> _rec.count() >= 1); //$NON-NLS-1$
            dispose();
        }
        UiWait.pump(_display, 300);

        assertAll(() -> assertEquals(categories, _doc.getPositionCategories().length, "position categories"), //$NON-NLS-1$
                () -> assertEquals(updaters, _doc.getPositionUpdaters().length, "position updaters")); //$NON-NLS-1$
    }

    /** Burst: edits closer together than the delay are processed together, not one by one. */
    @Test
    void burstOfEditsProcessesOnce() throws BadLocationException {
        create("(a)", FakeProcessor.Mode.NORMAL); //$NON-NLS-1$
        _p.start();
        awaitProcessed("0,2"); //$NON-NLS-1$
        UiWait.pump(_display, 300);

        final int base = _fake.runs.get();
        for (int i = 0; i < 20; i++) {
            _doc.replace(0, 0, "("); //$NON-NLS-1$
            UiWait.pump(_display, 50);
        }
        awaitProcessed("20,22"); //$NON-NLS-1$
        UiWait.pump(_display, 500);

        final int runs = _fake.runs.get() - base;
        assertTrue(runs <= 2, "runs for the burst: " + runs); //$NON-NLS-1$
    }

    /** Two processings of one document must not move each other's positions (Core-5). */
    @Test
    void twoProcessingsOnSameDocumentKeepPositionsCorrect() throws BadLocationException {
        create("x(a)", FakeProcessor.Mode.NORMAL); //$NON-NLS-1$
        final FakeProcessor fake2 = new FakeProcessor(_doc, FakeProcessor.Mode.NORMAL);
        final IDocumentProcessing p2 = DocumentProcessingFactory.create(_doc, fake2, _display);
        final Recorder rec2 = new Recorder();
        try {
            p2.addListener(rec2);
            _p.start();
            p2.start();
            awaitProcessed("1,3"); //$NON-NLS-1$
            await("second processing", () -> List.of("1,3").equals(pairsOf(p2))); //$NON-NLS-1$ //$NON-NLS-2$

            _doc.replace(0, 0, "yy"); //$NON-NLS-1$

            assertEquals(List.of("3,5"), pairsOf(_p), "first container"); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals(List.of("3,5"), pairsOf(p2), "second container"); //$NON-NLS-1$ //$NON-NLS-2$
        } finally {
            p2.dispose();
        }
    }

    /** A processor that keeps failing is reported once, not once per edit (Core-3). */
    @Test
    void failureLogsOnceAcrossRepeatedEdits() throws BadLocationException {
        create("(a)", FakeProcessor.Mode.THROW); //$NON-NLS-1$
        _expectedErrors = 1;
        _p.start();
        awaitEntered(1);

        for (int i = 0; i < 5; i++) {
            final int base = _fake.runs.get();
            _doc.replace(_doc.getLength(), 0, "x"); //$NON-NLS-1$
            awaitEntered(base + 1);
        }
        UiWait.pump(_display, 1000);

        assertEquals(1, _guard.errors(), () -> "logged problems: " + _guard.notAllowed()); //$NON-NLS-1$
    }

    /** A failure of a run that an edit overtook is not a failure: the next run decides (Minor 3 of the final review). */
    @Test
    void failureOfOvertakenRunIsNotLogged() throws BadLocationException {
        _doc = new Document("(a)"); //$NON-NLS-1$
        final java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        _fake = new FakeProcessor(_doc, FakeProcessor.Mode.NORMAL) {
            @Override
            public void processDocument(final org.eclipse.jface.text.IDocument doc,
                    final bracketeer3.common.IBracketeerProcessingContainer container) {
                // only the second run fails, after the hold
                setMode(calls.incrementAndGet() == 2 ? Mode.THROW : Mode.NORMAL);
                super.processDocument(doc, container);
            }
        };
        _p = DocumentProcessingFactory.create(_doc, _fake, _display);
        _rec = new Recorder();
        _p.addListener(_rec);
        _p.start();
        awaitProcessed("0,2"); //$NON-NLS-1$

        _fake.holdNextRun();
        _doc.replace(3, 0, "x"); //$NON-NLS-1$
        awaitEntered(2);
        _doc.replace(4, 0, "y"); //$NON-NLS-1$ overtakes the held run
        _fake.release();
        await("the third run", () -> _fake.runs.get() >= 3); //$NON-NLS-1$
        UiWait.pump(_display, 1000);

        assertEquals(0, _guard.errors(), () -> "logged problems: " + _guard.notAllowed()); //$NON-NLS-1$
        assertEquals(List.of("0,2"), pairs()); //$NON-NLS-1$
    }
}
