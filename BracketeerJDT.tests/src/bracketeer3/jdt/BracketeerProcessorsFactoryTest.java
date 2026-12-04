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

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.BooleanSupplier;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jdt.core.ICompilationUnit;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.IType;
import org.eclipse.jdt.ui.JavaUI;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.IDocument;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorSite;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.editors.text.EditorsUI;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.part.EditorPart;
import org.eclipse.ui.texteditor.ITextEditor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import bracketeer3.extensionpoint.BracketeerProcessor;
import bracketeer3.jdt.testutil.JavaProjects;
import bracketeer3.jdt.testutil.JdtErrorLogGuard;
import bracketeer3.jdt.testutil.RecordingContainer;

public class BracketeerProcessorsFactoryTest {
    private static final long TIMEOUT_MS = 30_000;
    private static final String SRC = "class A {\n    void f() {\n        int x = 1;\n    }\n}\n"; //$NON-NLS-1$

    private IJavaProject _project;
    private IProject _plainProject;
    private IWorkbenchPage _page;

    @BeforeEach
    void setUp() {
        _page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
        assertNotNull(_page, "no active page"); //$NON-NLS-1$
    }

    @AfterEach
    void tearDown() throws CoreException {
        _page.closeAllEditors(false);
        if (_project != null) {
            JavaProjects.delete(_project);
        }
        if (_plainProject != null) {
            _plainProject.delete(true, true, null);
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
    void javaEditorIsAccepted() throws Exception {
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            _project = JavaProjects.create("bracketeer3-factory-" + System.nanoTime()); //$NON-NLS-1$
            final ICompilationUnit unit = JavaProjects.createUnit(_project, "A.java", SRC); //$NON-NLS-1$
            final IEditorPart editor = IDE.openEditor(_page, (IFile) unit.getResource());

            assertNotNull(new BracketeerProcessorsFactory().createProcessorFor(editor, documentOf(editor)));
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed()); //$NON-NLS-1$
        }
    }

    @Test
    void textEditorOnJavaFileIsRejected() throws Exception {
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            _project = JavaProjects.create("bracketeer3-factory-" + System.nanoTime()); //$NON-NLS-1$
            final ICompilationUnit unit = JavaProjects.createUnit(_project, "A.java", SRC); //$NON-NLS-1$
            final IEditorPart editor = IDE.openEditor(_page, (IFile) unit.getResource(), EditorsUI.DEFAULT_TEXT_EDITOR_ID);

            assertNull(new BracketeerProcessorsFactory().createProcessorFor(editor, documentOf(editor)));
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed()); //$NON-NLS-1$
        }
    }

    /**
     * A class file opened from the JRE container: with attached source the class file editor gets a processor that
     * finds pairs and hints; without source, opening and processing must not fail or log.
     */
    @Test
    void classFileEditorIsProcessed() throws Exception {
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            _project = JavaProjects.create("bracketeer3-classfile-" + System.nanoTime()); //$NON-NLS-1$
            JavaProjects.addJreContainer(_project);
            final IType object = _project.findType("java.lang.Object"); //$NON-NLS-1$
            assertNotNull(object, "java.lang.Object on the JRE container"); //$NON-NLS-1$
            final boolean hasSource = object.getClassFile().getSource() != null;
            System.out.println("classFileEditorIsProcessed: java.lang.Object has source: " + hasSource); //$NON-NLS-1$

            final IEditorPart editor = JavaUI.openInEditor(object);
            assertNotNull(editor, "class file editor"); //$NON-NLS-1$
            final BracketeerProcessor processor = new BracketeerProcessorsFactory().createProcessorFor(editor, documentOf(editor));
            if (hasSource) {
                assertEquals(JavaUI.ID_CF_EDITOR, editor.getSite().getId(), "editor id"); //$NON-NLS-1$
                assertNotNull(processor, "processor for a class file with source"); //$NON-NLS-1$
                final RecordingContainer container = new RecordingContainer();
                assertTrue(runOffUiThread(() -> processor.process(container)), "processing completed"); //$NON-NLS-1$
                assertFalse(container.pairs().isEmpty(), "bracket pairs"); //$NON-NLS-1$
                assertFalse(container.hintsOfType("type").isEmpty() && container.hintsOfType("function").isEmpty(), //$NON-NLS-1$ //$NON-NLS-2$
                        "type or function hints"); //$NON-NLS-1$
            } else if (processor != null) {
                runOffUiThread(() -> processor.process(new RecordingContainer()));
            }
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed()); //$NON-NLS-1$
        }
    }

    @Test
    void javaFileOutsideJavaProjectGetsBrackets() throws Exception {
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            _plainProject = ResourcesPlugin.getWorkspace().getRoot().getProject("bracketeer3-plain-" + System.nanoTime()); //$NON-NLS-1$
            _plainProject.create(null);
            _plainProject.open(null);
            final IFile file = _plainProject.getFile("A.java"); //$NON-NLS-1$
            file.create(new java.io.ByteArrayInputStream(SRC.getBytes(java.nio.charset.StandardCharsets.UTF_8)), true, null);
            final IEditorPart editor = IDE.openEditor(_page, file, JavaUI.ID_CU_EDITOR);

            final BracketeerProcessor processor = new BracketeerProcessorsFactory().createProcessorFor(editor, documentOf(editor));
            assertNotNull(processor);
            final RecordingContainer container = new RecordingContainer();
            assertTrue(runOffUiThread(() -> processor.process(container)), "processing completed"); //$NON-NLS-1$

            assertFalse(container.pairs().isEmpty(), "bracket pairs"); //$NON-NLS-1$
            // Observed: the Java editor resolves a type root even outside a Java project, so hints do appear.
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed()); //$NON-NLS-1$
        }
    }

    private static IDocument documentOf(final IEditorPart editor) {
        final ITextEditor textEditor = assertInstanceOf(ITextEditor.class, editor);
        final IDocument doc = textEditor.getDocumentProvider().getDocument(editor.getEditorInput());
        assertNotNull(doc, "editor document"); //$NON-NLS-1$
        return doc;
    }

    private static <T> T runOffUiThread(final Callable<T> task) throws Exception {
        final FutureTask<T> future = new FutureTask<>(task);
        final Thread thread = new Thread(future, "bracketeer3-test-processing"); //$NON-NLS-1$
        thread.setDaemon(true);
        thread.start();
        waitUntil(future::isDone);
        try {
            return future.get();
        } catch (final ExecutionException e) {
            if (e.getCause() instanceof final Exception cause) {
                throw cause;
            }
            throw e;
        }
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
