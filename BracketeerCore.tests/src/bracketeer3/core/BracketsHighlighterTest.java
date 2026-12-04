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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.source.SourceViewer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorSite;
import org.eclipse.ui.IPersistableElement;
import org.eclipse.ui.part.EditorPart;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import bracketeer3.Activator;
import bracketeer3.preferences.PreferencesConstants;
import bracketeer3.testutil.ErrorLogGuard;
import bracketeer3.testutil.FakeProcessor;
import bracketeer3.testutil.UiWait;

/**
 * Tests of {@link BracketsHighlighter} on a plain {@link SourceViewer} (not a {@code ProjectionViewer}), driven by a
 * {@link FakeProcessor}. Covers Core-1, Core-2, Core-7 and the open questions of the review about the container and a
 * second dispose.
 */
public class BracketsHighlighterTest {
    private static final long WAIT_MS = 5000;
    private static final String PROCESSOR = "Test"; //$NON-NLS-1$

    /** An editor input without an {@code IResource} adapter. */
    private static final class PlainInput implements IEditorInput {
        @Override
        public <T> T getAdapter(final Class<T> adapter) {
            return null;
        }

        @Override
        public boolean exists() {
            return false;
        }

        @Override
        public ImageDescriptor getImageDescriptor() {
            return null;
        }

        @Override
        public String getName() {
            return "plain"; //$NON-NLS-1$
        }

        @Override
        public IPersistableElement getPersistable() {
            return null;
        }

        @Override
        public String getToolTipText() {
            return "plain"; //$NON-NLS-1$
        }
    }

    /** The smallest editor part: has an input, adapts to nothing (no {@code ITextEditor}). */
    private static final class MinimalEditorPart extends EditorPart {
        MinimalEditorPart(final IEditorInput input) {
            setInput(input);
        }

        @Override
        public void doSave(final IProgressMonitor monitor) {
        }

        @Override
        public void doSaveAs() {
        }

        @Override
        public void init(final IEditorSite site, final IEditorInput input) {
            setSite(site);
            setInput(input);
        }

        @Override
        public boolean isDirty() {
            return false;
        }

        @Override
        public boolean isSaveAsAllowed() {
            return false;
        }

        @Override
        public void createPartControl(final Composite parent) {
        }

        @Override
        public void setFocus() {
        }
    }

    private Display _display;
    private ErrorLogGuard _guard;
    private Shell _shell;
    private SourceViewer _viewer;
    private Document _doc;
    private FakeProcessor _fake;
    private BracketsHighlighter _highlighter;

    @BeforeEach
    void setUp() {
        _display = Display.getDefault();
        _guard = new ErrorLogGuard();
        // the minimal part has no ITextEditor adapter and its input no IResource adapter: Init reports both
        _guard.allow(Messages.BracketsHighlighter_UnableToGetEditor);
        _guard.allow(Messages.BracketsHighlighter_UnableToGetResource);

        // no processor named "Test" is registered, so its defaults are not initialized: set what the tests rely on
        final IPreferenceStore store = Activator.getDefault().getPreferenceStore();
        final String base = PreferencesConstants.preferencePath(PROCESSOR);
        store.setDefault(base + PreferencesConstants.Surrounding.Enable, true);
        store.setDefault(base + PreferencesConstants.Surrounding.NumBracketsToShow, PreferencesConstants.MAX_PAIRS);
        store.setDefault(base + PreferencesConstants.Surrounding.MinDistanceBetweenBrackets, 1);
        store.setDefault(base + PreferencesConstants.Surrounding.ShowBrackets, "()"); //$NON-NLS-1$

        _shell = new Shell(_display);
        _viewer = new SourceViewer(_shell, null, SWT.NONE);
    }

    @AfterEach
    void tearDown() {
        try {
            if (_fake != null) {
                _fake.release();
            }
            if (_highlighter != null) {
                _highlighter.dispose();
            }
            if (!_shell.isDisposed()) {
                _shell.dispose();
            }
            UiWait.pump(_display, 300);
            if (_fake != null) {
                assertEquals(0, _fake.holdTimeouts(), "held runs that were never released"); //$NON-NLS-1$
            }
            assertEquals(0, _guard.errors(), () -> "logged problems: " + _guard.notAllowed()); //$NON-NLS-1$
        } finally {
            _guard.close();
        }
    }

