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

import java.util.Map;

import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.ui.PreferenceConstants;
import org.eclipse.jdt.ui.text.IJavaPartitions;
import org.eclipse.jdt.ui.text.JavaTextTools;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.IDocument;

import bracketeer3.jdt.ProcessorTestAccess;

/** Builds documents and ASTs from source strings and runs the JDT processor on them. */
public final class JavaSources {
    private JavaSources() {
    }

    /** A document with Java partitions. */
    public static IDocument document(final String src) {
        final IDocument doc = new Document(src);
        new JavaTextTools(PreferenceConstants.getPreferenceStore()).setupJavaDocumentPartitioner(doc, IJavaPartitions.JAVA_PARTITIONING);
        return doc;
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
