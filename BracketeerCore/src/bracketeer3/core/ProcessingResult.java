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
import java.util.Collections;
import java.util.List;

import org.eclipse.jface.text.Position;

import bracketeer3.common.BracketsPair;
import bracketeer3.common.Hint;
import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.common.SingleBracket;

/**
 * Collects what one processing run found. Filled by the processor on the background job, never touches the document;
 * after {@link #freeze()} it is read-only and is handed to the UI thread, which applies it to the
 * {@link BracketeerProcessingContainer}.
 */
public final class ProcessingResult implements IBracketeerProcessingContainer {
    private final long _generation;
    private List<BracketsPair> _pairs = new ArrayList<>();
    private List<SingleBracket> _singles = new ArrayList<>();
    private List<Hint> _hints = new ArrayList<>();
    private boolean _frozen;

    ProcessingResult(final long generation) {
        _generation = generation;
    }

    /** An already frozen result without any item, used to clear the highlights. */
    static ProcessingResult empty(final long generation) {
        final ProcessingResult r = new ProcessingResult(generation);
        r.freeze();
        return r;
    }

    /** Ends the collection; afterwards the lists are unmodifiable and {@code add} throws. */
    void freeze() {
        if (_frozen) {
            return;
        }
        _frozen = true;
        _pairs = Collections.unmodifiableList(_pairs);
        _singles = Collections.unmodifiableList(_singles);
        _hints = Collections.unmodifiableList(_hints);
    }

    /** The document generation the run started on. */
    public long generation() {
        return _generation;
    }

    public List<BracketsPair> pairs() {
        return _pairs;
    }

    public List<SingleBracket> singles() {
        return _singles;
    }

    public List<Hint> hints() {
        return _hints;
    }

    private void checkNotFrozen() {
        if (_frozen) {
            throw new IllegalStateException("result is frozen"); //$NON-NLS-1$
        }
    }

    @Override
    public void add(final BracketsPair pair) {
        checkNotFrozen();
        _pairs.add(pair);
    }

    @Override
    public void add(final SingleBracket bracket) {
        checkNotFrozen();
        _singles.add(bracket);
    }

    @Override
    public void add(final Hint hint) {
        checkNotFrozen();
        _hints.add(hint);
    }

    @Override
    public BracketsPair getMatchingPair(final int openOffset, final int closeOffset) {
        for (final BracketsPair pair : _pairs) {
            final Position openPos = pair.getOpeningBracket().getPosition();
            if (openPos != null && openPos.getOffset() == openOffset) {
                final Position closePos = pair.getClosingBracket().getPosition();
                if (closePos != null && closePos.getOffset() == closeOffset) {
                    return pair;
                }
                return null;
            }
        }
        return null;
    }

    @Override
    public List<Hint> getHints() {
        return new ArrayList<>(_hints);
    }
}
