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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.eclipse.jdt.ui.text.IJavaPartitions;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.TextUtilities;
import org.eclipse.jface.text.source.ICharacterPairMatcher;
import org.junit.jupiter.api.Test;

import bracketeer3.common.BracketsPair;
import bracketeer3.common.MutableBool;
import bracketeer3.common.SingleBracket;
import bracketeer3.common.Utils;
import bracketeer3.jdt.core.internal.JavaPairMatcher;
import bracketeer3.jdt.testutil.JavaSources;
import bracketeer3.jdt.testutil.LargeJavaSource;
import bracketeer3.jdt.testutil.RecordingContainer;

/** Temporary: the new scanner finds the same pairs and singles as the old per-character matcher. */
public class BracketScannerEquivalenceTest {
    private static final char[] BRACKETS = { '{', '}', '(', ')', '[', ']', '<', '>' };
    private static final String LONELY_BRACKETS = "()[]{}"; //$NON-NLS-1$
    private static final String[] ALL_JPARTITIONS = { IJavaPartitions.JAVA_CHARACTER, IJavaPartitions.JAVA_DOC,
            IJavaPartitions.JAVA_MULTI_LINE_COMMENT, IJavaPartitions.JAVA_SINGLE_LINE_COMMENT, IJavaPartitions.JAVA_STRING };

    @Test
    void sameAsOldMatcher() throws Exception {
        check(LargeJavaSource.generate(50));
        check("class A { int[] a = {([])}; }\n");
        check("class A { ( [ ) ] }\n");
        check("class A { } ) }\n");
        check("class A { String s = \"(a)\"; }\n");
        check("class A { /* [x] */ }\n");
    }

    private static void check(final String src) throws Exception {
        final IDocument doc = JavaSources.document(src);
        final RecordingContainer old = oldScan(doc);
        final RecordingContainer now = new RecordingContainer();
        BracketScanner.scan(doc, new MutableBool(false), now);
        assertFalse(now.pairs().isEmpty());
        assertEquals(old.pairOffsets(), now.pairOffsets(), src.length() > 100 ? "large" : src);
        assertEquals(old.singleOffsets(), now.singleOffsets(), src.length() > 100 ? "large" : src);
    }

    private static RecordingContainer oldScan(final IDocument doc) throws BadLocationException {
        final JavaPairMatcher matcher = new JavaPairMatcher(BRACKETS);
        final RecordingContainer container = new RecordingContainer();
        for (int i = 1; i < doc.getLength(); i++) {
            final BracketsPair pair = getMatchingPair(matcher, doc, i);
            if (pair != null) {
                container.add(pair);
                continue;
            }
            final SingleBracket single = getLonelyBracket(doc, i);
            if (single != null) {
                container.add(single);
            }
        }
        return container;
    }

    private static SingleBracket getLonelyBracket(final IDocument doc, final int offset) throws BadLocationException {
        final int charOffset = offset - 1;
        final char prevChar = doc.getChar(Math.max(charOffset, 0));
        if (LONELY_BRACKETS.indexOf(prevChar) == -1) {
            return null;
        }
        final String partition = TextUtilities.getContentType(doc, IJavaPartitions.JAVA_PARTITIONING, charOffset, false);
        for (final String partName : ALL_JPARTITIONS) {
            if (partName.equals(partition)) {
                return null;
            }
        }
        return new SingleBracket(charOffset, Utils.isOpenningBracket(prevChar), prevChar);
    }

    private static BracketsPair getMatchingPair(final JavaPairMatcher matcher, final IDocument doc, int offset)
            throws BadLocationException {
        final IRegion region = matcher.match(doc, offset);
        if (region == null) {
            return null;
        }
        final boolean isAnchorOpening = ICharacterPairMatcher.LEFT == matcher.getAnchor();
        int targetOffset = isAnchorOpening ? region.getOffset() + region.getLength() : region.getOffset() + 1;
        offset--;
        targetOffset--;
        if (isAnchorOpening) {
            return new BracketsPair(offset, doc.getChar(offset), targetOffset, doc.getChar(targetOffset));
        }
        return new BracketsPair(targetOffset, doc.getChar(targetOffset), offset, doc.getChar(offset));
    }
}
