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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.junit.jupiter.api.Test;

import bracketeer3.common.MutableBool;
import bracketeer3.jdt.testutil.JavaSources;
import bracketeer3.jdt.testutil.JdtErrorLogGuard;
import bracketeer3.jdt.testutil.LargeJavaSource;
import bracketeer3.jdt.testutil.RecordingContainer;

public class BracketScannerTest {

    private static RecordingContainer scan(final String src) throws BadLocationException {
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            final IDocument doc = JavaSources.document(src);
            final RecordingContainer c = new RecordingContainer();
            BracketScanner.scan(doc, new MutableBool(false), c);
            assertEquals(0, guard.errors(), () -> "error log: " + guard.notAllowed());
            return c;
        }
    }

    @Test
    void textBlockBracketsAreNotSingles() throws Exception {
        assertEquals(Set.of(), scan("class A { String s = \"\"\"\n  f(x\n  \"\"\"; }").singleOffsets());
    }

    @Test
    void markdownCommentBracketsAreNotSingles() throws Exception {
        assertEquals(Set.of(), scan("/// see f(\nclass A {}").singleOffsets());
    }

    @Test
    void charLiteralBracketIgnored() throws Exception {
        final RecordingContainer c = scan("class A { char c = '{'; }");
        assertEquals(Set.of("8-24"), c.pairOffsets());
        assertEquals(Set.of(), c.singleOffsets());
    }

    @Test
    void bracketsInTwoStringsDoNotPair() throws Exception {
        final RecordingContainer c = scan("class A { String s = \"(\" + x + \")\"; }");
        assertEquals(Set.of("8-36"), c.pairOffsets());
        assertEquals(Set.of(), c.singleOffsets());
    }

    @Test
    void lineCommentAndBlockCommentDoNotPair() throws Exception {
        final RecordingContainer c = scan("class A { // (\n /* ) */ }");
        assertEquals(Set.of("8-24"), c.pairOffsets());
        assertEquals(Set.of(), c.singleOffsets());
    }

    @Test
    void lastCharWithoutNewline() throws Exception {
        final RecordingContainer c = scan("class A { } }");
        assertEquals(Set.of("8-10"), c.pairOffsets());
        assertEquals(Set.of(12), c.singleOffsets());
    }

    @Test
    void bracketAtOffsetZero() throws Exception {
        assertEquals(Set.of(0), scan(")").singleOffsets());
    }

    @Test
    void emptyDocument() throws Exception {
        final RecordingContainer c = scan("");
        assertTrue(c.pairs().isEmpty());
        assertTrue(c.singles().isEmpty());
    }

    @Test
    void crossedBracketsPairByKind() throws Exception {
        assertEquals(Set.of("0-4", "2-6"), scan("( [ ) ]").pairOffsets());
    }

    @Test
    void unclosedOpeningInCodeIsSingle() throws Exception {
        assertEquals(Set.of(8), scan("class A {").singleOffsets());
    }

    @Test
    void cancelStopsScan() throws Exception {
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            final IDocument doc = JavaSources.document(LargeJavaSource.generate(50));
            final RecordingContainer c = new RecordingContainer();
            BracketScanner.scan(doc, new MutableBool(true), c);
            assertTrue(c.pairs().isEmpty());
            assertTrue(c.singles().isEmpty());
            assertEquals(0, guard.errors(), () -> "error log: " + guard.notAllowed());
        }
    }

    @Test
    void eachPairIsAddedOnce() throws Exception {
        final RecordingContainer c = scan("class A { void f() { int[] a = {(1)}; } }\n");
        assertEquals(c.pairOffsets().size(), c.pairs().size());
        assertEquals(6, c.pairs().size());
    }
}
