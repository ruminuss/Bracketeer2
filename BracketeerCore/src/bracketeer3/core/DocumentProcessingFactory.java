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
package bracketeer3.core;

import org.eclipse.jface.text.IDocument;
import org.eclipse.swt.widgets.Display;

import bracketeer3.extensionpoint.BracketeerProcessor;

public final class DocumentProcessingFactory {
    private DocumentProcessingFactory() {
    }

    public static IDocumentProcessing create(final IDocument doc, final BracketeerProcessor processor, final Display display) {
        return new JobDocumentProcessing(doc, processor, display);
    }
}
