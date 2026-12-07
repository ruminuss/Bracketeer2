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

import org.eclipse.cdt.ui.CUIPlugin;
import org.eclipse.cdt.ui.text.ICPartitions;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentExtension3;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.texteditor.ITextEditor;

import bracketeer3.extensionpoint.BracketeerProcessor;
import bracketeer3.extensionpoint.IBracketeerProcessorsFactory;

public class BracketeerProcessorsFactory implements IBracketeerProcessorsFactory {

    public BracketeerProcessorsFactory() {
    }

    /** Name of the C/C++ editor class; compared as text because the class is internal to CDT. */
    private static final String C_EDITOR_CLASS = "org.eclipse.cdt.internal.ui.editor.CEditor"; //$NON-NLS-1$

    @Override
    public BracketeerProcessor createProcessorFor(final IEditorPart part, final IDocument doc) {
        if (!(part instanceof ITextEditor) || doc == null) {
            return null;
        }
        final boolean cEditor = CUIPlugin.EDITOR_ID.equals(part.getSite().getId()) || isCEditorClass(part.getClass());
        if (cEditor && doc instanceof final IDocumentExtension3 ext && ext.getDocumentPartitioner(ICPartitions.C_PARTITIONING) != null) {
            return new BracketeerCdtProcessor(part, doc);
        }

        return null;
    }

    /** Whether the class is the C/C++ editor or a subclass of it. */
    static boolean isCEditorClass(final Class<?> c) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            if (C_EDITOR_CLASS.equals(k.getName())) {
                return true;
            }
        }
        return false;
    }

}
