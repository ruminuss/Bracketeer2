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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.source.SourceViewer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import bracketeer3.Activator;
import bracketeer3.common.BracketsPair;
import bracketeer3.common.Hint;
import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.extensionpoint.BracketeerProcessor;
import bracketeer3.preferences.PreferencesConstants;
import bracketeer3.testutil.ErrorLogGuard;
import bracketeer3.testutil.UiWait;

/**
 * Applying a result on the UI thread must stay fast for a large file (stage 1 gate: U p95 at most 10 ms). The document
 * has the shape of the generated {@code Big.java} of {@code tools/stage1/New-LargeSources.ps1} (500 methods, about
 * 9,500 lines); the processor pairs the braces and adds a hint to every block of four lines or more, which gives about
 * 3,500 pairs (each one twice in the result, as from the JDT processor), 2,000 hints and 11,000 positions, close to what
 * the JDT processor gives on that file (3,800 pairs, 1,700 hints).
 * <p>
 * The bounds are generous so they hold on a slow or busy build machine and still catch a quadratic regression: 50 ms
 * for an apply after a small edit (median), where the code before the fix took about 200 ms on the development machine
 * and the fixed code takes 2 to 5 ms; 500 ms for the first apply, a structural edit and a replaced text (before: about
 * 290, 200 and 1,000 ms; after: about 45, 5 and 25 ms). Those three are single samples, so their bound only guards
 * against a gross regression; the median keeps the tight bound.
 */
public class ApplyPerformanceTest {
    private static final int METHODS = 500;
    /** Bound for one apply of an (almost) unchanged large result, container only. */
    private static final long APPLY_BOUND_MS = 50;
    /** Bound for a single-sample apply (first apply, structural edit, replaced text). */
    private static final long SINGLE_APPLY_BOUND_MS = 500;
    /** Bound for the U value (apply plus highlighter) measured as in production. */
    private static final long U_BOUND_MS = 50;
    /** Bound for one paint of the visible part of a large document with hints shown. */
    private static final long PAINT_BOUND_MS = 20;
    private static final long WAIT_MS = 20_000;
    private static final String PROCESSOR = "Test"; //$NON-NLS-1$
    private static final String TIMING_PROP = "bracketeer3.timing"; //$NON-NLS-1$

    /** Port of New-LargeSources.ps1 (Java part). */
    static String bigJava(final int methods) {
        final String[] body = { "if (n > %d) {", //$NON-NLS-1$
                "    for (int i = 0; i < n; i++) {", //$NON-NLS-1$
                "        while (s < i + %d) {", //$NON-NLS-1$
                "            if ((s %% 2) == 0) {", //$NON-NLS-1$
                "                s += i;", //$NON-NLS-1$
                "            } else {", //$NON-NLS-1$
                "                s += 1;", //$NON-NLS-1$
                "            }", //$NON-NLS-1$
                "        }", //$NON-NLS-1$
                "        if (s > 1000) {", //$NON-NLS-1$
                "            s -= (i * 2);", //$NON-NLS-1$
                "        }", //$NON-NLS-1$
                "    }", //$NON-NLS-1$
                "}" }; //$NON-NLS-1$
        final StringBuilder sb = new StringBuilder();
        sb.append("public class Big {\n"); //$NON-NLS-1$
        for (int m = 0; m < methods; m++) {
            sb.append("    public static int method").append(m).append("(int n) {\n"); //$NON-NLS-1$ //$NON-NLS-2$
            sb.append("        int s = 0;\n"); //$NON-NLS-1$
            for (final String l : body) {
                sb.append("        ").append(l.replace("%%", "%").replace("%d", Integer.toString(m))).append('\n'); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
            }
            sb.append("        return s;\n"); //$NON-NLS-1$
            sb.append("    }\n"); //$NON-NLS-1$
            sb.append('\n');
        }
        sb.append("}\n"); //$NON-NLS-1$
        return sb.toString();
    }

    /** Pairs the braces (each pair twice); a block of four lines or more gets a hint at its closing brace. */
    static final class BlockProcessor extends BracketeerProcessor {
        BlockProcessor(final IDocument doc) {
            super(doc);
        }

        @Override
        protected void processDocument(final IDocument doc, final IBracketeerProcessingContainer container) {
            try {
                fill(doc.get(), container);
            } catch (final BadLocationException e) {
                throw new IllegalStateException(e);
            }
        }

