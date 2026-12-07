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

import org.eclipse.cdt.core.dom.ast.IASTTranslationUnit;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;

import bracketeer3.common.MutableBool;

/**
 * Supplies the AST of a document to {@link BracketeerCdtProcessor}; a seam so tests can feed source strings.
 * <p>
 * The supplier calls {@code action} once, with the AST or with null when there is none. It may skip the call
 * when {@code cancel} is already set, because the result is discarded anyway. A supplier that needs an index
 * lock holds it while {@code action} runs, so everything that touches the AST happens inside the action.
 */
@FunctionalInterface
interface AstSupplier {
    void withAst(IDocument doc, MutableBool cancel, AstAction action) throws BadLocationException;
}

/** Work on an AST (or null) that the {@link AstSupplier} keeps valid only while {@link #run} executes. */
@FunctionalInterface
interface AstAction {
    void run(IASTTranslationUnit astOrNull) throws BadLocationException;
}
