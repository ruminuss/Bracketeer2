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

import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.text.IDocument;

import bracketeer3.extensionpoint.BracketeerProcessor;

/** The original behaviour: a hand-made {@link ProcessingThread}. */
class ThreadDocumentProcessing implements IDocumentProcessing {
    private final IDocument _doc;
    private final BracketeerProcessor _processor;
    private final List<IProcessingContainerListener> _pending = new ArrayList<>();
    private ProcessingThread _thread;

    ThreadDocumentProcessing(final IDocument doc, final BracketeerProcessor processor) {
        _doc = doc;
        _processor = processor;
    }

    @Override
    public void addListener(final IProcessingContainerListener l) {
        if (_thread != null) {
            _thread.getBracketContainer().addListener(l);
        } else {
            _pending.add(l);
        }
    }

    @Override
    public void removeListener(final IProcessingContainerListener l) {
        if (_thread != null) {
            _thread.getBracketContainer().removeListener(l);
        } else {
            _pending.remove(l);
        }
    }

    @Override
    public void start() {
        if (_thread != null) {
            return;
        }
        _thread = new ProcessingThread(_doc, _processor);
        for (final IProcessingContainerListener l : _pending) {
            _thread.getBracketContainer().addListener(l);
        }
        _pending.clear();
    }

    @Override
    public BracketeerProcessingContainer getContainer() {
        return _thread == null ? null : _thread.getBracketContainer();
    }

    @Override
    public void dispose() {
        if (_thread != null) {
            _thread.dispose();
        }
    }
}
