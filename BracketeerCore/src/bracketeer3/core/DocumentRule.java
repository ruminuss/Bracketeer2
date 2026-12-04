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

import org.eclipse.core.runtime.jobs.ISchedulingRule;
import org.eclipse.jface.text.IDocument;

/**
 * Scheduling rule of the processing of one document: conflicts only with the rules of the same {@link IDocument}
 * (identity), so the processings of one document never overlap while other documents and workspace builds are not
 * blocked (a resource rule would wait behind the build).
 */
final class DocumentRule implements ISchedulingRule {
    private final IDocument _doc;

    private DocumentRule(final IDocument doc) {
        _doc = doc;
    }

    static DocumentRule of(final IDocument doc) {
        return new DocumentRule(doc);
    }

    @Override
    public boolean contains(final ISchedulingRule rule) {
        return rule == this;
    }

    @Override
    public boolean isConflicting(final ISchedulingRule rule) {
        return rule instanceof DocumentRule && ((DocumentRule) rule)._doc == _doc;
    }
}
