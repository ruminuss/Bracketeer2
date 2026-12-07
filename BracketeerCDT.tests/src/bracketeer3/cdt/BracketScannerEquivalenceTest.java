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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.eclipse.cdt.core.dom.ast.IASTTranslationUnit;
import org.eclipse.cdt.ui.text.ICPartitions;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.Position;
import org.eclipse.jface.text.TextUtilities;
import org.eclipse.jface.text.source.ICharacterPairMatcher;
import org.junit.jupiter.api.Test;

import bracketeer3.cdt.core.internals.CPairMatcher;
import bracketeer3.cdt.testutil.CppSources;
import bracketeer3.cdt.testutil.LargeCppSource;
import bracketeer3.cdt.testutil.RecordingContainer;
import bracketeer3.common.BracketsPair;
import bracketeer3.common.SingleBracket;
import bracketeer3.common.Utils;

/** Temporary: the new scan gives the same ( ) [ ] { } pairs and singles as the old heuristic matcher loop. */
public class BracketScannerEquivalenceTest {
    private static final char[] BRACKETS = { '{', '}', '(', ')', '[', ']' };

    private static BracketsPair oldPair(final CPairMatcher matcher, final IDocument doc, int offset) throws BadLocationException {
        final IRegion region = matcher.match(doc, offset);
        if (region == null) {
            return null;
        }
        final boolean isAnchorOpening = ICharacterPairMatcher.LEFT == matcher.getAnchor();
        int target = isAnchorOpening ? region.getOffset() + region.getLength() : region.getOffset() + 1;
        offset--;
        target--;
        return isAnchorOpening ? new BracketsPair(offset, doc.getChar(offset), target, doc.getChar(target))
                : new BracketsPair(target, doc.getChar(target), offset, doc.getChar(offset));
    }

    private static SingleBracket oldSingle(final IDocument doc, final int offset, final List<Position> inactive) throws BadLocationException {
        final int charOffset = offset - 1;
        final char ch = doc.getChar(Math.max(charOffset, 0));
        if ("()[]{}".indexOf(ch) == -1) { //$NON-NLS-1$
            return null;
        }
        final String partition = TextUtilities.getContentType(doc, ICPartitions.C_PARTITIONING, charOffset, false);
        for (final String name : ICPartitions.ALL_CPARTITIONS) {
            if (name.equals(partition)) {
                return null;
            }
        }
        for (final Position pos : inactive) {
            if (pos.includes(charOffset)) {
                return null;
            }
        }
        return new SingleBracket(charOffset, Utils.isOpenningBracket(ch), ch);
    }

    private static RecordingContainer oldResult(final String src) throws BadLocationException {
        final IDocument doc = CppSources.document(src);
        final IASTTranslationUnit ast = CppSources.parse(src);
        final List<Position> inactive = BracketeerCdtProcessor.collectInactiveCodePositions(ast, doc);
        final CPairMatcher matcher = new CPairMatcher(BRACKETS);
        matcher.updateInactiveCodePositions(inactive);
        final RecordingContainer c = new RecordingContainer();
        for (int i = 1; i < doc.getLength() + 1; i++) {
            final BracketsPair pair = oldPair(matcher, doc, i);
            if (pair != null) {
                c.add(pair);
                continue;
            }
            final SingleBracket single = oldSingle(doc, i, inactive);
            if (single != null) {
                c.add(single);
            }
        }
        return c;
    }

    private static void assertSame(final String src) throws BadLocationException {
        final RecordingContainer old = oldResult(src);
        final RecordingContainer now = CppSources.process(src);
        assertEquals(old.pairOffsets(), now.pairOffsets(), "pairs of: " + src); //$NON-NLS-1$
        assertEquals(old.singleOffsets(), now.singleOffsets(), "singles of: " + src); //$NON-NLS-1$
    }

    @Test
    void sameAsOldMatcher() throws Exception {
        assertSame(LargeCppSource.generate(50));
        assertSame("int a = {([])};\n"); //$NON-NLS-1$
        assertSame("int a = ( [ ) ];\n"); //$NON-NLS-1$
        assertSame("int a = x);\n"); //$NON-NLS-1$
        assertSame("int a = (x;\n"); //$NON-NLS-1$
        assertSame("const char* s = \"(a)\";\n"); //$NON-NLS-1$
        assertSame("/* [x] */ int a;\n"); //$NON-NLS-1$
        assertSame("void f() {\n#if 0\n{\n#endif\n}\n"); //$NON-NLS-1$
    }
}