    /** Creates the document, the viewer content and the processor; the highlighter is not initialized yet. */
    private void create(final String text) {
        _doc = new Document(text);
        _viewer.setDocument(_doc);
        _fake = new FakeProcessor(_doc, FakeProcessor.Mode.NORMAL);
        _highlighter = new BracketsHighlighter();
    }

    private boolean init() {
        return _highlighter.Init(_fake, new MinimalEditorPart(new PlainInput()), _doc, _viewer, new ProcessorConfiguration(PROCESSOR));
    }

    /** Core-7 */
    @Test
    void initOnPlainSourceViewerWorks() {
        create("(a(b))"); //$NON-NLS-1$
        assertTrue(init(), "Init on a SourceViewer"); //$NON-NLS-1$
        assertTrue(UiWait.waitUntil(_display, () -> _fake.runs.get() >= 1, WAIT_MS), "processing started"); //$NON-NLS-1$

        assertDoesNotThrow(() -> {
            for (int i = 0; i < 10; i++) {
                _viewer.getTextWidget().setCaretOffset(i % (_doc.getLength() + 1));
                UiWait.pump(_display, 20);
            }
        });
    }

    /** Core-2 */
    @Test
    void applyAfterWidgetDisposedIsIgnored() throws InterruptedException {
        create("(a"); //$NON-NLS-1$ an unmatched bracket: applying the result would redraw
        _fake.holdNextRun();
        assertTrue(init(), "Init on a SourceViewer"); //$NON-NLS-1$
        assertTrue(_fake.awaitEntered(1, WAIT_MS), "processing entered"); //$NON-NLS-1$

        assertDoesNotThrow(() -> _shell.dispose());
        _fake.release();
        assertDoesNotThrow(() -> UiWait.pump(_display, 1000));
    }

    /** Core-1: the surrounding pairs are computed by the highlighter on the UI thread from the applied result. */
    @Test
    void surroundingPairsComputedOnUiThread() {
        create("(a(b))"); //$NON-NLS-1$
        assertTrue(init(), "Init on a SourceViewer"); //$NON-NLS-1$
        _viewer.getTextWidget().setCaretOffset(3);

        final List<String> expected = List.of("2,4", "0,5"); //$NON-NLS-1$ //$NON-NLS-2$
        assertTrue(UiWait.waitUntil(_display, () -> expected.equals(_highlighter.surroundingPairsForTest()), WAIT_MS),
                () -> "surrounding pairs: " + _highlighter.surroundingPairsForTest()); //$NON-NLS-1$
    }

    /** Review, open question 2: the PaintManager and PartListener.unhook may both dispose the highlighter. */
    @Test
    void disposeTwiceIsSafe() {
        create("(a)"); //$NON-NLS-1$
        assertTrue(init(), "Init on a SourceViewer"); //$NON-NLS-1$

        assertDoesNotThrow(() -> {
            _highlighter.dispose();
            _highlighter.dispose();
        });
    }

    /**
     * A pair that has a bracket outside "pairs to include" and is also too short used to be removed twice from the
     * iterator (IllegalStateException, logged on every apply).
     */
    @Test
    void excludedAndShortPairIsFilteredOnce() {
        final IPreferenceStore store = Activator.getDefault().getPreferenceStore();
        final String key = PreferencesConstants.preferencePath(PROCESSOR) + PreferencesConstants.Surrounding.ShowBrackets;
        store.setValue(key, "[]"); //$NON-NLS-1$ "(" and ")" are not included
        try {
            create("()"); //$NON-NLS-1$
            assertTrue(init(), "Init on a SourceViewer"); //$NON-NLS-1$
            _viewer.getTextWidget().setCaretOffset(1);
            assertTrue(UiWait.waitUntil(_display, () -> _fake.runs.get() >= 1, WAIT_MS), "processing started"); //$NON-NLS-1$
            UiWait.pump(_display, 1000);

            assertEquals(List.of(), _highlighter.surroundingPairsForTest());
            // a logged problem fails the test in tearDown
        } finally {
            store.setToDefault(key);
        }
    }
}
