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

import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.ui.IEditorPart;

import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.extensionpoint.BracketeerProcessor;

public class BracketeerJdtProcessor extends BracketeerProcessor {

    private final AstSupplier _astSupplier;

    protected BracketeerJdtProcessor(final IEditorPart part, final IDocument doc) {
        this(doc, new EditorAstSupplier(part));
    }

    BracketeerJdtProcessor(final IDocument doc, final AstSupplier astSupplier) {
        super(doc);
        _astSupplier = astSupplier;
    }

    /** The AST supplier, for tests. */
    AstSupplier astSupplier() {
        return _astSupplier;
    }

    @Override
    protected void processDocument(final IDocument doc, final IBracketeerProcessingContainer container) {
        if (Activator.DEBUG) {
            Activator.trace("starting process..."); //$NON-NLS-1$
        }

        try {
            BracketScanner.scan(doc, _cancelProcessing, container);
            // the visitor skips items whose AST positions do not fit the document instead of cancelling
            processAst(doc, container);
        } catch (final BadLocationException e) {
            // only the scanner throws this: the document no longer matches what it read
            _cancelProcessing.set(true);
        }

        if (Activator.DEBUG) {
            Activator.trace("process ended (" + _cancelProcessing + ")"); //$NON-NLS-1$ //$NON-NLS-2$
        }
    }

    private void processAst(final IDocument doc, final IBracketeerProcessingContainer container) {
        final CompilationUnit cu = _astSupplier.get(doc, new CancelMonitor(_cancelProcessing));
        if (cu == null) {
            return;
        }

        final ClosingBracketHintVisitor visitor = new ClosingBracketHintVisitor(container, doc, _cancelProcessing, _hintConf);
        cu.accept(visitor);
    }
}
