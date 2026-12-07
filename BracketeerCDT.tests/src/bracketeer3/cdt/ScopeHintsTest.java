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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import bracketeer3.cdt.testutil.CdtErrorLogGuard;
import bracketeer3.cdt.testutil.CppSources;
import bracketeer3.cdt.testutil.RecordingContainer;
import bracketeer3.common.Hint;

/** CDT-1, CDT-2, CDT-6 and the easy part of CDT-11: scope tracking and hint texts. */
public class ScopeHintsTest {

    private static final String VECTOR = "namespace std { template<class T> struct vector { T* begin(); T* end(); }; }\n"; //$NON-NLS-1$

    private static int endOf(final String src, final String token) {
        final int i = src.indexOf(token);
        assertTrue(i >= 0, token + " in " + src);
        return i + token.length() - 1;
    }

    /** The hint of the given type that closes at the last character of the first occurrence of the token. */
    private static Hint hintAt(final RecordingContainer out, final String type, final String src, final String token) {
        return hintAtOffset(out, type, endOf(src, token), token);
    }

    /** A hint's position is the offset of the character that closes it. */
    private static Hint hintAtOffset(final RecordingContainer out, final String type, final int end, final String token) {
        for (final Hint h : out.hintsOfType(type)) {
            if (h.getHintPositionRaw().getOffset() == end) {
                return h;
            }
        }
        throw new AssertionError("no " + type + " hint ending at " + token + " in " + out.hints()); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
    }

    private static void assertNoLog(final CdtErrorLogGuard guard) {
        assertEquals(0, guard.errors(), String.valueOf(guard.notAllowed()));
    }

    @Test
    void rangeForBreakGoesToFor() {
        final String src = VECTOR + "void f(int k, std::vector<int> v) { switch(k){ case 1: for(auto& x : v){ if(x) break; } } }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final RecordingContainer out = CppSources.process(src);
            final Hint brk = hintAt(out, "break-for", src, "break;"); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals("for( auto& x : v )", brk.getTxt()); //$NON-NLS-1$
            final Hint forHint = hintAtOffset(out, "for", src.indexOf("} } }"), "for body end"); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals("for( auto& x : v )", forHint.getTxt()); //$NON-NLS-1$
            assertEquals(1, out.hintsOfType("for").size()); //$NON-NLS-1$
            assertNoLog(guard);
        }
    }

    @Test
    void rangeForWithoutOuterScope() {
        final String src = "void f(int* v) { for (int x : v) { break; } }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final RecordingContainer out = CppSources.process(src);
            assertEquals(1, out.hintsOfType("break-for").size()); //$NON-NLS-1$
            assertNoLog(guard);
        }
    }

    @Test
    void continueInSwitchGoesToLoop() {
        final String src = "void f(bool run, int c) { while(run){ switch(c){ case 1: continue; } } }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final RecordingContainer out = CppSources.process(src);
            final Hint h = hintAt(out, "break-while", src, "continue;"); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals("while( run )", h.getTxt()); //$NON-NLS-1$
            assertEquals(0, out.hintsOfType("break-case").size()); //$NON-NLS-1$
            assertNoLog(guard);
        }
    }

    @Test
    void switchWithDeclarationCondition() {
        final String src = "int next(); void f() { switch (int k = next()) { case 1: break; } }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final RecordingContainer out = CppSources.process(src);
            final List<Hint> sw = out.hintsOfType("switch"); //$NON-NLS-1$
            assertEquals(1, sw.size());
            assertEquals("switch( int k = next() )", sw.get(0).getTxt()); //$NON-NLS-1$
            final Hint brk = hintAt(out, "break-case", src, "break;"); //$NON-NLS-1$ //$NON-NLS-2$
            assertNotNull(brk);
            assertNoLog(guard);
        }
    }

    @Test
    void switchWithoutBodyKeepsLaterHints() {
        final String src = "void f(int a) { switch (a) } void g() { for(;;) { break; } }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final RecordingContainer out = CppSources.process(src);
            final Hint h = hintAt(out, "break-for", src, "break;"); //$NON-NLS-1$ //$NON-NLS-2$
            assertNotNull(h);
            assertNoLog(guard);
        }
    }

    @Test
    void localClassInLoopKeepsBreakHint() {
        final String src = "void f() { for (;;) { struct L { void m() {} }; break; } }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final RecordingContainer out = CppSources.process(src);
            assertNotNull(hintAt(out, "break-for", src, "break;")); //$NON-NLS-1$ //$NON-NLS-2$
            assertNoLog(guard);
        }
    }

    @Test
    void lambdaInLoopKeepsBreakHint() {
        // a break inside the lambda (outside any loop of its own) must not attach to the outer loop
        final String src = "void f() { for (;;) { auto l = [](){ break; }; break; } }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final RecordingContainer out = CppSources.process(src);
            final List<Hint> breaks = out.hintsOfType("break-for"); //$NON-NLS-1$
            assertEquals(1, breaks.size(), String.valueOf(out.hints()));
            assertEquals(src.lastIndexOf("break;") + "break;".length() - 1, breaks.get(0).getHintPositionRaw().getOffset()); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals("for(  )", breaks.get(0).getTxt()); //$NON-NLS-1$
            assertNoLog(guard);
        }
    }

    @Test
    void whileWithDeclarationConditionHint() {
        final String src = "int g(); void f() { while (int x = g()) { } }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final RecordingContainer out = CppSources.process(src);
            final List<Hint> w = out.hintsOfType("while"); //$NON-NLS-1$
            assertEquals(1, w.size());
            assertEquals("while( int x = g() )", w.get(0).getTxt()); //$NON-NLS-1$
            assertNoLog(guard);
        }
    }

    @Test
    void nestedDeclaratorFunctionHint() {
        final String src = "void f(int (*cb)(int)) { }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final RecordingContainer out = CppSources.process(src);
            final List<Hint> fn = out.hintsOfType("function"); //$NON-NLS-1$
            assertEquals(1, fn.size());
            assertEquals("f( cb )", fn.get(0).getTxt()); //$NON-NLS-1$
            assertNoLog(guard);
        }
    }

    @Test
    void knrFunctionHint() {
        final String src = "int f(a, b) int a; int b; { return 0; }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final RecordingContainer out = CppSources.processC(src);
            final List<Hint> fn = out.hintsOfType("function"); //$NON-NLS-1$
            assertEquals(1, fn.size());
            assertEquals("f( a, b )", fn.get(0).getTxt()); //$NON-NLS-1$
            assertNoLog(guard);
        }
    }

    @Test
    void ifWithoutThenClauseDoesNotLog() {
        final String src = "void f(int a) { if (a) } void g() { for(;;) { break; } }"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final RecordingContainer out = CppSources.process(src);
            assertEquals(0, out.hintsOfType("if").size(), String.valueOf(out.hints())); //$NON-NLS-1$
            assertNotNull(hintAt(out, "break-for", src, "break;")); //$NON-NLS-1$ //$NON-NLS-2$
            assertNoLog(guard);
        }
    }
}
