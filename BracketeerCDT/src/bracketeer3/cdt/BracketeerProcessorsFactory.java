/*******************************************************************************
 * Copyright (c) Gil Barash - chookapp@yahoo.com
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * http://www.eclipse.org/legal/epl-v10.html
 *
 * Contributors:
 *    Gil Barash - initial API and implementation
 * 
 *******************************************************************************/
package bracketeer3.cdt;

import org.eclipse.jface.text.IDocument;
import org.eclipse.ui.IEditorPart;

import bracketeer3.extensionpoint.BracketeerProcessor;
import bracketeer3.extensionpoint.IBracketeerProcessorsFactory;

public class BracketeerProcessorsFactory implements IBracketeerProcessorsFactory {

    public BracketeerProcessorsFactory() {
    }

    @Override
    public BracketeerProcessor createProcessorFor(final IEditorPart part, final IDocument doc) {
        if (part.getClass().getName().equals("org.eclipse.cdt.internal.ui.editor.CEditor")) { //$NON-NLS-1$
            return new BracketeerCdtProcessor(part, doc);
        }

        return null;
    }

}
