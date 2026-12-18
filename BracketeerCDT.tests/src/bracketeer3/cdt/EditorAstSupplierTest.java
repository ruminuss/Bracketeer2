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
package bracketeer3.cdt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import org.eclipse.cdt.core.CCorePlugin;
import org.eclipse.cdt.core.dom.IPDOMManager;
import org.eclipse.cdt.core.index.IIndex;
import org.eclipse.cdt.core.index.IndexFilter;
import org.eclipse.cdt.core.model.ICProject;
import org.eclipse.cdt.ui.CUIPlugin;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.Position;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import bracketeer3.cdt.EditorAstSupplier.Source;
import bracketeer3.cdt.testutil.CdtErrorLogGuard;
import bracketeer3.cdt.testutil.CppProjects;
import bracketeer3.cdt.testutil.RecordingContainer;
import bracketeer3.common.BracketsPair;
import bracketeer3.common.Hint;
import bracketeer3.common.MutableBool;
import bracketeer3.extensionpoint.BracketeerProcessor;

/**
 * CDT-3, CDT-5, CDT-7: the processor of a C/C++ editor parses the editor's working copy with the project index
 * (macros of indexed headers are known, indexed headers are not parsed) and skips nodes of other files. Needs the
 * workbench (UI harness); processing runs off the UI thread while the test pumps the display.
 */
public class EditorAstSupplierTest {
    private static final long TIMEOUT_MS = 30_000;

    private static final String CONFIG_H = "#define FOO_VERSION 3\n"; //$NON-NLS-1$
    private static final String ACTIVE_SRC = "#include \"config.h\"\n#if FOO_VERSION >= 3\nint f() { for(;;) { break; } }\n#endif\n"; //$NON-NLS-1$

    private final List<ICProject> _projects = new ArrayList<>();
    private IWorkbenchPage _page;

    @BeforeEach
    void setUp() {
        _page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
        assertNotNull(_page, "no active page"); //$NON-NLS-1$
    }

    @AfterEach
    void tearDown() throws CoreException {
        _page.closeAllEditors(false);
        CoreException first = null;
        for (final ICProject p : _projects) {
            try {
                CppProjects.delete(p);
            } catch (final CoreException e) {
                first = first == null ? e : first;
            }
        }
        if (first != null) {
            throw first;
        }
    }

