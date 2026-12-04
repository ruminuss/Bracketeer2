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
package bracketeer3.jdt.testutil;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import bracketeer3.common.BracketsPair;
import bracketeer3.common.Hint;
import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.common.SingleBracket;

/** Records everything a processor adds, in order. */
public class RecordingContainer implements IBracketeerProcessingContainer {
    private final List<BracketsPair> _pairs = new ArrayList<>();
    private final List<SingleBracket> _singles = new ArrayList<>();
    private final List<Hint> _hints = new ArrayList<>();

    @Override
    public void add(final BracketsPair pair) {
        _pairs.add(pair);
    }

    @Override
    public void add(final SingleBracket bracket) {
        _singles.add(bracket);
    }

    @Override
    public void add(final Hint hint) {
        _hints.add(hint);
    }

    @Override
    public BracketsPair getMatchingPair(final int openOffset, final int closeOffset) {
        for (final BracketsPair p : _pairs) {
            if (p.getOpeningBracket().getPositionRaw().getOffset() == openOffset
                    && p.getClosingBracket().getPositionRaw().getOffset() == closeOffset) {
                return p;
            }
        }
        return null;
    }

    @Override
    public List<Hint> getHints() {
        return _hints;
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

    /** Distinct pairs as "open-close" offsets. */
    public Set<String> pairOffsets() {
        final Set<String> ret = new LinkedHashSet<>();
        for (final BracketsPair p : _pairs) {
            ret.add(p.getOpeningBracket().getPositionRaw().getOffset() + "-" + p.getClosingBracket().getPositionRaw().getOffset()); //$NON-NLS-1$
        }
        return ret;
    }

    public Set<Integer> singleOffsets() {
        final Set<Integer> ret = new LinkedHashSet<>();
        for (final SingleBracket s : _singles) {
            ret.add(s.getPositionRaw().getOffset());
        }
        return ret;
    }

    public List<Hint> hintsOfType(final String type) {
        final List<Hint> ret = new ArrayList<>();
        for (final Hint h : _hints) {
            if (h.getType().equals(type)) {
                ret.add(h);
            }
        }
        return ret;
    }

    /** First hint whose hint position ends at the given offset, or null. */
    public Hint hintClosingAt(final int offset) {
        for (final Hint h : _hints) {
            final org.eclipse.jface.text.Position pos = h.getHintPositionRaw();
            if (pos.getOffset() + pos.getLength() == offset) {
                return h;
            }
        }
        return null;
    }
}
