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

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;

import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.ui.PreferenceConstants;
import org.eclipse.jdt.ui.text.IJavaPartitions;
import org.eclipse.jdt.ui.text.JavaTextTools;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentExtension3;
import org.eclipse.jface.text.rules.FastPartitioner;

import bracketeer3.jdt.ProcessorTestAccess;

/** Builds documents and ASTs from source strings and runs the JDT processor on them. */
public final class JavaSources {
    private JavaSources() {
    }

    /**
     * A document with Java partitions. The partition scanner decides whether text blocks exist from the Java
     * project of the active editor; there is none here, so it is given a stand-in project of the latest Java
     * level (reflection into the internal scanner), as a real editor on a current project would have.
     */
    public static IDocument document(final String src) {
        final IDocument doc = new Document(src);
        new JavaTextTools(PreferenceConstants.getPreferenceStore()).setupJavaDocumentPartitioner(doc, IJavaPartitions.JAVA_PARTITIONING);
        enableTextBlocks(doc);
        return doc;
    }

    private static void enableTextBlocks(final IDocument doc) {
        try {
            final FastPartitioner partitioner = (FastPartitioner) ((IDocumentExtension3) doc).getDocumentPartitioner(IJavaPartitions.JAVA_PARTITIONING);
            final Field scannerField = FastPartitioner.class.getDeclaredField("fScanner"); //$NON-NLS-1$
            scannerField.setAccessible(true);
            final Object scanner = scannerField.get(partitioner);
            final IJavaProject project = (IJavaProject) Proxy.newProxyInstance(JavaSources.class.getClassLoader(),
                    new Class<?>[] { IJavaProject.class }, (proxy, method, args) -> {
                        if ("getOption".equals(method.getName())) { //$NON-NLS-1$
                            return JavaCore.latestSupportedJavaVersion();
                        }
                        return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                    });
            for (Class<?> c = scanner.getClass(); c != null; c = c.getSuperclass()) {
                try {
                    final Method m = c.getDeclaredMethod("setJavaProject", IJavaProject.class); //$NON-NLS-1$
                    m.setAccessible(true);
                    m.invoke(scanner, project);
                    break;
                } catch (final NoSuchMethodException e) {
                    // try the super class
                }
            }
            partitioner.disconnect();
            partitioner.connect(doc);
        } catch (final ReflectiveOperationException e) {
            throw new IllegalStateException("cannot enable text blocks in the test partitioner", e); //$NON-NLS-1$
        }
    }

    public static CompilationUnit parse(final String src, final boolean recovery) {
        final ASTParser p = ASTParser.newParser(AST.getJLSLatest());
        p.setKind(ASTParser.K_COMPILATION_UNIT);
        p.setSource(src.toCharArray());
        final Map<String, String> options = JavaCore.getOptions();
        JavaCore.setComplianceOptions(JavaCore.latestSupportedJavaVersion(), options);
        options.put(JavaCore.COMPILER_PB_ENABLE_PREVIEW_FEATURES, JavaCore.ENABLED);
        p.setCompilerOptions(options);
        p.setResolveBindings(false);
        p.setStatementsRecovery(recovery);
        return (CompilationUnit) p.createAST(null);
    }

    public static RecordingContainer process(final String src) {
        final IDocument doc = document(src);
        final RecordingContainer container = new RecordingContainer();
        ProcessorTestAccess.create(doc, (d, m) -> parse(src, true)).process(container);
        return container;
    }
}
