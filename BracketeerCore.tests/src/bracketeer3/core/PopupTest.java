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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.Position;
import org.eclipse.jface.text.source.AnnotationModel;
import org.eclipse.jface.text.source.ISharedTextColors;
import org.eclipse.jface.text.source.projection.ProjectionAnnotation;
import org.eclipse.jface.text.source.projection.ProjectionAnnotationModel;
import org.eclipse.jface.text.source.projection.ProjectionSupport;
import org.eclipse.jface.text.source.projection.ProjectionViewer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorSite;
import org.eclipse.ui.IPersistableElement;
import org.eclipse.ui.part.EditorPart;
import org.eclipse.ui.texteditor.DefaultMarkerAnnotationAccess;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import bracketeer3.Activator;
import bracketeer3.common.BracketsPair;
import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.extensionpoint.BracketeerProcessor;
import bracketeer3.preferences.PreferencesConstants;
import bracketeer3.testutil.ErrorLogGuard;
import bracketeer3.testutil.UiWait;

/**
 * Tests of the "off-screen opening bracket" {@link Popup}: Core-8 (shell leak over a folded line), Core-15 (style
 * positions) and the stage 0 defect where the popup depended on the hovered-pairs highlighting.
 */
public class PopupTest {
    private static final long WAIT_MS = 5000;
    private static final String PROCESSOR = "Test"; //$NON-NLS-1$

    /** Pairs '(' ')' and '{' '}' (the popup is shown only for '}'). */
    private static final class BraceProcessor extends BracketeerProcessor {
        final AtomicInteger runs = new AtomicInteger();

        BraceProcessor(final IDocument doc) {
            super(doc);
        }

        @Override
        public void processDocument(final IDocument doc, final IBracketeerProcessingContainer container) {
            runs.incrementAndGet();
            final String text = doc.get();
            final Deque<Integer> stack = new ArrayDeque<>();
            try {
                for (int i = 0; i < text.length(); i++) {
                    final char c = text.charAt(i);
                    if (c == '(' || c == '{') {
                        stack.push(i);
                    } else if ((c == ')' || c == '}') && !stack.isEmpty()) {
                        final int open = stack.pop();
                        container.add(new BracketsPair(open, text.charAt(open), i, c));
                    }
                }
            } catch (final BadLocationException e) {
                throw new IllegalStateException(e);
            }
        }
    }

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

    private static final class SimpleColors implements ISharedTextColors {
        @Override
        public Color getColor(final RGB rgb) {
            return new Color(rgb);
        }

        @Override
        public void dispose() {
        }
    }

    private Display _display;
    private ErrorLogGuard _guard;
    private Shell _shell;
    private ProjectionViewer _viewer;
    private ProjectionSupport _projection;
    private Popup _popup;
    private BracketsHighlighter _highlighter;
    private int _baseShells;
    private final IPreferenceStore _store = Activator.getDefault().getPreferenceStore();
    private final String _base = PreferencesConstants.preferencePath(PROCESSOR);

    @BeforeEach
    void setUp() {
        _display = Display.getDefault();
        _baseShells = _display.getShells().length;
        _guard = new ErrorLogGuard();

        _shell = new Shell(_display);
        _shell.setLayout(new FillLayout());
        _viewer = new ProjectionViewer(_shell, null, null, false, SWT.V_SCROLL | SWT.H_SCROLL);
        _projection = new ProjectionSupport(_viewer, new DefaultMarkerAnnotationAccess(), new SimpleColors());
        _projection.install();
        _shell.setSize(500, 200);
        _shell.layout();
    }

    @AfterEach
    void tearDown() {
        try {
            if (_popup != null) {
                _popup.dispose();
            }
            if (_highlighter != null) {
                _highlighter.dispose();
            }
            _projection.dispose();
            if (!_shell.isDisposed()) {
                _shell.dispose();
            }
            UiWait.pump(_display, 300);
            for (final String key : new String[] { PreferencesConstants.Hovering.Enable, PreferencesConstants.Hovering.PopupEnable,
                    PreferencesConstants.Hovering.PopupOnlyWithoutHint }) {
                _store.setToDefault(_base + key);
            }
            assertEquals(_baseShells, _display.getShells().length, "shells left behind"); //$NON-NLS-1$
            assertEquals(0, _guard.errors(), () -> "logged problems: " + _guard.notAllowed()); //$NON-NLS-1$
        } finally {
            _guard.close();
        }
    }

    private Document setDocument(final String text) {
        final Document doc = new Document(text);
        _viewer.setDocument(doc, new AnnotationModel());
        _viewer.enableProjection();
        return doc;
    }

    private static PaintableBracket bracketAt(final int offset) {
        return new PaintableBracket(new Position(offset, 1), new RGB(0, 0, 0), new RGB(255, 255, 0),
                PreferencesConstants.Highlights.HighlightTypeValSolid);
    }

    private int shells() {
        return _display.getShells().length;
    }

