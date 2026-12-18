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

import java.util.function.Supplier;

import org.eclipse.cdt.core.dom.ast.IASTTranslationUnit;
import org.eclipse.jface.text.IDocument;

import bracketeer3.extensionpoint.BracketeerProcessor;

/** Gives the test utilities in other packages access to the package-private processor seam. */
public final class ProcessorTestAccess {
    private ProcessorTestAccess() {
    }

    /** @param ast supplies the AST on every run; may return null (brackets only) */
    public static BracketeerProcessor create(final IDocument doc, final Supplier<IASTTranslationUnit> ast) {
        return new BracketeerCdtProcessor(doc, (d, cancel, action) -> action.run(ast.get()));
    }
}
