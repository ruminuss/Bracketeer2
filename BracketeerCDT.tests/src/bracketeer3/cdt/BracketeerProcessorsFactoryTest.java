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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.BooleanSupplier;

import org.eclipse.cdt.core.model.ICProject;
import org.eclipse.cdt.ui.CUIPlugin;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.IDocument;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorSite;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.editors.text.EditorsUI;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.part.EditorPart;
import org.eclipse.ui.texteditor.AbstractTextEditor;
import org.eclipse.ui.editors.text.TextEditor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.osgi.framework.BundleContext;

import bracketeer3.cdt.testutil.CdtErrorLogGuard;
import bracketeer3.cdt.testutil.CppProjects;
import bracketeer3.cdt.testutil.RecordingContainer;
import bracketeer3.extensionpoint.BracketeerProcessor;

public class BracketeerProcessorsFactoryTest {
    private static final long TIMEOUT_MS = 30_000;

    private final List<ICProject> _projects = new ArrayList<>();
    private final List<IProject> _plainProjects = new ArrayList<>();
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
        for (final IProject p : _plainProjects) {
            try {
                p.delete(true, true, null);
            } catch (final CoreException e) {
                first = first == null ? e : first;
            }
        }
        if (first != null) {
            throw first;
        }
    }

    /** Minimal editor that is neither a Java nor a C editor. */
    private static class DummyEditorPart extends EditorPart {
        @Override
        public void doSave(final IProgressMonitor monitor) {
        }

        @Override
        public void doSaveAs() {
        }

        @Override
        public void init(final IEditorSite site, final IEditorInput input) throws PartInitException {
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

    @Test
    void rejectsNonMatchingPart() {
        assertNull(new BracketeerProcessorsFactory().createProcessorFor(new DummyEditorPart(), new Document("x")));
    }

    @Test
    void cEditorIsAccepted() throws Exception {
        final IFile main = cppFile("main.cpp", "int f() {\n}\n"); //$NON-NLS-1$ //$NON-NLS-2$
        final IEditorPart editor = open(main, CUIPlugin.EDITOR_ID);
        assertNotNull(create(editor));
    }

    @Test
    void textEditorOnCppFileIsRejected() throws Exception {
        final IFile main = cppFile("main.cpp", "int f() {\n}\n"); //$NON-NLS-1$ //$NON-NLS-2$
        final IEditorPart editor = open(main, EditorsUI.DEFAULT_TEXT_EDITOR_ID);
        assertNull(create(editor));
    }

    @Test
    void cFileGetsHints() throws Exception {
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final IFile main = cppFile("main.c", "int f() {\n}\n"); //$NON-NLS-1$ //$NON-NLS-2$
            final BracketeerProcessor processor = create(open(main, CUIPlugin.EDITOR_ID));
            assertNotNull(processor);
            final RecordingContainer container = process(processor);
            assertEquals(1, container.hintsOfType("function").size(), () -> "hints: " + container.hints()); //$NON-NLS-1$ //$NON-NLS-2$
            assertNoLog(guard);
        }
    }

    @Test
    void cppFileOutsideCProjectGetsBrackets() throws Exception {
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
            final IProject project = root.getProject("bracketeer3-cdt-factory-plain-" + System.nanoTime()); //$NON-NLS-1$
            project.create(null);
            _plainProjects.add(project);
            project.open(null);
            final IFile file = project.getFile("a.cpp"); //$NON-NLS-1$
            file.create(new java.io.ByteArrayInputStream("int f() { (1); }\n".getBytes(java.nio.charset.StandardCharsets.UTF_8)), true, null); //$NON-NLS-1$

            final BracketeerProcessor processor = create(open(file, CUIPlugin.EDITOR_ID));
            assertNotNull(processor);
            final RecordingContainer container = process(processor);
            assertFalse(container.pairOffsets().isEmpty(), "pairs found"); //$NON-NLS-1$
            assertNoLog(guard);
        }
    }

    @Test
    void cEditorClassRecognizedByName() throws Exception {
        final IFile main = cppFile("main.cpp", "int f() {\n}\n"); //$NON-NLS-1$ //$NON-NLS-2$
        final IEditorPart editor = open(main, CUIPlugin.EDITOR_ID);
        assertTrue(BracketeerProcessorsFactory.isCEditorClass(editor.getClass()));
        assertFalse(BracketeerProcessorsFactory.isCEditorClass(TextEditor.class));
        assertFalse(BracketeerProcessorsFactory.isCEditorClass(AbstractTextEditor.class));
    }

    @Test
    void logWithoutContextDoesNotThrow() throws Exception {
        final BundleContext ctx = Activator.getContext();
        assertNotNull(ctx, "activator started"); //$NON-NLS-1$
        try {
            new Activator().stop(ctx);
            assertNull(Activator.getContext());
            assertDoesNotThrow(() -> Activator.log("x")); //$NON-NLS-1$
            assertDoesNotThrow(() -> Activator.log(new RuntimeException("x"))); //$NON-NLS-1$
            assertDoesNotThrow(() -> Activator.log(new RuntimeException("x"), "y")); //$NON-NLS-1$ //$NON-NLS-2$
        } finally {
            new Activator().start(ctx);
        }
    }

    private IFile cppFile(final String name, final String src) throws CoreException {
        final ICProject project = CppProjects.create("bracketeer3-cdt-factory-" + System.nanoTime()); //$NON-NLS-1$
        _projects.add(project);
        return CppProjects.createFile(project, name, src);
    }

    private IEditorPart open(final IFile file, final String editorId) throws CoreException {
        final IEditorPart editor = IDE.openEditor(_page, file, editorId);
        assertNotNull(editor);
        return editor;
    }

    private static BracketeerProcessor create(final IEditorPart editor) {
        final IDocument doc = CUIPlugin.getDefault().getDocumentProvider().getDocument(editor.getEditorInput());
        if (doc == null) {
            final org.eclipse.ui.texteditor.ITextEditor te = assertInstanceOf(org.eclipse.ui.texteditor.ITextEditor.class, editor);
            return new BracketeerProcessorsFactory().createProcessorFor(editor, te.getDocumentProvider().getDocument(editor.getEditorInput()));
        }
        return new BracketeerProcessorsFactory().createProcessorFor(editor, doc);
    }

    private static void assertNoLog(final CdtErrorLogGuard guard) {
        assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed()); //$NON-NLS-1$
    }

    private static RecordingContainer process(final BracketeerProcessor processor) throws Exception {
        final RecordingContainer container = new RecordingContainer();
        final FutureTask<Boolean> future = new FutureTask<>((Callable<Boolean>) () -> processor.process(container));
        final Thread thread = new Thread(future, "bracketeer3-test-processing"); //$NON-NLS-1$
        thread.setDaemon(true);
        thread.start();
        waitUntil(future::isDone);
        try {
            assertTrue(future.get(), "processing completed without cancel"); //$NON-NLS-1$
        } catch (final ExecutionException e) {
            if (e.getCause() instanceof final Exception cause) {
                throw cause;
            }
            throw e;
        }
        return container;
    }

    private static void waitUntil(final BooleanSupplier condition) {
        final Display display = Display.getCurrent();
        final long end = System.currentTimeMillis() + TIMEOUT_MS;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > end) {
                throw new AssertionError("timed out waiting for processing"); //$NON-NLS-1$
            }
            if (!display.readAndDispatch()) {
                display.timerExec(10, () -> {
                });
                display.sleep();
            }
        }
    }
}
