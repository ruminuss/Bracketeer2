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

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;
import org.eclipse.jdt.core.ITypeRoot;
import org.eclipse.jdt.core.JavaModelException;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.ui.JavaUI;
import org.eclipse.jdt.ui.SharedASTProvider;
import org.eclipse.jface.text.IDocument;
import org.eclipse.ui.IEditorPart;

/**
 * The AST of a Java editor: the editor's shared AST when it is already built and matches the document, otherwise
 * a parse with statements recovery. The supplier never waits for the shared AST: waiting would delay every result
 * until the Java reconciler has finished, cut the reconciler's own delay short and ignore cancel while blocked. The
 * type root is looked up on every run, as the editor input can change. The shared AST must only be read.
 */
final class EditorAstSupplier implements AstSupplier {
    enum Source {
        NONE, SHARED, PARSED
    }

    private final IEditorPart _part;
    private volatile Source _lastSource = Source.NONE;

    EditorAstSupplier(final IEditorPart part) {
        _part = part;
    }

    @SuppressWarnings("deprecation") // SharedASTProvider: its replacement SharedASTProviderCore is in another bundle
    @Override
    public CompilationUnit get(final IDocument doc, final IProgressMonitor monitor) {
        _lastSource = Source.NONE;
        if (monitor.isCanceled()) {
            return null;
        }

        final ITypeRoot typeRoot = JavaUI.getEditorInputTypeRoot(_part.getEditorInput());
        if (typeRoot == null) {
            return null;
        }
        // can happen if this is a "classFile" without attached source...
        try {
            if (typeRoot.getSource() == null) {
                return null;
            }
        } catch (final JavaModelException e) {
            return null;
        }

        try {
            // WAIT_NO: only an AST that is already cached; after an edit there is none until the reconciler is done
            final CompilationUnit shared = SharedASTProvider.getAST(typeRoot, SharedASTProvider.WAIT_NO, monitor);
            if (shared != null && matchesDocument(shared, doc)) {
                _lastSource = Source.SHARED;
                return shared;
            }

            if (monitor.isCanceled()) {
                return null;
            }
            final ASTParser parser = ASTParser.newParser(AST.getJLSLatest());
            parser.setSource(typeRoot);
            parser.setResolveBindings(false);
            parser.setStatementsRecovery(true);
            final CompilationUnit parsed = (CompilationUnit) parser.createAST(monitor);
            _lastSource = Source.PARSED;
            return parsed;
        } catch (final OperationCanceledException e) {
            // cancelled while parsing
            return null;
        }
    }

    /** Whether the AST covers exactly the document; a shared AST of an older text does not. */
    static boolean matchesDocument(final CompilationUnit cu, final IDocument doc) {
        return cu.getStartPosition() == 0 && cu.getLength() == doc.getLength();
    }

    /** Where the AST of the last {@link #get} came from; for tests. */
    Source lastSource() {
        return _lastSource;
    }
}
