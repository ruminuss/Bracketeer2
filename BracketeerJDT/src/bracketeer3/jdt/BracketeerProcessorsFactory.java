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

import org.eclipse.jdt.ui.JavaUI;
import org.eclipse.jdt.ui.text.IJavaPartitions;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentExtension3;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbenchPartSite;
import org.eclipse.ui.texteditor.ITextEditor;

import bracketeer3.extensionpoint.BracketeerProcessor;
import bracketeer3.extensionpoint.IBracketeerProcessorsFactory;

public class BracketeerProcessorsFactory implements IBracketeerProcessorsFactory {

    public BracketeerProcessorsFactory() {
    }

    /**
     * Accepts Java editors, i.e. text editors opened with the Java editor ids whose document carries the Java partitioner. Java editors install it for compilation
     * units, for class files with attached source and for {@code .java} files outside Java projects; without a type
     * root the processor then handles the brackets only.
     */
    @Override
    public BracketeerProcessor createProcessorFor(final IEditorPart part, final IDocument doc) {
        if (part instanceof ITextEditor && isJavaEditorSite(part) && doc instanceof final IDocumentExtension3 ext
                && ext.getDocumentPartitioner(IJavaPartitions.JAVA_PARTITIONING) != null) {
            return new BracketeerJdtProcessor(part, doc);
        }
        return null;
    }

    /**
     * A plain text editor on a {@code .java} file also gets the Java partitioner (via the document setup
     * participant), so the partitioning alone does not tell the editors apart.
     */
    private static boolean isJavaEditorSite(final IEditorPart part) {
        final IWorkbenchPartSite site = part.getSite();
        final String id = site == null ? null : site.getId();
        return JavaUI.ID_CU_EDITOR.equals(id) || JavaUI.ID_CF_EDITOR.equals(id);
    }

}
