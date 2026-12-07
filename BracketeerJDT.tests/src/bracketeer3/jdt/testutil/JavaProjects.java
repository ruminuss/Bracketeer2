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
package bracketeer3.jdt.testutil;

import java.util.Arrays;

import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.ICompilationUnit;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.IPackageFragment;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.launching.JavaRuntime;

/**
 * Java projects in the test workspace: a Java nature and one source folder {@code src}, no JRE container unless
 * {@link #addJreContainer} adds it (the processor does not resolve bindings).
 */
public final class JavaProjects {
    private JavaProjects() {
    }

    public static IJavaProject create(final String name) throws CoreException {
        final IProject project = ResourcesPlugin.getWorkspace().getRoot().getProject(name);
        project.create(null);
        project.open(null);
        final IProjectDescription description = project.getDescription();
        description.setNatureIds(new String[] { JavaCore.NATURE_ID });
        project.setDescription(description, null);

        final IFolder src = project.getFolder("src"); //$NON-NLS-1$
        src.create(true, true, null);
        final IJavaProject javaProject = JavaCore.create(project);
        javaProject.setRawClasspath(new IClasspathEntry[] { JavaCore.newSourceEntry(src.getFullPath()) },
                project.getFolder("bin").getFullPath(), null); //$NON-NLS-1$
        return javaProject;
    }

    /** Adds the default JRE container (the JRE the tests run on) to the classpath. */
    public static void addJreContainer(final IJavaProject p) throws CoreException {
        final IClasspathEntry[] raw = p.getRawClasspath();
        final IClasspathEntry[] entries = Arrays.copyOf(raw, raw.length + 1);
        entries[raw.length] = JavaRuntime.getDefaultJREContainerEntry();
        p.setRawClasspath(entries, null);
    }

    /** A compilation unit in the default package of the source folder. */
    public static ICompilationUnit createUnit(final IJavaProject p, final String fileName, final String src) throws CoreException {
        final IPackageFragment pkg = p.getPackageFragmentRoot(p.getProject().getFolder("src")).getPackageFragment(""); //$NON-NLS-1$ //$NON-NLS-2$
        return pkg.createCompilationUnit(fileName, src, true, null);
    }

    public static void delete(final IJavaProject p) throws CoreException {
        p.getProject().delete(true, true, null);
    }
}
