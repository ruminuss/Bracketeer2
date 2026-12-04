/*******************************************************************************
 * Copyright (c) Gil Barash - chookapp@yahoo.com
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * http://www.eclipse.org/legal/epl-v10.html
 *
 * Contributors:
 *    Gil Barash - initial API and implementation
 *******************************************************************************/
package bracketeer3.jdt;

import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jdt.core.ITypeRoot;
import org.eclipse.jdt.core.JavaModelException;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.ui.JavaUI;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.ui.IEditorPart;

import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.extensionpoint.BracketeerProcessor;

public class BracketeerJdtProcessor extends BracketeerProcessor {

    private final AstSupplier _astSupplier;

    protected BracketeerJdtProcessor(final IEditorPart part, final IDocument doc) {
        this(doc, typeRootSupplier(JavaUI.getEditorInputTypeRoot(part.getEditorInput())));
    }

    BracketeerJdtProcessor(final IDocument doc, final AstSupplier astSupplier) {
        super(doc);
        _astSupplier = astSupplier;
    }

    /** Parses the given type root (no statements recovery); null if there is no type root or no source. */
    private static AstSupplier typeRootSupplier(final ITypeRoot typeRoot) {
        return (doc, monitor) -> {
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

            final ASTParser astp = ASTParser.newParser(AST.getJLSLatest());
            astp.setSource(typeRoot);
            astp.setResolveBindings(false);
            return (CompilationUnit) astp.createAST(monitor);
        };
    }

    @Override
    protected void processDocument(final IDocument doc, final IBracketeerProcessingContainer container) {
        if (Activator.DEBUG) {
            Activator.trace("starting process..."); //$NON-NLS-1$
        }

        try {
            BracketScanner.scan(doc, _cancelProcessing, container);
            processAst(doc, container);
        } catch (final BadLocationException e) {
            _cancelProcessing.set(true);
        }

        if (Activator.DEBUG) {
            Activator.trace("process ended (" + _cancelProcessing + ")"); //$NON-NLS-1$ //$NON-NLS-2$
        }
    }

    private void processAst(final IDocument doc, final IBracketeerProcessingContainer container) {
        final CompilationUnit cu = _astSupplier.get(doc, new NullProgressMonitor());
        if (cu == null) {
            return;
        }

        final ClosingBracketHintVisitor visitor = new ClosingBracketHintVisitor(container, doc, _cancelProcessing, _hintConf);
        cu.accept(visitor);
    }
}
