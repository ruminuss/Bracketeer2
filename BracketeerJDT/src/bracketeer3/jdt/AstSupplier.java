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
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jface.text.IDocument;

/** Supplies the AST of a document to {@link BracketeerJdtProcessor}; a seam so tests can feed source strings. */
@FunctionalInterface
interface AstSupplier {
    /** @return the AST, or null to process the brackets only */
    CompilationUnit get(IDocument doc, IProgressMonitor monitor);
}