        static void fill(final String text, final IBracketeerProcessingContainer container) throws BadLocationException {
            final Deque<Integer> stack = new ArrayDeque<>();
            int line = 0;
            final List<Integer> lineOfOffset = new ArrayList<>();
            for (int i = 0; i < text.length(); i++) {
                final char c = text.charAt(i);
                if (c == '{') {
                    stack.push(i);
                    lineOfOffset.add(line);
                } else if (c == '}' && !stack.isEmpty()) {
                    final int open = stack.pop();
                    final int openLine = lineOfOffset.remove(lineOfOffset.size() - 1);
                    // twice, as the JDT and CDT processors do (their bracket scan finds a pair at both brackets)
                    container.add(new BracketsPair(open, '{', i, '}'));
                    container.add(new BracketsPair(open, '{', i, '}'));
                    if (line - openLine >= 3) {
                        final int lineStart = text.lastIndexOf('\n', open) + 1;
                        int origin = lineStart;
                        while (Character.isWhitespace(text.charAt(origin))) {
                            origin++;
                        }
                        final String txt = text.substring(origin, open).trim();
                        final String type = txt.startsWith("public") ? "method" : txt.substring(0, txt.indexOf(' ')); //$NON-NLS-1$ //$NON-NLS-2$
                        container.add(new Hint(type, origin, i, txt));
                    }
                } else if (c == '\n') {
                    line++;
                }
            }
        }
    }

    private static ProcessingResult resultFor(final String text, final long generation) throws BadLocationException {
        final ProcessingResult r = new ProcessingResult(generation);
        BlockProcessor.fill(text, r);
        r.freeze();
        return r;
    }

    /** Offset of an edit in the middle of the document that does not touch a bracket or a hint text. */
    private static int editOffset(final String text) {
        final int i = text.indexOf("s += i;", text.length() / 2); //$NON-NLS-1$
        return i + "s += i".length(); //$NON-NLS-1$
    }

    private Display _display;
    private ErrorLogGuard _guard;

    @BeforeEach
    void setUp() {
        _display = Display.getDefault();
        _guard = new ErrorLogGuard();
    }

    @AfterEach
    void tearDown() {
        try {
            System.clearProperty(TIMING_PROP);
            ProcessingTimer.resetForTest();
            UiWait.pump(_display, 100);
            assertEquals(0, _guard.errors(), () -> "logged problems: " + _guard.notAllowed()); //$NON-NLS-1$
        } finally {
            _guard.close();
        }
    }

