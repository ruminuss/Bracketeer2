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

import java.util.ArrayList;
import java.util.List;

import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.Block;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ForStatement;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jface.text.IDocument;
import org.junit.jupiter.api.Test;

import bracketeer3.common.Hint;
import bracketeer3.jdt.testutil.JavaSources;
import bracketeer3.jdt.testutil.JdtErrorLogGuard;
import bracketeer3.jdt.testutil.RecordingContainer;

/**
 * JDT-1, JDT-4, JDT-5, JDT-6: scope tracking of the closing bracket hints (break/continue, switch expressions,
 * nested methods) and skipping of AST nodes whose positions do not fit the document.
 */
public class ScopeHintsTest {

    @Test
    void anonymousClassInLoopKeepsBreakHint() {
        final String src = "class A {\n" //
                + "    void f(java.util.List<String> list) {\n" //
                + "        for (String s : list) {\n" //
                + "            Runnable r = new Runnable() { public void run() {} };\n" //
                + "            if (s.isEmpty()) break;\n" //
                + "        }\n" //
                + "    }\n" //
                + "}\n";
        final Hint hint = singleBreakHint(process(src), src, "break;");
        assertEquals("break-foreach", hint.getType());
        assertEquals("foreach( list )", hint.getTxt());
    }

    @Test
    void localRecordInLoopKeepsBreakHint() {
        final String src = "class A {\n" //
                + "    void f() {\n" //
                + "        for (int i = 0; i < 3; i++) {\n" //
                + "            record R(int a) {}\n" //
                + "            break;\n" //
                + "        }\n" //
                + "    }\n" //
                + "}\n";
        final Hint hint = singleBreakHint(process(src), src, "break;");
        assertEquals("break-for", hint.getType());
        assertEquals("for( i < 3 )", hint.getTxt());
    }

    @Test
    void lambdaBlockInLoopKeepsBreakHint() {
        final String src = "class A {\n" //
                + "    void f() {\n" //
                + "        for (int i = 0; i < 3; i++) {\n" //
                + "            Runnable r = () -> { int z = 0; };\n" //
                + "            break;\n" //
                + "        }\n" //
                + "    }\n" //
                + "}\n";
        final Hint hint = singleBreakHint(process(src), src, "break;");
        assertEquals("break-for", hint.getType());
        assertEquals("for( i < 3 )", hint.getTxt());
    }

    @Test
    void switchExpressionHasSwitchHint() {
        final String src = "class A { int f(int x) { return switch (x) { case 1 -> 2; default -> 3; }; } }";
        final List<Hint> switches = process(src).hintsOfType("switch");
        assertEquals(1, switches.size(), "switch hints");
        assertEquals("switch( x )", switches.get(0).getTxt());
        assertEquals(src.indexOf("}; }"), switches.get(0).getHintPositionRaw().getOffset(), "hint at the switch's closing brace");
    }

    @Test
    void switchExpressionInsideCaseDoesNotBreakOuter() {
        final String src = "class A {\n" //
                + "    void f(int a, int b) {\n" //
                + "        switch (a) {\n" //
                + "            case 1:\n" //
                + "                int y = switch (b) { case 2 -> 3; default -> 4; };\n" //
                + "                break;\n" //
                + "        }\n" //
                + "    }\n" //
                + "}\n";
        final Hint hint = singleBreakHint(process(src), src, "break;");
        assertEquals("break-case", hint.getType());
        assertEquals("switch( a ) - case: 1", hint.getTxt());
    }

    @Test
    void switchExpressionInLoopKeepsCases() {
        final String src = "class A {\n" //
                + "    void f(int a, int b) {\n" //
                + "        while (a > 0) {\n" //
                + "            switch (a) {\n" //
                + "                case 1:\n" //
                + "                    int y = switch (b) { case 2 -> 3; default -> 4; };\n" //
                + "                    break;\n" //
                + "            }\n" //
                + "        }\n" //
                + "    }\n" //
                + "}\n";
        final Hint hint = singleBreakHint(process(src), src, "break;");
        assertEquals("break-case", hint.getType());
        assertEquals("switch( a ) - case: 1", hint.getTxt());
    }

    @Test
    void continueInSwitchGoesToLoop() {
        final String src = "class A {\n" //
                + "    void f(int n) {\n" //
                + "        for (int i = 0; i < n; i++) {\n" //
                + "            switch (i) {\n" //
                + "                case 1:\n" //
                + "                    continue;\n" //
                + "                default:\n" //
                + "                    break;\n" //
                + "            }\n" //
                + "        }\n" //
                + "    }\n" //
                + "}\n";
        final Hint hint = singleBreakHint(process(src), src, "continue;");
        assertEquals("break-for", hint.getType());
        assertEquals("for( i < n )", hint.getTxt());
    }

