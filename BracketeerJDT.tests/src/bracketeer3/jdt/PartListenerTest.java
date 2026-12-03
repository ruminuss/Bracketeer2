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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.ILogListener;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jdt.ui.JavaUI;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import bracketeer3.core.PartListener;

/**
 * Core-13: uninstall() with several windows, and install() again afterwards. Needs the workbench (UI harness).
 * {@link PartListener} is in an x-internal package of bracketeer3.core, hence the suppressed restriction warnings.
 */
@SuppressWarnings("restriction")
public class PartListenerTest {
    private static final long TIMEOUT_MS = 10_000;

    private final List<String> _problems = new CopyOnWriteArrayList<>();
    private final ILogListener _logListener = (status, plugin) -> {
        if ((status.getSeverity() & (IStatus.WARNING | IStatus.ERROR)) != 0 && "bracketeer3.core".equals(status.getPlugin())) { //$NON-NLS-1$
            _problems.add(String.valueOf(status.getMessage()));
        }
    };

    private IProject _project;
    private IWorkbenchWindow _extraWindow;
    private IWorkbenchPage _page;

    @BeforeEach
    void setUp() throws CoreException {
        Platform.addLogListener(_logListener);
        _project = ResourcesPlugin.getWorkspace().getRoot().getProject("bracketeer3-partlistener-" + System.nanoTime()); //$NON-NLS-1$
        _project.create(null);
        _project.open(null);
        final IWorkbenchWindow[] windows = PlatformUI.getWorkbench().getWorkbenchWindows();
        assertTrue(windows.length > 0, "no workbench window"); //$NON-NLS-1$
        _page = windows[0].getActivePage();
        assertNotNull(_page, "no active page"); //$NON-NLS-1$
    }

    @AfterEach
    void tearDown() throws CoreException {
        try {
            PartListener.getInstance().install(); // leave it installed, as the plug-in does
            if (_extraWindow != null) {
                _extraWindow.close();
            }
            _page.closeAllEditors(false);
            _project.delete(true, true, null);
            assertEquals(List.of(), _problems, "bracketeer3.core logged problems"); //$NON-NLS-1$
        } finally {
            Platform.removeLogListener(_logListener);
        }
    }

    private IFile createJavaFile(final String name) throws CoreException {
        final IFile file = _project.getFile(name + ".java"); //$NON-NLS-1$
        final String text = "class " + name + " { void m() { int[] a = { (1) }; } }"; //$NON-NLS-1$ //$NON-NLS-2$
        file.create(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), true, null);
        return file;
    }

    private IEditorPart openEditor(final IFile file) throws CoreException {
        final IEditorPart editor = IDE.openEditor(_page, file, JavaUI.ID_CU_EDITOR);
        assertNotNull(editor);
        return editor;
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

    @Test
    void uninstallWithTwoWindowsDoesNotThrow() throws CoreException {
        final PartListener listener = PartListener.getInstance();
        listener.install();
        final IWorkbench workbench = PlatformUI.getWorkbench();

        final IEditorPart first = openEditor(createJavaFile("First")); //$NON-NLS-1$
        waitUntil(() -> listener.isHooked(first), "first editor hooked"); //$NON-NLS-1$

        _extraWindow = workbench.openWorkbenchWindow(ResourcesPlugin.getWorkspace().getRoot());
        assertTrue(workbench.getWorkbenchWindows().length >= 2, "second window"); //$NON-NLS-1$

        assertDoesNotThrow(listener::uninstall);
        assertFalse(listener.isHooked(first), "highlighter of an open editor is disposed by uninstall"); //$NON-NLS-1$

        listener.install();
        waitUntil(() -> listener.isHooked(first), "open editor hooked again after re-install"); //$NON-NLS-1$

        _page.getWorkbenchWindow().getShell().setActive();
        final IEditorPart second = openEditor(createJavaFile("Second")); //$NON-NLS-1$
        waitUntil(() -> listener.isHooked(second), "editor opened after re-install hooked"); //$NON-NLS-1$
    }
}
