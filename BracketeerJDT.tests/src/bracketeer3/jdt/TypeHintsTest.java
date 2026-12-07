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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import bracketeer3.common.BracketsPair;
import bracketeer3.common.Hint;
import bracketeer3.jdt.testutil.JavaSources;
import bracketeer3.jdt.testutil.JdtErrorLogGuard;
import bracketeer3.jdt.testutil.RecordingContainer;

/**
 * JDT-7, JDT-8, JDT-9: "type" hints for records, enums and annotation types, and {@code <>} pairs placed on the
 * real '<' and '>' characters (spaces, comments, several lines, nested generics, diamond).
 */
public class TypeHintsTest {

    @Test
    void recordHasTypeHint() {
        final String src = "record Pair<A, B>(A a, B b) {}";
        final RecordingContainer c = process(src);
        assertTypeHint(c, "Pair", src.lastIndexOf('}'));
        assertAnglePair(c, src, src.indexOf('<'), src.indexOf('>'));
    }

    @Test
    void enumHasTypeHint() {
        final String src = "enum E { X, Y }";
        assertTypeHint(process(src), "E", src.lastIndexOf('}'));
    }

    @Test
    void annotationTypeHasTypeHint() {
        final String src = "@interface Ann { int v(); }";
        assertTypeHint(process(src), "Ann", src.lastIndexOf('}'));
    }

    @Test
    void genericMethodTypeParametersPaired() {
        final String src = "class A {\n" //
                + "    public <T extends Comparable<T>> T max(T a, T b) { return a; }\n" //
                + "}\n";
        final RecordingContainer c = process(src);
        final int outerOpen = src.indexOf("<T extends");
        final int innerOpen = src.indexOf("<T>>");
        assertAnglePair(c, src, outerOpen, innerOpen + 3);
        assertAnglePair(c, src, innerOpen, innerOpen + 2);
    }

    @Test
    void spacedTypeArgumentsUseRealChars() {
        final String src = "import java.util.*;\nclass A {\n    List< String > l;\n}\n";
        final RecordingContainer c = process(src);
        assertAnglePair(c, src, src.indexOf('<'), src.indexOf('>'));
    }

    @Test
    void commentInTypeArgumentsUsesRealChars() {
        final String src = "import java.util.*;\nclass A<K, V> {\n    Map<K, /*c*/ V > m;\n}\n";
        final RecordingContainer c = process(src);
        assertAnglePair(c, src, src.indexOf("<K, /*"), src.indexOf("V >") + 2);
        assertAnglePair(c, src, src.indexOf("<K, V>"), src.indexOf("V>") + 1);
    }

    @Test
    void multiLineTypeArgumentsUseRealChars() {
        final String src = "import java.util.*;\nclass A {\n    Map<\n        String,\n        Integer\n    > m;\n}\n";
        final RecordingContainer c = process(src);
        assertAnglePair(c, src, src.indexOf('<'), src.indexOf('>'));
    }

    @Test
    void nestedGenericsCloseCorrectly() {
        final String src = "import java.util.*;\nclass A {\n    List<List<String>> l;\n}\n";
        final RecordingContainer c = process(src);
        final int close = src.indexOf(">>");
        assertAnglePair(c, src, src.indexOf("<List"), close + 1);
        assertAnglePair(c, src, src.indexOf("<String"), close);
        assertEquals(2, anglePairCount(c, src), () -> "angle pairs among " + c.pairOffsets());
    }

    @Test
    void diamondIsPaired() {
        final String src = "import java.util.*;\nclass A {\n    List<String> l = new ArrayList<>();\n}\n";
        final RecordingContainer c = process(src);
        final int diamond = src.indexOf("<>");
        assertAnglePair(c, src, diamond, diamond + 1);
        assertAnglePair(c, src, src.indexOf("<String>"), src.indexOf("String>") + 6);
        assertEquals(2, anglePairCount(c, src), () -> "angle pairs among " + c.pairOffsets());
    }

    /**
     * A comment between the type name and '<' puts the first non-blank character after the name on the comment,
     * not on '<': the pair is left out rather than placed on the wrong character.
     */
    @Test
    void commentBeforeTypeArgumentsGivesNoWrongPair() {
        final String src = "import java.util.*;\nclass A {\n    List /*c*/ <String> l;\n}\n";
        final RecordingContainer c = process(src);
        assertNoWrongAnglePair(c, src);
        assertEquals(0, anglePairCount(c, src), () -> "angle pairs among " + c.pairOffsets());
    }

    private static RecordingContainer process(final String src) {
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            final RecordingContainer c = JavaSources.process(src);
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed());
            return c;
        }
    }

    private static void assertTypeHint(final RecordingContainer c, final String name, final int closingBrace) {
        Hint hint = null;
        for (final Hint h : c.hintsOfType("type")) {
            if (h.getHintPositionRaw().getOffset() == closingBrace) {
                hint = h;
            }
        }
        assertNotNull(hint, "type hint at " + closingBrace + " among " + c.hints());
        assertEquals("type", hint.getType());
        assertEquals(name, hint.getTxt());
    }

    /** The pair is present at exactly these offsets, and no '<>' pair points at a character that is not '<' or '>'. */
    private static void assertAnglePair(final RecordingContainer c, final String src, final int open, final int close) {
        assertEquals('<', src.charAt(open), "open char at " + open);
        assertEquals('>', src.charAt(close), "close char at " + close);
        assertTrue(c.pairOffsets().contains(open + "-" + close), () -> "pair " + open + "-" + close + " among " + c.pairOffsets());
        assertNoWrongAnglePair(c, src);
    }

    /** No '<>' pair points at a character that is not '<' or '>'. */
    private static void assertNoWrongAnglePair(final RecordingContainer c, final String src) {
        final List<BracketsPair> pairs = c.pairs();
        for (final BracketsPair p : pairs) {
            final int o = p.getOpeningBracket().getPositionRaw().getOffset();
            final int e = p.getClosingBracket().getPositionRaw().getOffset();
            final boolean angle = src.charAt(o) == '<' || src.charAt(e) == '>';
            if (angle) {
                assertEquals('<', src.charAt(o), "angle pair open at " + o);
                assertEquals('>', src.charAt(e), "angle pair close at " + e);
            }
            assertFalse(src.charAt(o) == '(' && src.charAt(e) == '>', "mixed pair");
        }
    }

    /** The number of pairs that open on '<'. */
    private static int anglePairCount(final RecordingContainer c, final String src) {
        int count = 0;
        for (final BracketsPair p : c.pairs()) {
            if (src.charAt(p.getOpeningBracket().getPositionRaw().getOffset()) == '<') {
                count++;
            }
        }
        return count;
    }
}
