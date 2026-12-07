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
package bracketeer3.jdt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.BooleanSupplier;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jdt.core.ICompilationUnit;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.ITypeRoot;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.ui.JavaUI;
import org.eclipse.jdt.ui.SharedASTProvider;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.IDocument;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import bracketeer3.common.Hint;
import bracketeer3.common.MutableBool;
import bracketeer3.extensionpoint.BracketeerProcessor;
import bracketeer3.jdt.EditorAstSupplier.Source;
import bracketeer3.jdt.testutil.JavaProjects;
import bracketeer3.jdt.testutil.JavaSources;
import bracketeer3.jdt.testutil.JdtErrorLogGuard;
import bracketeer3.jdt.testutil.RecordingContainer;

/**
 * JDT-2, JDT-11: the processor of a Java editor uses the editor's shared AST when it is already built, or parses
 * with statements recovery when there is none (it never waits for it). Needs the workbench (UI harness);
 * processing runs off the UI thread while the test pumps the display, as the shared AST provider may need the UI
 * thread to make progress.
 */
public class EditorAstSupplierTest {
    private static final long TIMEOUT_MS = 30_000;

    private static final String METHOD_SRC = "class A {\n    void f() {\n        int x = 1;\n    }\n}\n"; //$NON-NLS-1$
    private static final String SYNTAX_ERROR_SRC = "class A { void f() { for (int i = 0; i < 3; i++) { int x = ; } } }"; //$NON-NLS-1$

    private IJavaProject _project;
    private IWorkbenchPage _page;

    @BeforeEach
    void setUp() throws CoreException {
        _project = JavaProjects.create("bracketeer3-astsupplier-" + System.nanoTime()); //$NON-NLS-1$
        _page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
        assertNotNull(_page, "no active page"); //$NON-NLS-1$
    }

    @AfterEach
    void tearDown() throws CoreException {
        _page.closeAllEditors(false);
        JavaProjects.delete(_project);
    }

