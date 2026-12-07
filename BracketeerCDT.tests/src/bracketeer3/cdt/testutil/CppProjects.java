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
package bracketeer3.cdt.testutil;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.eclipse.cdt.core.CCProjectNature;
import org.eclipse.cdt.core.CCorePlugin;
import org.eclipse.cdt.core.CProjectNature;
import org.eclipse.cdt.core.dom.IPDOMManager;
import org.eclipse.cdt.core.model.CoreModel;
import org.eclipse.cdt.core.model.ICProject;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.NullProgressMonitor;

/**
 * C++ projects in the test workspace: a CDT project with the C++ nature, its files in the project folder (a
 * quoted include of a file in the same folder needs no build configuration). The fast indexer runs unless
 * {@link #create(String, String)} names another indexer.
 */
public final class CppProjects {
    private static final int INDEXER_TIMEOUT_MS = 30_000;
    private static final String OWNER_ID = "bracketeer3.cdt.tests.project"; //$NON-NLS-1$

    private CppProjects() {
    }

    public static ICProject create(final String name) throws CoreException {
        return create(name, IPDOMManager.ID_FAST_INDEXER);
    }

    /** @param indexerId an indexer id of {@link IPDOMManager}, e.g. {@link IPDOMManager#ID_NO_INDEXER} */
    public static ICProject create(final String name, final String indexerId) throws CoreException {
        final IProject project = ResourcesPlugin.getWorkspace().getRoot().getProject(name);
        final NullProgressMonitor monitor = new NullProgressMonitor();
        project.create(monitor);
        try {
            return setUp(project, indexerId, monitor);
        } catch (final CoreException | RuntimeException e) {
            try {
                project.delete(true, true, null);
            } catch (final CoreException | RuntimeException suppressed) {
                e.addSuppressed(suppressed);
            }
            throw e;
        }
    }

    private static ICProject setUp(final IProject project, final String indexerId, final NullProgressMonitor monitor)
            throws CoreException {
        project.open(monitor);
        // a project with a CDT owner and no build system: its source root is the project folder. A project made by
        // createCDTProject without a build system has no configuration, hence no source entries, and its index
        // stays empty.
        CProjectNature.addCNature(project, monitor);
        CCorePlugin.getDefault().mapCProjectOwner(project, OWNER_ID, false);
        CCProjectNature.addCCNature(project, monitor);
        final ICProject cproject = CoreModel.getDefault().create(project);
        CCorePlugin.getIndexManager().setIndexerId(cproject, indexerId);
        return cproject;
    }

    public static IFile createFile(final ICProject p, final String name, final String src) throws CoreException {
        final IFile file = p.getProject().getFile(name);
        file.create(new ByteArrayInputStream(src.getBytes(StandardCharsets.UTF_8)), true, null);
        return file;
    }

    /**
     * Indexes the project again and waits until the indexer is idle; false after the timeout. Without the
     * reindex the wait can end before the indexer has seen files created just before.
     */
    public static boolean joinIndexer(final ICProject p) {
        CCorePlugin.getIndexManager().reindex(p);
        return CCorePlugin.getIndexManager().joinIndexer(INDEXER_TIMEOUT_MS, new NullProgressMonitor());
    }

    public static void delete(final ICProject p) throws CoreException {
        p.getProject().delete(true, true, null);
    }
}
