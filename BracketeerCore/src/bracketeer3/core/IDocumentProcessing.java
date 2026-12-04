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

import org.eclipse.ui.services.IDisposable;

/** Entry point of the document processing; hides how the processing is scheduled. */
public interface IDocumentProcessing extends IDisposable {
    void addListener(IProcessingContainerListener l);

    void removeListener(IProcessingContainerListener l);

    /** Starts the first processing. Call after the listeners were registered. */
    void start();

    /** For queries (UI thread). */
    BracketeerProcessingContainer getContainer();
}