    /** Core-8 */
    @Test
    void popupOverFoldedLineDoesNotLeakShell() throws BadLocationException {
        final Document doc = setDocument("/**\n * doc\n */\nvoid f() {\n    a();\n}\n"); //$NON-NLS-1$
        // fold the Javadoc: its first line stays visible, lines 1-2 (" * doc", " */") are hidden
        final ProjectionAnnotationModel model = _viewer.getProjectionAnnotationModel();
        assertNotNull(model, "projection annotation model"); //$NON-NLS-1$
        final ProjectionAnnotation fold = new ProjectionAnnotation();
        model.addAnnotation(fold, new Position(0, doc.getLineOffset(3)));
        model.collapse(fold);
        UiWait.pump(_display, 50);
        assertEquals(-1, _viewer.modelLine2WidgetLine(2), "line before '{' is folded"); //$NON-NLS-1$

        final int before = shells();
        final int open = doc.get().indexOf('{');
        boolean created;
        try {
            _popup = new Popup(_viewer, _viewer.getTextWidget(), doc, bracketAt(open));
            created = true;
        } catch (RuntimeException | BadLocationException e) {
            created = false;
        }
        assertEquals(before + (created ? 1 : 0), shells(), "shells after popup creation (created=" + created + ")"); //$NON-NLS-1$ //$NON-NLS-2$

        if (_popup != null) {
            _popup.dispose();
            _popup = null;
        }
        assertEquals(before, shells(), "shells after popup dispose"); //$NON-NLS-1$
    }

    /** Core-15 */
    @Test
    void popupStylesKeepGaps() throws BadLocationException {
        final String text = "int a;\nabc def ghi {\nint b;\n"; //$NON-NLS-1$
        final Document doc = setDocument(text);
        final StyledText parentSt = _viewer.getTextWidget();
        final int line1 = doc.getLineOffset(1);
        // two styles on the bracket's line with an unstyled gap between them: "abc" and "ghi"
        parentSt.setStyleRanges(new StyleRange[] { new StyleRange(line1, 3, new Color(255, 0, 0), null),
                new StyleRange(line1 + 8, 3, new Color(0, 0, 255), null) });

        _popup = new Popup(_viewer, parentSt, doc, bracketAt(text.indexOf('{')));
        final StyledText popupSt = _popup.getTextWidgetForTest();
        final String popupText = popupSt.getText();
        final int popupLine1 = popupText.indexOf("abc"); //$NON-NLS-1$
        assertTrue(popupLine1 > 0, () -> "popup text: " + popupText); //$NON-NLS-1$

        final int[] starts = Arrays.stream(popupSt.getStyleRanges()).mapToInt(r -> r.start).toArray();
        assertEquals(Arrays.toString(new int[] { popupLine1, popupLine1 + 8 }), Arrays.toString(starts), "style starts in the popup"); //$NON-NLS-1$
    }

    /** stage 0 baseline item 6: the popup must not depend on "show matching pairs near the hover point". */
    @Test
    void popupShownWithoutHoverHighlighting() throws BadLocationException {
        // the minimal part has no ITextEditor adapter and its input no IResource adapter: Init reports both
        _guard.allow(Messages.BracketsHighlighter_UnableToGetEditor);
        _guard.allow(Messages.BracketsHighlighter_UnableToGetResource);
        _store.setValue(_base + PreferencesConstants.Hovering.Enable, false);
        _store.setValue(_base + PreferencesConstants.Hovering.PopupEnable, true);
        _store.setValue(_base + PreferencesConstants.Hovering.PopupOnlyWithoutHint, false);

        final StringBuilder sb = new StringBuilder("void f() {\n"); //$NON-NLS-1$
        for (int i = 0; i < 40; i++) {
            sb.append("    a").append(i).append("();\n"); //$NON-NLS-1$ //$NON-NLS-2$
        }
        sb.append("}\n"); //$NON-NLS-1$
        final Document doc = setDocument(sb.toString());
        final BraceProcessor processor = new BraceProcessor(doc);
        _highlighter = new BracketsHighlighter();
        assertTrue(_highlighter.Init(processor, new MinimalEditorPart(new PlainInput()), doc, _viewer, new ProcessorConfiguration(PROCESSOR)),
                "Init on a ProjectionViewer"); //$NON-NLS-1$
        assertTrue(UiWait.waitUntil(_display, () -> processor.runs.get() >= 1, WAIT_MS), "processing started"); //$NON-NLS-1$

        final StyledText st = _viewer.getTextWidget();
        final int close = doc.get().lastIndexOf('}');
        _viewer.revealRange(close, 1);
        st.setTopIndex(doc.getLineOfOffset(close) - 2);
        UiWait.pump(_display, 50);
        assertTrue(_viewer.getTopIndex() > 0, "the opening '{' line is scrolled out of view"); //$NON-NLS-1$

        final int before = shells();
        final Point p = st.getLocationAtOffset(_viewer.modelOffset2WidgetOffset(close));
        final Event hover = new Event();
        hover.x = p.x + 1;
        hover.y = p.y + st.getLineHeight() / 2;
        // the result of the processing reaches the highlighter asynchronously: hover until the popup appears
        assertTrue(UiWait.waitUntil(_display, () -> {
            st.notifyListeners(SWT.MouseHover, hover);
            return shells() == before + 1;
        }, WAIT_MS), () -> "popup shown, shells " + before + " -> " + shells()); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(0, _guard.errors(), () -> "logged problems: " + _guard.notAllowed()); //$NON-NLS-1$
    }
}
