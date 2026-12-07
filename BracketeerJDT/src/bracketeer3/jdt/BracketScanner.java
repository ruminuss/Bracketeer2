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
package bracketeer3.jdt;

import org.eclipse.jdt.ui.text.IJavaPartitions;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.ITypedRegion;
import org.eclipse.jface.text.TextUtilities;

import bracketeer3.common.BracketsPair;
import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.common.MutableBool;
import bracketeer3.common.SingleBracket;

/**
 * Finds the {@code () [] {}} pairs of a Java document in one pass over its partitions. Code (default partition)
 * shares one stack per bracket kind across the whole document; every other partition (strings, comments, text
 * blocks, char literals...) gets fresh stacks, so brackets of different literals never pair with each other. Only
 * unmatched brackets in code are reported as singles. Angle brackets are left to the AST visitor.
 */
final class BracketScanner {
    private static final String OPENING = "([{"; //$NON-NLS-1$
    private static final String CLOSING = ")]}"; //$NON-NLS-1$
    private static final int CANCEL_CHECK_INTERVAL = 1024;

    private final IDocument _doc;
    private final MutableBool _cancel;
    private final IBracketeerProcessingContainer _container;
    private int _sinceCancelCheck;

    private BracketScanner(final IDocument doc, final MutableBool cancel, final IBracketeerProcessingContainer container) {
        _doc = doc;
        _cancel = cancel;
        _container = container;
    }

    static void scan(final IDocument doc, final MutableBool cancel, final IBracketeerProcessingContainer container)
            throws BadLocationException {
        new BracketScanner(doc, cancel, container).run();
    }

    private void run() throws BadLocationException {
        final ITypedRegion[] regions = TextUtilities.computePartitioning(_doc, IJavaPartitions.JAVA_PARTITIONING, 0, _doc.getLength(),
                false);

        final Stacks code = new Stacks();
        for (final ITypedRegion region : regions) {
            if (_cancel.get()) {
                return;
            }

            final boolean isCode = IDocument.DEFAULT_CONTENT_TYPE.equals(region.getType());
            if (!scanRegion(region, isCode ? code : new Stacks(), isCode)) {
                return;
            }
        }

        // opening brackets of code that never got closed
        for (int kind = 0; kind < OPENING.length(); kind++) {
            for (int i = 0; i < code._size[kind]; i++) {
                final int offset = code._offsets[kind][i];
                _container.add(new SingleBracket(offset, true, OPENING.charAt(kind)));
            }
        }
    }

    /** @return false if the scan was cancelled */
    private boolean scanRegion(final ITypedRegion region, final Stacks stacks, final boolean isCode) throws BadLocationException {
        final int end = region.getOffset() + region.getLength();
        for (int offset = region.getOffset(); offset < end; offset++) {
            if (++_sinceCancelCheck >= CANCEL_CHECK_INTERVAL) {
                _sinceCancelCheck = 0;
                if (_cancel.get()) {
                    return false;
                }
            }

            final char ch = _doc.getChar(offset);
            int kind = OPENING.indexOf(ch);
            if (kind != -1) {
                stacks.push(kind, offset);
                continue;
            }

            kind = CLOSING.indexOf(ch);
            if (kind == -1) {
                continue;
            }

            if (stacks._size[kind] > 0) {
                final int openOffset = stacks.pop(kind);
                _container.add(new BracketsPair(openOffset, OPENING.charAt(kind), offset, ch));
            } else if (isCode) {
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
                _offsets[kind] = java.util.Arrays.copyOf(_offsets[kind], _size[kind] * 2);
            }
            _offsets[kind][_size[kind]++] = offset;
        }

        int pop(final int kind) {
            return _offsets[kind][--_size[kind]];
        }
    }
}