    @SuppressWarnings("deprecation") // SharedASTProvider, as in EditorAstSupplier
    @Test
    void sharedAstUsedForActiveEditor() throws Exception {
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            final IEditorPart editor = openEditor(JavaProjects.createUnit(_project, "A.java", METHOD_SRC)); //$NON-NLS-1$
            final BracketeerJdtProcessor processor = createProcessor(editor);
            // the supplier does not wait for the shared AST, so have the provider build it first
            final ITypeRoot root = JavaUI.getEditorInputTypeRoot(editor.getEditorInput());
            assertNotNull(runOffUiThread(() -> SharedASTProvider.getAST(root, SharedASTProvider.WAIT_YES, null)), "primed shared AST"); //$NON-NLS-1$

            final RecordingContainer container = process(processor);

            assertEquals(Source.SHARED, supplierOf(processor).lastSource());
            assertFalse(container.hintsOfType("function").isEmpty(), "function hints"); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed()); //$NON-NLS-1$
        }
    }

    @SuppressWarnings("deprecation") // SharedASTProvider, as in EditorAstSupplier
    @Test
    void parsedWhenNoSharedAstIsCached() throws Exception {
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            final IEditorPart editor = openEditor(JavaProjects.createUnit(_project, "A.java", METHOD_SRC)); //$NON-NLS-1$
            final EditorAstSupplier supplier = new EditorAstSupplier(editor);
            final IDocument doc = documentOf(editor);
            final ITypeRoot root = JavaUI.getEditorInputTypeRoot(editor.getEditorInput());
            // an edit drops the cached shared AST until the reconciler (500 ms delay) has run again
            doc.replace(doc.get().indexOf('1'), 1, "12"); //$NON-NLS-1$
            assertNull(SharedASTProvider.getAST(root, SharedASTProvider.WAIT_NO, null), "no shared AST right after the edit"); //$NON-NLS-1$

            // on the UI thread without pumping: nothing can rebuild the shared AST meanwhile, and a wait for the
            // reconciler would show as a long call
            final long start = System.nanoTime();
            final CompilationUnit cu = supplier.get(doc, new CancelMonitor(new MutableBool(false)));
            final long elapsedMs = (System.nanoTime() - start) / 1_000_000;

            assertNotNull(cu, "parsed AST"); //$NON-NLS-1$
            assertEquals(Source.PARSED, supplier.lastSource());
            assertTrue(EditorAstSupplier.matchesDocument(cu, doc), "AST of the edited text"); //$NON-NLS-1$
            assertTrue(elapsedMs < 2_000, () -> "did not wait for the reconciler, took " + elapsedMs + " ms"); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed()); //$NON-NLS-1$
        }
    }

    @Test
    void syntaxErrorKeepsLoopHints() throws Exception {
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            final IEditorPart editor = openEditor(JavaProjects.createUnit(_project, "A.java", SYNTAX_ERROR_SRC)); //$NON-NLS-1$

            final RecordingContainer container = process(createProcessor(editor));

            assertEquals(1, container.hintsOfType("for").size(), "for hints"); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed()); //$NON-NLS-1$
        }
    }

    @Test
    void parsedWithRecoveryWhenNotActive() throws Exception {
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            final IEditorPart editorA = openEditor(JavaProjects.createUnit(_project, "A.java", SYNTAX_ERROR_SRC)); //$NON-NLS-1$
            final IEditorPart editorB = openEditor(JavaProjects.createUnit(_project, "B.java", "class B { }\n")); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals(editorB, _page.getActiveEditor(), "B is the active editor"); //$NON-NLS-1$

            final EditorAstSupplier supplier = new EditorAstSupplier(editorA);
            final IDocument docA = documentOf(editorA);
            final CompilationUnit cu = runOffUiThread(() -> supplier.get(docA, new CancelMonitor(new MutableBool(false))));

            assertEquals(Source.PARSED, supplier.lastSource());
            assertNotNull(cu, "parsed AST"); //$NON-NLS-1$
            final RecordingContainer container = process(new BracketeerJdtProcessor(docA, (d, m) -> cu));
            assertEquals(1, container.hintsOfType("for").size(), "for hints"); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed()); //$NON-NLS-1$
        }
    }

    @Test
    void staleSharedAstIsNotUsed() {
        final String src = "class A { }"; //$NON-NLS-1$
        final CompilationUnit cu = JavaSources.parse(src, true);

        assertTrue(EditorAstSupplier.matchesDocument(cu, new Document("class B { }")), "same length"); //$NON-NLS-1$ //$NON-NLS-2$
        assertFalse(EditorAstSupplier.matchesDocument(cu, new Document(src + " ")), "one character longer"); //$NON-NLS-1$ //$NON-NLS-2$
    }

    @Test
    void cancelledRunDoesNotParse() throws Exception {
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            final IEditorPart editor = openEditor(JavaProjects.createUnit(_project, "A.java", METHOD_SRC)); //$NON-NLS-1$
            final EditorAstSupplier supplier = new EditorAstSupplier(editor);
            final IDocument doc = documentOf(editor);
            final CancelMonitor cancelled = new CancelMonitor(new MutableBool(true));
            assertTrue(cancelled.isCanceled(), "monitor follows the cancel flag"); //$NON-NLS-1$

            final CompilationUnit cu = runOffUiThread(() -> supplier.get(doc, cancelled));

            assertNull(cu);
            assertEquals(Source.NONE, supplier.lastSource());
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed()); //$NON-NLS-1$
        }
    }

    @Test
    void inputChangeUsesNewTypeRoot() throws Exception {
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            final ICompilationUnit unit = JavaProjects.createUnit(_project, "A.java", METHOD_SRC); //$NON-NLS-1$
            final IEditorPart editor = openEditor(unit);
            final AstSupplier supplier = createProcessor(editor).astSupplier();

            unit.rename("Renamed.java", false, null); //$NON-NLS-1$
            waitUntil(() -> "Renamed.java".equals(editor.getEditorInput().getName()), "editor input renamed"); //$NON-NLS-1$ //$NON-NLS-2$

            final IDocument doc = documentOf(editor);
            final RecordingContainer container = process(new BracketeerJdtProcessor(doc, supplier));

            final List<Hint> functions = container.hintsOfType("function"); //$NON-NLS-1$
            assertEquals(1, functions.size(), "function hints"); //$NON-NLS-1$
            final int methodClose = doc.get().lastIndexOf('}', doc.get().lastIndexOf('}') - 1);
            assertEquals(methodClose, functions.get(0).getHintPositionRaw().getOffset(), "hint at the method's closing brace"); //$NON-NLS-1$
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed()); //$NON-NLS-1$
        }
    }

    private IEditorPart openEditor(final ICompilationUnit unit) throws CoreException {
        final IEditorPart editor = IDE.openEditor(_page, (IFile) unit.getResource());
        assertNotNull(editor);
        return editor;
    }

    private static IDocument documentOf(final IEditorPart editor) {
        final IDocument doc = JavaUI.getDocumentProvider().getDocument(editor.getEditorInput());
        assertNotNull(doc, "editor document"); //$NON-NLS-1$
        return doc;
    }

    private static BracketeerJdtProcessor createProcessor(final IEditorPart editor) {
        final BracketeerProcessor processor = new BracketeerProcessorsFactory().createProcessorFor(editor, documentOf(editor));
        return assertInstanceOf(BracketeerJdtProcessor.class, processor);
    }

    private static EditorAstSupplier supplierOf(final BracketeerJdtProcessor processor) {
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
