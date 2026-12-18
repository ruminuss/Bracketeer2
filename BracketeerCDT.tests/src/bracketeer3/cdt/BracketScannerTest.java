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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.Position;
import org.junit.jupiter.api.Test;

import bracketeer3.cdt.testutil.CdtErrorLogGuard;
import bracketeer3.cdt.testutil.CppSources;
import bracketeer3.cdt.testutil.LargeCppSource;
import bracketeer3.cdt.testutil.RecordingContainer;
import bracketeer3.common.BracketsPair;
import bracketeer3.common.MutableBool;

/** CDT-9: one scan over the partitions for ( ) [ ] { }, and CDT-12/unconfirmed question 2: '<' '>' only from the AST. */
public class BracketScannerTest {

    private static RecordingContainer scan(final String src, final List<Position> inactive) throws BadLocationException {
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final IDocument doc = CppSources.document(src);
            final RecordingContainer c = new RecordingContainer();
            BracketScanner.scan(doc, inactive, new MutableBool(false), c);
            assertEquals(0, guard.errors(), () -> "error log: " + guard.notAllowed());
            return c;
        }
    }

    private static RecordingContainer scan(final String src) throws BadLocationException {
        return scan(src, List.of());
    }

    private static String pair(final int open, final int close) {
        return open + "-" + close; //$NON-NLS-1$
    }

    /** Offsets of every bracket that belongs to some pair. */
    private static Set<Integer> pairedOffsets(final RecordingContainer c) {
        final Set<Integer> ret = new HashSet<>();
        for (final BracketsPair p : c.pairs()) {
            ret.add(p.getOpeningBracket().getPositionRaw().getOffset());
            ret.add(p.getClosingBracket().getPositionRaw().getOffset());
        }
        return ret;
    }

    @Test
    void bracketsInTwoStringsDoNotPair() throws Exception {
        final RecordingContainer c = scan("const char* s = \"(\"; const char* t = \")\";"); //$NON-NLS-1$
        assertEquals(Set.of(), c.pairOffsets());
        assertEquals(Set.of(), c.singleOffsets());
    }

    @Test
    void charLiteralBracketIgnored() throws Exception {
        final String src = "char c = '{'; struct A { };"; //$NON-NLS-1$
        final RecordingContainer c = scan(src);
        assertEquals(Set.of(pair(src.indexOf("{ }"), src.indexOf("}"))), c.pairOffsets()); //$NON-NLS-1$ //$NON-NLS-2$
        assertEquals(Set.of(), c.singleOffsets());
    }

    @Test
    void inactiveBraceDoesNotPairWithActive() throws Exception {
        final String src = "void f() {\n#if 0\n{\n#endif\n}"; //$NON-NLS-1$
        final int start = src.indexOf("#if"); //$NON-NLS-1$
        final int end = src.indexOf("#endif") + "#endif".length(); //$NON-NLS-1$ //$NON-NLS-2$
        final RecordingContainer c = scan(src, List.of(new Position(start, end - start)));
        assertTrue(c.pairOffsets().contains(pair(src.indexOf("{"), src.lastIndexOf("}"))), c.pairOffsets().toString()); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        assertEquals(Set.of(), c.singleOffsets());
    }

    @Test
    void activeBracketsAroundInactiveRegionStillPair() throws Exception {
        final String src = "int a[2];\n#if 0\n]\n#endif\nint b[3];"; //$NON-NLS-1$
        final int start = src.indexOf("#if"); //$NON-NLS-1$
        final int end = src.indexOf("#endif") + "#endif".length(); //$NON-NLS-1$ //$NON-NLS-2$
        final RecordingContainer c = scan(src, List.of(new Position(start, end - start)));
        assertEquals(Set.of(pair(src.indexOf("["), src.indexOf("2]") + 1), pair(src.indexOf("[3"), src.indexOf("3]") + 1)), c.pairOffsets()); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$
        assertEquals(Set.of(), c.singleOffsets());
    }

    @Test
    void unterminatedIfIsInactiveToEnd() throws Exception {
        final String src = "#if 0\nvoid f() { ("; //$NON-NLS-1$
        final RecordingContainer c = scan(src, List.of(new Position(0, src.length())));
        assertEquals(Set.of(), c.singleOffsets());
        // through the whole processor: the AST reports the unterminated #if as inactive
        final RecordingContainer p = CppSources.process(src);
        assertEquals(Set.of(), p.singleOffsets());
    }

    @Test
    void lastCharWithoutNewline() throws Exception {
        final String src = "struct A { }; }"; //$NON-NLS-1$
        final RecordingContainer c = scan(src);
        assertEquals(Set.of(src.length() - 1), c.singleOffsets());
        assertEquals(Set.of(pair(src.indexOf("{"), src.indexOf("}"))), c.pairOffsets()); //$NON-NLS-1$ //$NON-NLS-2$
    }

    @Test
    void emptyDocument() throws Exception {
        final RecordingContainer c = scan(""); //$NON-NLS-1$
        assertEquals(Set.of(), c.pairOffsets());
        assertEquals(Set.of(), c.singleOffsets());
    }

    @Test
    void cancelStopsScan() throws Exception {
        final IDocument doc = CppSources.document(LargeCppSource.generate(200));
        final RecordingContainer c = new RecordingContainer();
        BracketScanner.scan(doc, List.of(), new MutableBool(true), c);
        assertEquals(0, c.pairs().size());
        assertEquals(0, c.singles().size());
    }

    @Test
    void comparisonsAreNotPaired() {
        final String src = "int f(int a, int b, int c, int d) { if (a < b && c > d) return 1; return 0; }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final Set<Integer> paired = pairedOffsets(CppSources.processC(src));
            assertFalse(paired.contains(src.indexOf('<')));
            assertFalse(paired.contains(src.indexOf('>')));
            final Set<Integer> pairedCpp = pairedOffsets(CppSources.process(src));
            assertFalse(pairedCpp.contains(src.indexOf('<')));
            assertFalse(pairedCpp.contains(src.indexOf('>')));
            assertEquals(0, guard.errors(), String.valueOf(guard.notAllowed()));
        }
    }

    @Test
    void shiftIsNotPaired() {
        final String src = "int f(int x) { return x >> 2; }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final Set<Integer> paired = pairedOffsets(CppSources.process(src));
            assertFalse(paired.contains(src.indexOf('>')));
            assertFalse(paired.contains(src.indexOf('>') + 1));
            assertEquals(0, guard.errors(), String.valueOf(guard.notAllowed()));
        }
    }

    @Test
    void templateDeclarationPaired() {
        final String src = "template <typename T> T id(T t) { return t; }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            assertTrue(CppSources.process(src).pairOffsets().contains(pair(src.indexOf('<'), src.indexOf('>'))));
            assertEquals(0, guard.errors(), String.valueOf(guard.notAllowed()));
        }
    }

    @Test
    void templateDeclarationWithSpacesAndDefaults() {
        final String src = "template<  class T = int , int N = 3  >struct S { };"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            assertTrue(CppSources.process(src).pairOffsets().contains(pair(src.indexOf('<'), src.indexOf("  >") + 2))); //$NON-NLS-1$
            assertEquals(0, guard.errors(), String.valueOf(guard.notAllowed()));
        }
    }

    @Test
    void emptyTemplateDeclarationHasNoPair() {
        final String src = "template<class T> struct X { };\ntemplate<> struct X<int> { };"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final Set<Integer> paired = pairedOffsets(CppSources.process(src));
            final int empty = src.indexOf("template<>") + "template".length(); //$NON-NLS-1$ //$NON-NLS-2$
            assertFalse(paired.contains(empty));
            assertFalse(paired.contains(empty + 1));
            assertTrue(paired.contains(src.indexOf('<')));
            assertEquals(0, guard.errors(), String.valueOf(guard.notAllowed()));
        }
    }

    @Test
    void castPaired() {
        final String src = "int f(double d) { return static_cast<int>(d); }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            assertTrue(CppSources.process(src).pairOffsets().contains(pair(src.indexOf('<'), src.indexOf('>'))));
            assertEquals(0, guard.errors(), String.valueOf(guard.notAllowed()));
        }
    }

    @Test
    void angleIncludePaired() {
        final String src = "#include <vector>\n"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            assertTrue(CppSources.process(src).pairOffsets().contains(pair(src.indexOf('<'), src.indexOf('>'))));
            assertEquals(0, guard.errors(), String.valueOf(guard.notAllowed()));
        }
    }

    @Test
    void angleIncludeWithTrailingCommentPairsFirstClosing() {
        final String src = "#include <vector> // a > b\n"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final Set<String> pairs = CppSources.process(src).pairOffsets();
            assertTrue(pairs.contains(pair(src.indexOf('<'), src.indexOf('>'))), pairs.toString());
            assertEquals(0, guard.errors(), String.valueOf(guard.notAllowed()));
        }
    }

    @Test
    void quotedIncludeWithAngleCharsHasNoPair() {
        final String src = "#include \"a<b>.h\"\n"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            assertFalse(pairedOffsets(CppSources.process(src)).contains(src.indexOf('<')));
            assertEquals(0, guard.errors(), String.valueOf(guard.notAllowed()));
        }
    }
}
