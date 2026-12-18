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
package bracketeer3.cdt;

import java.util.Arrays;
import java.util.List;

import org.eclipse.cdt.ui.text.ICPartitions;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.ITypedRegion;
import org.eclipse.jface.text.Position;
import org.eclipse.jface.text.TextUtilities;

import bracketeer3.common.BracketsPair;
import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.common.MutableBool;
import bracketeer3.common.SingleBracket;

/**
 * Finds the {@code () [] {}} pairs of a C/C++ document in one pass over its partitions. Code (default partition)
 * shares one stack per bracket kind across the whole document; every other partition (strings, comments,
 * char literals, preprocessor lines...) gets fresh stacks, so brackets of different literals never pair with
 * each other. Code inside an inactive (preprocessor-hidden) position gets fresh stacks per position and is never
 * reported as single. Only unmatched brackets in active code are reported as singles. Angle brackets are left to
 * the AST visitors.
 */
final class BracketScanner {
    private static final String OPENING = "([{"; //$NON-NLS-1$
    private static final String CLOSING = ")]}"; //$NON-NLS-1$
    private static final int CANCEL_CHECK_INTERVAL = 1024;

    private final IDocument _doc;
    private final List<Position> _inactive;
    private final MutableBool _cancel;
    private final IBracketeerProcessingContainer _container;
    private int _sinceCancelCheck;

    /** Index of the first inactive position that may still contain the next code offset (the scan only moves forward). */
    private int _inactiveIndex;
    /** Which inactive position {@link #_inactiveStacks} belong to, -1 for none. */
    private int _inactiveStacksIndex = -1;
    private Stacks _inactiveStacks;

    private BracketScanner(final IDocument doc, final List<Position> inactive, final MutableBool cancel,
            final IBracketeerProcessingContainer container) {
        _doc = doc;
        _inactive = inactive;
        _cancel = cancel;
        _container = container;
    }

    /**
     * @param inactive the preprocessor-hidden positions of the document in offset order, without overlaps
     */
    static void scan(final IDocument doc, final List<Position> inactive, final MutableBool cancel,
            final IBracketeerProcessingContainer container) throws BadLocationException {
        new BracketScanner(doc, inactive, cancel, container).run();
    }

    private void run() throws BadLocationException {
        final ITypedRegion[] regions = TextUtilities.computePartitioning(_doc, ICPartitions.C_PARTITIONING, 0, _doc.getLength(), false);

        final Stacks code = new Stacks();
        for (final ITypedRegion region : regions) {
            if (_cancel.get()) {
                return;
            }

            final boolean isCode = IDocument.DEFAULT_CONTENT_TYPE.equals(region.getType());
            if (!scanRegion(region, code, isCode)) {
                return;
            }
        }

        // opening brackets of active code that never got closed
        for (int kind = 0; kind < OPENING.length(); kind++) {
            for (int i = 0; i < code._size[kind]; i++) {
                _container.add(new SingleBracket(code._offsets[kind][i], true, OPENING.charAt(kind)));
            }
        }
    }

    /** The stacks of the inactive position that contains the offset, null if the offset is in active code. */
    private Stacks inactiveStacksAt(final int offset) {
        while (_inactiveIndex < _inactive.size()) {
            final Position pos = _inactive.get(_inactiveIndex);
            if (offset < pos.getOffset() + pos.getLength()) {
                break;
            }
            _inactiveIndex++;
        }
        if (_inactiveIndex >= _inactive.size() || !_inactive.get(_inactiveIndex).includes(offset)) {
            return null;
        }
        if (_inactiveStacksIndex != _inactiveIndex) {
            _inactiveStacksIndex = _inactiveIndex;
            _inactiveStacks = new Stacks();
        }
        return _inactiveStacks;
    }

    /** @return false if the scan was cancelled */
    private boolean scanRegion(final ITypedRegion region, final Stacks codeStacks, final boolean isCode) throws BadLocationException {
        final int end = region.getOffset() + region.getLength();
        final Stacks otherStacks = isCode ? null : new Stacks();
        for (int offset = region.getOffset(); offset < end; offset++) {
            if (++_sinceCancelCheck >= CANCEL_CHECK_INTERVAL) {
                _sinceCancelCheck = 0;
                if (_cancel.get()) {
                    return false;
                }
            }

            final char ch = _doc.getChar(offset);
            int kind = OPENING.indexOf(ch);
            final boolean opening = kind != -1;
            if (!opening) {
                kind = CLOSING.indexOf(ch);
                if (kind == -1) {
                    continue;
                }
            }

            Stacks stacks = otherStacks;
            boolean reportSingle = false;
            if (isCode) {
                stacks = inactiveStacksAt(offset);
                if (stacks == null) {
                    stacks = codeStacks;
                    reportSingle = true;
                }
            }

            if (opening) {
                stacks.push(kind, offset);
            } else if (stacks._size[kind] > 0) {
                final int openOffset = stacks.pop(kind);
                _container.add(new BracketsPair(openOffset, OPENING.charAt(kind), offset, ch));
            } else if (reportSingle) {
                _container.add(new SingleBracket(offset, false, ch));
            }
        }
        return true;
    }

    private static final class Stacks {
        final int[][] _offsets = { new int[16], new int[16], new int[16] };
        final int[] _size = new int[3];

        void push(final int kind, final int offset) {
            if (_size[kind] == _offsets[kind].length) {
                _offsets[kind] = Arrays.copyOf(_offsets[kind], _size[kind] * 2);
            }
            _offsets[kind][_size[kind]++] = offset;
        }

        int pop(final int kind) {
            return _offsets[kind][--_size[kind]];
        }
    }
}