    @Test
    void labeledContinueHasNoHint() {
        final String src = "class A {\n" //
                + "    void f() {\n" //
                + "        outer: for (int i = 0; i < 3; i++) {\n" //
                + "            for (int j = 0; j < 3; j++) {\n" //
                + "                continue outer;\n" //
                + "            }\n" //
                + "        }\n" //
                + "    }\n" //
                + "}\n";
        final RecordingContainer c = process(src);
        assertEquals(List.of(), hintsAt(c, src.indexOf("continue outer;") + "continue outer".length()));
    }

    @Test
    void nodeWithBadPositionIsSkipped() {
        final String src = "class A {\n" //
                + "    void f() {\n" //
                + "        for (int i = 0; i < 3; i++) {\n" //
                + "            break;\n" //
                + "        }\n" //
                + "    }\n" //
                + "}\n";
        final RecordingContainer expected = process(src);

        final CompilationUnit cu = JavaSources.parse(src, true);
        final MethodDeclaration method = ((TypeDeclaration) cu.types().get(0)).getMethods()[0];
        final AST ast = cu.getAST();
        final ForStatement bad = ast.newForStatement();
        bad.setBody(ast.newBlock());
        @SuppressWarnings("unchecked")
        final List<Object> statements = method.getBody().statements();
        statements.add(bad);
        assertEquals(-1, bad.getStartPosition(), "synthetic node has no position");

        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            final IDocument doc = JavaSources.document(src);
            final RecordingContainer c = new RecordingContainer();
            final boolean completed = new BracketeerJdtProcessor(doc, (d, m) -> cu).process(c);

            assertTrue(completed, "processing completed without cancel");
            assertEquals(expected.hints(), c.hints(), "hints of the original source");
            assertEquals(expected.pairOffsets(), c.pairOffsets(), "pairs of the original source");
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed());
        }
    }

    @Test
    void hintsSurviveAcrossMethods() {
        final String src = "class A {\n" //
                + "    void f() {\n" //
                + "        for (int i = 0; i < 3; i++) {\n" //
                + "            break;\n" //
                + "        }\n" //
                + "    }\n" //
                + "    void g() {\n" //
                + "        while (true) {\n" //
                + "            break;\n" //
                + "        }\n" //
                + "    }\n" //
                + "}\n";
        final RecordingContainer c = process(src);
        final Hint second = breakHintAt(c, src.lastIndexOf("break;") + "break".length());
        assertEquals("break-while", second.getType());
        assertEquals("while( true )", second.getTxt());
        final Hint first = breakHintAt(c, src.indexOf("break;") + "break".length());
        assertEquals("break-for", first.getType());
    }

    private static RecordingContainer process(final String src) {
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            final RecordingContainer c = JavaSources.process(src);
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed());
            return c;
        }
    }

    /** The break/continue hint of the only statement starting with {@code stmt}; the hint sits on its ';'. */
    private static Hint singleBreakHint(final RecordingContainer c, final String src, final String stmt) {
        final int at = src.indexOf(stmt);
        assertEquals(at, src.lastIndexOf(stmt), "statement is unique in the source");
        return breakHintAt(c, at + stmt.length() - 1);
    }

    private static Hint breakHintAt(final RecordingContainer c, final int offset) {
        final List<Hint> found = new ArrayList<>();
        for (final Hint h : hintsAt(c, offset)) {
            if (h.getType().startsWith("break-")) {
                found.add(h);
            }
        }
        assertEquals(1, found.size(), () -> "break hints at " + offset + " among " + describe(c.hints()));
        return found.get(0);
    }

    private static List<Hint> hintsAt(final RecordingContainer c, final int offset) {
        final List<Hint> ret = new ArrayList<>();
        for (final Hint h : c.hints()) {
            if (h.getHintPositionRaw().getOffset() == offset) {
                ret.add(h);
            }
        }
        return ret;
    }

    private static List<String> describe(final List<Hint> hints) {
        final List<String> ret = new ArrayList<>();
        for (final Hint h : hints) {
            ret.add(h.getType() + "@" + h.getHintPositionRaw().getOffset() + ":" + h.getTxt());
        }
        return ret;
    }
}