    /** The container alone: first apply, then an apply after a one-character edit, several times. */
    @Test
    void applyOfLargeResultIsFast() throws Exception {
        final String text = bigJava(METHODS);
        final Document doc = new Document(text);
        final BracketeerProcessingContainer container = new BracketeerProcessingContainer(doc);
        try {
            final ProcessingResult first = resultFor(text, 1);
            assertTrue(first.pairs().size() > 6000 && first.hints().size() > 1500, "result shape: " + first.pairs().size() + " pairs, " //$NON-NLS-1$ //$NON-NLS-2$
                    + first.hints().size() + " hints"); //$NON-NLS-1$

            long t = System.nanoTime();
            container.apply(first);
            final long firstMs = (System.nanoTime() - t) / 1_000_000;
            assertEquals(first.pairs().size() / 2, container.getBracketPairs().size());
            assertEquals(first.hints().size(), container.getHints().size());

            final long[] again = new long[5];
            for (int k = 0; k < again.length; k++) {
                doc.replace(editOffset(doc.get()), 0, " "); //$NON-NLS-1$
                final ProcessingResult next = resultFor(doc.get(), 2 + k);
                t = System.nanoTime();
                container.apply(next);
                again[k] = (System.nanoTime() - t) / 1_000_000;
                assertEquals(next.pairs().size() / 2, container.getBracketPairs().size());
                assertEquals(next.hints().size(), container.getHints().size());
            }
            // a structural edit: the inserted brace changes the pairing of the rest of the document
            doc.replace(editOffset(doc.get()), 0, "{"); //$NON-NLS-1$
            final ProcessingResult changed = resultFor(doc.get(), 10);
            t = System.nanoTime();
            container.apply(changed);
            final long changedMs = (System.nanoTime() - t) / 1_000_000;
            assertEquals(changed.pairs().size() / 2, container.getBracketPairs().size());
            assertEquals(changed.hints().size(), container.getHints().size());

            // everything changes: the whole text is replaced (as by a formatter), so every item is replaced
            doc.set(bigJava(METHODS).replace("    ", "  ")); //$NON-NLS-1$ //$NON-NLS-2$
            final ProcessingResult replaced = resultFor(doc.get(), 11);
            t = System.nanoTime();
            container.apply(replaced);
            final long replacedMs = (System.nanoTime() - t) / 1_000_000;
            assertEquals(replaced.pairs().size() / 2, container.getBracketPairs().size());
            assertEquals(replaced.hints().size(), container.getHints().size());

            System.out.println("ApplyPerformanceTest: first apply " + firstMs + " ms, after edit " + Arrays.toString(again) //$NON-NLS-1$ //$NON-NLS-2$
                    + " ms, after structural edit " + changedMs + " ms, after replacing the text " + replacedMs + " ms"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
            Arrays.sort(again);
            final long median = again[again.length / 2];
            assertTrue(median < APPLY_BOUND_MS, "apply after an edit took " + median + " ms (median)"); //$NON-NLS-1$ //$NON-NLS-2$
            assertTrue(firstMs < SINGLE_APPLY_BOUND_MS, "first apply took " + firstMs + " ms"); //$NON-NLS-1$ //$NON-NLS-2$
            assertTrue(changedMs < SINGLE_APPLY_BOUND_MS, "apply after a structural edit took " + changedMs + " ms"); //$NON-NLS-1$ //$NON-NLS-2$
            assertTrue(replacedMs < SINGLE_APPLY_BOUND_MS, "apply after replacing the text took " + replacedMs + " ms"); //$NON-NLS-1$ //$NON-NLS-2$
        } finally {
            container.dispose();
        }
    }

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

    private static List<Long> uValues(final Path csv) throws Exception {
        return values(csv, "U"); //$NON-NLS-1$
    }

    /** Values of the given event in the timing CSV. */
    private static List<Long> values(final Path csv, final String event) throws Exception {
        ProcessingTimer.flush();
        final List<Long> ret = new ArrayList<>();
        if (!Files.exists(csv)) {
            return ret;
        }
        for (final String line : Files.readAllLines(csv)) {
            final String[] cols = line.split(","); //$NON-NLS-1$
            if (cols.length == 4 && event.equals(cols[1])) {
                ret.add(Long.parseLong(cols[3]));
            }
        }
        return ret;
    }

    /** The production path: job, asyncExec, apply, highlighter rebuild with hints shown; U as recorded for the gate. */
    @Test
    void uOfLargeDocumentInHighlighterIsSmall() throws Exception {
        _guard.allow(Messages.BracketsHighlighter_UnableToGetEditor);
        _guard.allow(Messages.BracketsHighlighter_UnableToGetResource);
        setSurroundingDefaults();

        final Path csv = Files.createTempFile("apply-perf", ".csv"); //$NON-NLS-1$ //$NON-NLS-2$
        Files.delete(csv);
        System.setProperty(TIMING_PROP, csv.toString());
        ProcessingTimer.resetForTest();

        final Shell shell = new Shell(_display);
        final BracketsHighlighter highlighter = new BracketsHighlighter();
        try {
            final SourceViewer viewer = new SourceViewer(shell, null, SWT.NONE);
            final Document doc = new Document(bigJava(METHODS));
            viewer.setDocument(doc);
            final ProcessorConfiguration conf = hintsShownConfiguration();
            assertTrue(highlighter.Init(new BlockProcessor(doc), new MinimalEditorPart(new PlainInput()), doc, viewer, conf), "Init"); //$NON-NLS-1$
            viewer.getTextWidget().setCaretOffset(editOffset(doc.get()));

            assertTrue(UiWait.waitUntil(_display, () -> uCount(csv) >= 1, WAIT_MS), "first result applied"); //$NON-NLS-1$
            final int edits = 12;
            for (int k = 0; k < edits; k++) {
                final int before = uCount(csv);
                doc.replace(editOffset(doc.get()), 0, " "); //$NON-NLS-1$
                assertTrue(UiWait.waitUntil(_display, () -> uCount(csv) > before, WAIT_MS), "result after edit " + k + " applied"); //$NON-NLS-1$ //$NON-NLS-2$
            }
            final List<Long> u = uValues(csv);
            final long[] ms = new long[u.size()];
            for (int i = 0; i < ms.length; i++) {
                ms[i] = u.get(i) / 1_000_000;
            }
            System.out.println("ApplyPerformanceTest: U in highlighter " + Arrays.toString(ms) + " ms"); //$NON-NLS-1$ //$NON-NLS-2$
            // the values after edits (the first apply adds everything and is allowed more)
            final long[] afterEdits = Arrays.copyOfRange(ms, 1, ms.length);
            Arrays.sort(afterEdits);
            final long median = afterEdits[afterEdits.length / 2];
            assertTrue(median < U_BOUND_MS, "U after an edit " + median + " ms (median)"); //$NON-NLS-1$ //$NON-NLS-2$
        } finally {
            highlighter.dispose();
            shell.dispose();
            Files.deleteIfExists(csv);
        }
    }

    private static void setSurroundingDefaults() {
        final IPreferenceStore store = Activator.getDefault().getPreferenceStore();
        final String base = PreferencesConstants.preferencePath(PROCESSOR);
        store.setDefault(base + PreferencesConstants.Surrounding.Enable, true);
        store.setDefault(base + PreferencesConstants.Surrounding.NumBracketsToShow, PreferencesConstants.MAX_PAIRS);
        store.setDefault(base + PreferencesConstants.Surrounding.MinDistanceBetweenBrackets, 1);
        store.setDefault(base + PreferencesConstants.Surrounding.ShowBrackets, "(){}"); //$NON-NLS-1$
    }

    /** Configuration that shows the hints {@link BlockProcessor} produces. */
    private static ProcessorConfiguration hintsShownConfiguration() {
        final ProcessorConfiguration conf = new ProcessorConfiguration(PROCESSOR);
        for (final String type : List.of("method", "if", "for", "while")) { //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
            final ProcessorConfiguration.HintConfiguration h = conf.getHintConfiguration();
            h.setAttr(type, PreferencesConstants.Hints.WhenToShow.SHOW_IN_EDITOR, "true"); //$NON-NLS-1$
            h.setAttr(type, PreferencesConstants.Hints.WhenToShow.MIN_LINES_DISTANCE, "2"); //$NON-NLS-1$
            h.setAttr(type, PreferencesConstants.Hints.Display.STRIP_WHITESPACE, "false"); //$NON-NLS-1$
            h.setAttr(type, PreferencesConstants.Hints.Display.MAX_LENGTH, "30"); //$NON-NLS-1$
            h.setAttr(type, PreferencesConstants.Hints.Display.Ellipsis.ATTR, PreferencesConstants.Hints.Display.Ellipsis.VAL_END);
            h.setAttr(type, PreferencesConstants.Hints.Font.ITALIC, "false"); //$NON-NLS-1$
            h.setColor(type, true, new RGB(0, 0, 0));
            h.setColor(type, false, new RGB(255, 255, 255));
        }
        return conf;
    }

    /**
     * Painting the visible part of a large document must not cost time per hint in the whole document: each paint is
     * on the UI thread and happens on every keystroke (it took up to a second in a 9,500-line file).
     */
    @Test
    void paintOfLargeDocumentIsFast() throws Exception {
        _guard.allow(Messages.BracketsHighlighter_UnableToGetEditor);
        _guard.allow(Messages.BracketsHighlighter_UnableToGetResource);
        setSurroundingDefaults();

        final Path csv = Files.createTempFile("paint-perf", ".csv"); //$NON-NLS-1$ //$NON-NLS-2$
        Files.delete(csv);
        System.setProperty(TIMING_PROP, csv.toString());
        ProcessingTimer.resetForTest();

        final Shell shell = new Shell(_display);
        final BracketsHighlighter highlighter = new BracketsHighlighter();
        try {
            shell.setLayout(new FillLayout());
            final SourceViewer viewer = new SourceViewer(shell, null, SWT.V_SCROLL | SWT.H_SCROLL);
            final Document doc = new Document(bigJava(METHODS));
            viewer.setDocument(doc);
            shell.setSize(800, 600);
            shell.open();
            assertTrue(highlighter.Init(new BlockProcessor(doc), new MinimalEditorPart(new PlainInput()), doc, viewer, hintsShownConfiguration()), "Init"); //$NON-NLS-1$
            assertTrue(UiWait.waitUntil(_display, () -> uCount(csv) >= 1, WAIT_MS), "first result applied"); //$NON-NLS-1$

            final StyledText text = viewer.getTextWidget();
            text.setTopIndex(doc.getNumberOfLines() / 2);
            final int paints = 10;
            final int before = values(csv, "P").size(); //$NON-NLS-1$
            // call paintControl directly with the viewport as clipping area: OS paint events are not delivered
            // reliably in headless CI (xvfb), and the cost being measured is entirely inside paintControl
            final Image image = new Image(_display, 800, 600);
            final GC gc = new GC(image);
            try {
                for (int k = 0; k < paints; k++) {
                    final Event e = new Event();
                    e.widget = text;
                    e.display = _display;
                    e.gc = gc;
                    e.x = 0;
                    e.y = 0;
                    e.width = 800;
                    e.height = 600;
                    highlighter.paintControl(new PaintEvent(e));
                }
            } finally {
                gc.dispose();
                image.dispose();
            }
            final List<Long> p = values(csv, "P"); //$NON-NLS-1$
            assertEquals(paints, p.size() - before, "paints recorded"); //$NON-NLS-1$
            final long[] ms = p.subList(before, p.size()).stream().mapToLong(v -> v / 1_000_000).sorted().toArray();
            System.out.println("ApplyPerformanceTest: paint " + Arrays.toString(ms) + " ms"); //$NON-NLS-1$ //$NON-NLS-2$
            final long median = ms[ms.length / 2];
            assertTrue(median < PAINT_BOUND_MS, "paint took " + median + " ms (median)"); //$NON-NLS-1$ //$NON-NLS-2$
        } finally {
            highlighter.dispose();
            shell.dispose();
            Files.deleteIfExists(csv);
        }
    }

    private static int uCount(final Path csv) {
        try {
            return uValues(csv).size();
        } catch (final Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