    @Test
    void headerMacroMakesCodeActive() throws Exception {
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final ICProject project = createProject(IPDOMManager.ID_FAST_INDEXER);
            CppProjects.createFile(project, "config.h", CONFIG_H); //$NON-NLS-1$
            final IFile main = CppProjects.createFile(project, "main.cpp", ACTIVE_SRC); //$NON-NLS-1$
            joinIndexer(project);
            assertIndexKnowsMacro(project, "FOO_VERSION"); //$NON-NLS-1$

            final IEditorPart editor = openEditor(main);
            final BracketeerCdtProcessor processor = createProcessor(editor);
            final RecordingContainer container = process(processor);

            assertEquals(Source.INDEXED, supplierOf(processor).lastSource());
            final int open = ACTIVE_SRC.indexOf('{');
            final int close = ACTIVE_SRC.lastIndexOf('}');
            assertTrue(container.pairOffsets().contains(open + "-" + close), () -> "f's braces paired: " + container.pairOffsets()); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals(1, container.hintsOfType("function").size(), () -> "function hints: " + container.hints()); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals(1, container.hintsOfType("break-for").size(), () -> "break-for hints: " + container.hints()); //$NON-NLS-1$ //$NON-NLS-2$
            assertNoLog(guard);
        }
    }

    @Test
    void inactiveRegionMatchesCEditor() throws Exception {
        final String src = "#include \"config.h\"\n#if FOO_VERSION < 3\nint g() { (\n#endif\nint h() { ) }\n"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final ICProject project = createProject(IPDOMManager.ID_FAST_INDEXER);
            CppProjects.createFile(project, "config.h", CONFIG_H); //$NON-NLS-1$
            final IFile main = CppProjects.createFile(project, "main.cpp", src); //$NON-NLS-1$
            joinIndexer(project);
            assertIndexKnowsMacro(project, "FOO_VERSION"); //$NON-NLS-1$

            final BracketeerCdtProcessor processor = createProcessor(openEditor(main));
            final RecordingContainer container = process(processor);

            assertEquals(Source.INDEXED, supplierOf(processor).lastSource());
            final int lonely = src.indexOf("{ (") + 2; //$NON-NLS-1$
            assertFalse(container.singleOffsets().contains(lonely), () -> "'(' in the inactive region: " + container.singleOffsets()); //$NON-NLS-1$
            // positive control: the unmatched ')' in the active code is reported, so the processing ran
            final int active = src.indexOf(") }"); //$NON-NLS-1$
            assertTrue(container.singleOffsets().contains(active), () -> "')' in the active code: " + container.singleOffsets()); //$NON-NLS-1$
            assertEquals(1, container.singleOffsets().size(), () -> "single brackets: " + container.singleOffsets()); //$NON-NLS-1$
            assertNoLog(guard);
        }
    }

    @Test
    void headerMacroFunctionGetsHint() throws Exception {
        final String src = "#include \"test.h\"\nTEST(S, N) { for(;;) { break; } }\n"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final ICProject project = createProject(IPDOMManager.ID_FAST_INDEXER);
            CppProjects.createFile(project, "test.h", "#define TEST(a, b) void a##_##b()\n"); //$NON-NLS-1$ //$NON-NLS-2$
            final IFile main = CppProjects.createFile(project, "main.cpp", src); //$NON-NLS-1$
            joinIndexer(project);
            assertIndexKnowsMacro(project, "TEST"); //$NON-NLS-1$

            final RecordingContainer container = process(createProcessor(openEditor(main)));

            assertEquals(1, container.hintsOfType("break-for").size(), () -> "break-for hints: " + container.hints()); //$NON-NLS-1$ //$NON-NLS-2$
            assertNoLog(guard);
        }
    }

    @Test
    void headerNodesAreNotHinted() throws Exception {
        final String src = "#include \"h.h\"\nint f() { return h(); }\n"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final ICProject project = createProject(IPDOMManager.ID_FAST_INDEXER);
            CppProjects.createFile(project, "h.h", "inline int h() { for(;;) { break; } return 0; }\n"); //$NON-NLS-1$ //$NON-NLS-2$
            final IFile main = CppProjects.createFile(project, "main.cpp", src); //$NON-NLS-1$
            joinIndexer(project);

            final IEditorPart editor = openEditor(main);
            final IDocument doc = documentOf(editor);
            final RecordingContainer container = process(createProcessor(editor));

            final int length = doc.getLength();
            for (final Hint h : container.hints()) {
                assertInside(h.getOriginPositionRaw(), length, h);
                assertInside(h.getHintPositionRaw(), length, h);
            }
            for (final BracketsPair p : container.pairs()) {
                assertInside(p.getOpeningBracket().getPositionRaw(), length, p);
                assertInside(p.getClosingBracket().getPositionRaw(), length, p);
            }
            final List<Hint> functions = container.hintsOfType("function"); //$NON-NLS-1$
            assertEquals(1, functions.size(), () -> "function hints: " + container.hints()); //$NON-NLS-1$
            assertTrue(functions.get(0).getTxt().startsWith("f("), () -> "the hint of f: " + functions.get(0).getTxt()); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals(0, container.hintsOfType("break-for").size(), () -> "no hints of h: " + container.hints()); //$NON-NLS-1$ //$NON-NLS-2$
            assertNoLog(guard);
        }
    }

    @Test
    void includedBodyNodesAreSkipped() throws Exception {
        final String src = "int f() {\n#include \"body.inc\"\n}\n"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final ICProject project = createProject(IPDOMManager.ID_FAST_INDEXER);
            CppProjects.createFile(project, "body.inc", "for(;;) { break; }\n"); //$NON-NLS-1$ //$NON-NLS-2$
            final IFile main = CppProjects.createFile(project, "main.cpp", src); //$NON-NLS-1$
            joinIndexer(project);

            final RecordingContainer container = process(createProcessor(openEditor(main)));

            assertEquals(1, container.hints().size(), () -> "hints: " + container.hints()); //$NON-NLS-1$
            assertEquals(1, container.hintsOfType("function").size(), () -> "function hints: " + container.hints()); //$NON-NLS-1$ //$NON-NLS-2$
            assertNoLog(guard);
        }
    }

    @Test
    void unsavedEditIsParsed() throws Exception {
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final ICProject project = createProject(IPDOMManager.ID_FAST_INDEXER);
            final IFile main = CppProjects.createFile(project, "main.cpp", "int f() {\n}\n"); //$NON-NLS-1$ //$NON-NLS-2$
            joinIndexer(project);

            final IEditorPart editor = openEditor(main);
            final BracketeerCdtProcessor processor = createProcessor(editor);
            final IDocument doc = documentOf(editor);
            doc.replace(0, 0, "int a;\n"); //$NON-NLS-1$
            assertTrue(editor.isDirty(), "not saved"); //$NON-NLS-1$

            final RecordingContainer container = process(processor);

            final List<Hint> functions = container.hintsOfType("function"); //$NON-NLS-1$
            assertEquals(1, functions.size(), () -> "function hints: " + container.hints()); //$NON-NLS-1$
            assertEquals(doc.get().lastIndexOf('}'), functions.get(0).getHintPositionRaw().getOffset(), "hint at f's '}' in the edited text"); //$NON-NLS-1$
            assertNoLog(guard);
        }
    }

    @Test
    void noIndexStillGetsHints() throws Exception {
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final ICProject project = createProject(IPDOMManager.ID_NO_INDEXER);
            final IFile main = CppProjects.createFile(project, "main.cpp", "int f() {\n}\n"); //$NON-NLS-1$ //$NON-NLS-2$
            joinIndexer(project);

            final BracketeerCdtProcessor processor = createProcessor(openEditor(main));
            final RecordingContainer container = process(processor);

            assertEquals(Source.NO_INDEX, supplierOf(processor).lastSource());
            assertEquals(1, container.hintsOfType("function").size(), () -> "function hints: " + container.hints()); //$NON-NLS-1$ //$NON-NLS-2$
            assertNoLog(guard);
        }
    }

    @Test
    void indexerRunsAfterFailedRun() throws Exception {
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final ICProject project = createProject(IPDOMManager.ID_FAST_INDEXER);
            final IFile header = CppProjects.createFile(project, "config.h", CONFIG_H); //$NON-NLS-1$
            final IFile main = CppProjects.createFile(project, "main.cpp", ACTIVE_SRC); //$NON-NLS-1$
            joinIndexer(project);

            final IEditorPart editor = openEditor(main);
            final EditorAstSupplier supplier = new EditorAstSupplier(editor);
            final IDocument doc = documentOf(editor);
            final AtomicBoolean ran = new AtomicBoolean();
            final IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> runOffUiThread(() -> {
                supplier.withAst(doc, new MutableBool(false), ast -> {
                    ran.set(true);
                    throw new IllegalStateException("action failed"); //$NON-NLS-1$
                });
                return null;
            }));
            assertEquals("action failed", thrown.getMessage()); //$NON-NLS-1$
            assertTrue(ran.get(), "action ran"); //$NON-NLS-1$
            assertEquals(Source.INDEXED, supplier.lastSource());

            // the indexer needs the write lock: it would wait for ever on a read lock that was not released
            header.setContents(new ByteArrayInputStream("#define FOO_VERSION 4\n".getBytes(StandardCharsets.UTF_8)), true, false, null); //$NON-NLS-1$
            joinIndexer(project);
            assertNoLog(guard);
        }
    }

    @Test
    void cancelledRunDoesNotParse() throws Exception {
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final ICProject project = createProject(IPDOMManager.ID_FAST_INDEXER);
            final IFile main = CppProjects.createFile(project, "main.cpp", "int f() {\n}\n"); //$NON-NLS-1$ //$NON-NLS-2$
            joinIndexer(project);

            final IEditorPart editor = openEditor(main);
            final EditorAstSupplier supplier = new EditorAstSupplier(editor);
            final IDocument doc = documentOf(editor);
            final AtomicBoolean ran = new AtomicBoolean();

            runOffUiThread(() -> {
                supplier.withAst(doc, new MutableBool(true), ast -> ran.set(true));
                return null;
            });

            assertFalse(ran.get(), "action not called"); //$NON-NLS-1$
            assertEquals(Source.NONE, supplier.lastSource());
            assertNoLog(guard);
        }
    }

    /** Cancelled while waiting for the index lock (after the check at the start): no parse, no action. */
    @Test
    void cancelledAfterLockDoesNotRunAction() throws Exception {
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final ICProject project = createProject(IPDOMManager.ID_FAST_INDEXER);
            final IFile main = CppProjects.createFile(project, "main.cpp", "int f() {\n}\n"); //$NON-NLS-1$ //$NON-NLS-2$
            joinIndexer(project);

            final IEditorPart editor = openEditor(main);
            final EditorAstSupplier supplier = new EditorAstSupplier(editor);
            final IDocument doc = documentOf(editor);
            final AtomicBoolean ran = new AtomicBoolean();
            // not cancelled at the start, cancelled at every later look
            final AtomicInteger looks = new AtomicInteger();
            final MutableBool cancel = new MutableBool(false) {
                @Override
                public boolean get() {
                    return looks.incrementAndGet() > 1;
                }
            };

            runOffUiThread(() -> {
                supplier.withAst(doc, cancel, ast -> ran.set(true));
                return null;
            });

            assertEquals(2, looks.get(), "the flag was looked at at the start and after the lock"); //$NON-NLS-1$
            assertFalse(ran.get(), "action not called"); //$NON-NLS-1$
            assertEquals(Source.NONE, supplier.lastSource());
            // the lock was released: the indexer needs the write lock
            joinIndexer(project);
            assertNoLog(guard);
        }
    }

    private ICProject createProject(final String indexerId) throws CoreException {
        final ICProject project = CppProjects.create("bracketeer3-cdt-astsupplier-" + System.nanoTime(), indexerId); //$NON-NLS-1$
        _projects.add(project);
        return project;
    }

    private static void joinIndexer(final ICProject project) {
        assertTrue(CppProjects.joinIndexer(project), "indexer finished within the timeout"); //$NON-NLS-1$
    }

    /** Precondition: a failure here is a test setup problem (no index), not a processor problem. */
    private static void assertIndexKnowsMacro(final ICProject project, final String macro) throws Exception {
        final IIndex index = CCorePlugin.getIndexManager().getIndex(project);
        index.acquireReadLock();
        try {
            assertTrue(index.findMacros(macro.toCharArray(), IndexFilter.ALL, new NullProgressMonitor()).length > 0,
                    "setup: the index knows the macro " + macro); //$NON-NLS-1$
        } finally {
            index.releaseReadLock();
        }
    }

    private static void assertInside(final Position pos, final int docLength, final Object what) {
        assertTrue(pos.getOffset() >= 0 && pos.getOffset() < docLength, () -> what + " at " + pos.getOffset() + " outside the document of length " //$NON-NLS-1$ //$NON-NLS-2$
                + docLength);
    }

    private static void assertNoLog(final CdtErrorLogGuard guard) {
        assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed()); //$NON-NLS-1$
    }

    private IEditorPart openEditor(final IFile file) throws CoreException {
        final IEditorPart editor = IDE.openEditor(_page, file, CUIPlugin.EDITOR_ID);
        assertNotNull(editor);
        return editor;
    }

    private static IDocument documentOf(final IEditorPart editor) {
        final IDocument doc = CUIPlugin.getDefault().getDocumentProvider().getDocument(editor.getEditorInput());
        assertNotNull(doc, "editor document"); //$NON-NLS-1$
        return doc;
    }

    private static BracketeerCdtProcessor createProcessor(final IEditorPart editor) {
        final BracketeerProcessor processor = new BracketeerProcessorsFactory().createProcessorFor(editor, documentOf(editor));
        return assertInstanceOf(BracketeerCdtProcessor.class, processor);
    }

    private static EditorAstSupplier supplierOf(final BracketeerCdtProcessor processor) {
        return assertInstanceOf(EditorAstSupplier.class, processor.astSupplier());
    }

    private static RecordingContainer process(final BracketeerProcessor processor) throws Exception {
        final RecordingContainer container = new RecordingContainer();
        final boolean completed = runOffUiThread(() -> processor.process(container));
        assertTrue(completed, "processing completed without cancel"); //$NON-NLS-1$
        return container;
    }

    /** Runs the task on another thread and pumps the display until it ends, failing after {@link #TIMEOUT_MS}. */
    private static <T> T runOffUiThread(final Callable<T> task) throws Exception {
        final FutureTask<T> future = new FutureTask<>(task);
        final Thread thread = new Thread(future, "bracketeer3-test-processing"); //$NON-NLS-1$
        thread.setDaemon(true);
        thread.start();
        waitUntil(future::isDone, "processing thread"); //$NON-NLS-1$
        try {
            return future.get();
        } catch (final ExecutionException e) {
            if (e.getCause() instanceof final Exception cause) {
                throw cause;
            }
            throw e;
        }
    }

    private static void waitUntil(final BooleanSupplier condition, final String what) {
        final Display display = Display.getCurrent();
        final long end = System.currentTimeMillis() + TIMEOUT_MS;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > end) {
                throw new AssertionError("timed out waiting for: " + what); //$NON-NLS-1$
            }
            if (!display.readAndDispatch()) {
                display.timerExec(10, () -> {
                });
                display.sleep();
            }
        }
    }
}
