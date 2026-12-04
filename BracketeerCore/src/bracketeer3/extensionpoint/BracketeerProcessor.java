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
package bracketeer3.extensionpoint;

import org.eclipse.jface.text.DocumentEvent;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentListener;

import bracketeer3.Activator;
import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.common.IHintConfiguration;
import bracketeer3.common.MutableBool;

public abstract class BracketeerProcessor implements IDocumentListener {

    protected MutableBool _cancelProcessing;
    protected IDocument _doc;
    protected IHintConfiguration _hintConf;

    protected BracketeerProcessor(final IDocument doc) {
        _doc = doc;
        _cancelProcessing = new MutableBool(false);
    }

    public void setHintConf(final IHintConfiguration conf) {
        _hintConf = conf;
    }

    public boolean process(final IBracketeerProcessingContainer container) {
        _cancelProcessing.set(false);

        _doc.addDocumentListener(this);
        try {
            processDocument(_doc, container);
            postProcess(_doc, container);
        } finally {
            _doc.removeDocumentListener(this);
        }

        return !_cancelProcessing.get();
    }

    /**
     * Asks a running {@link #process} to stop early (sets {@link #_cancelProcessing}); the run then returns
     * {@code false}. Safe to call from any thread. A later {@link #process} call starts uncancelled again.
     */
    public void requestCancel() {
        _cancelProcessing.set(true);
    }

    private void postProcess(final IDocument doc, final IBracketeerProcessingContainer container) {
    }

    @Override
    public void documentAboutToBeChanged(final DocumentEvent event) {
        if (Activator.DEBUG) {
            Activator.trace("doc about to be changed"); //$NON-NLS-1$
        }
        _cancelProcessing.set(true);
    }

    @Override
    public void documentChanged(final DocumentEvent event) {
        // nothing...
    }

    /**
     * 
     * @param doc       The document to be processed
     * @param container The contains to add the brackets to
     */
    protected abstract void processDocument(IDocument doc, IBracketeerProcessingContainer container);
}
