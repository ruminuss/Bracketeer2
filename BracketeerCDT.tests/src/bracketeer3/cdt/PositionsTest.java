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

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.eclipse.cdt.core.dom.ast.IASTPreprocessorEndifStatement;
import org.eclipse.cdt.core.dom.ast.IASTPreprocessorStatement;
import org.eclipse.cdt.core.dom.ast.IASTTranslationUnit;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.Position;
import org.junit.jupiter.api.Test;

import bracketeer3.cdt.testutil.CdtErrorLogGuard;
import bracketeer3.cdt.testutil.CppSources;
import bracketeer3.cdt.testutil.RecordingContainer;
import bracketeer3.common.Hint;
import bracketeer3.common.MutableBool;

/** CDT-4 (positions outside the document), CDT-8 (template brackets) and CDT-10 (inactive region boundary). */
public class PositionsTest {

    private static final String DECLS = "namespace std {\n" //$NON-NLS-1$
            + "template<class K, class V> struct map { };\n" //$NON-NLS-1$
            + "template<class T> struct vector { };\n" //$NON-NLS-1$
            + "struct string { };\n" //$NON-NLS-1$
            + "}\n" //$NON-NLS-1$
            + "using std::string; using std::vector; using std::map;\n" //$NON-NLS-1$
            + "template<class T> T make(T v);\n"; //$NON-NLS-1$

    /** Runs only the AST visitor (the heuristic bracket matcher may add its own pairs for '<' and '>'). */
    private static RecordingContainer visitorOnly(final String src) {
        final IASTTranslationUnit ast = CppSources.parse(src);
        final RecordingContainer out = new RecordingContainer();
        ast.accept(new ClosingBracketHintVisitor(out, CppSources.document(src), new MutableBool(false), null));
        return out;
    }

    private static void assertNoLog(final CdtErrorLogGuard guard) {
        assertEquals(0, guard.errors(), String.valueOf(guard.notAllowed()));
    }

    private static String pair(final int open, final int close) {
        return open + "-" + close; //$NON-NLS-1$
    }

    /** The visitor's pair offsets that belong to the declarations-free part of the source. */
    private static List<String> pairsAfter(final RecordingContainer out, final int start) {
        final List<String> ret = new ArrayList<>();
        for (final String p : out.pairOffsets()) {
            if (Integer.parseInt(p.substring(0, p.indexOf('-'))) >= start) {
                ret.add(p);
            }
        }
        return ret;
    }

    @Test
    void spacedTemplateArgumentsUseRealChars() {
        final String code = "std::map< K, V > m;"; //$NON-NLS-1$
        final String src = DECLS + "struct K { }; struct V { };\n" + code; //$NON-NLS-1$
        final int base = src.indexOf(code);
        final int open = base + code.indexOf('<');
        final int close = base + code.indexOf('>');
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            assertEquals(Arrays.asList(pair(open, close)), pairsAfter(visitorOnly(src), base));
            assertTrue(CppSources.process(src).pairOffsets().contains(pair(open, close)));
            assertNoLog(guard);
        }
    }

    @Test
    void nestedTemplateArgumentsCloseCorrectly() {
        final String code = "map<string, vector<int>> m;"; //$NON-NLS-1$
        final String src = DECLS + code;
        final int base = src.indexOf(code);
        final int innerOpen = base + code.indexOf("<int"); //$NON-NLS-1$
        final int outerOpen = base + code.indexOf('<');
        final int innerClose = base + code.indexOf(">>"); //$NON-NLS-1$
        final int outerClose = innerClose + 1;
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            assertEquals(Arrays.asList(pair(outerOpen, outerClose), pair(innerOpen, innerClose)),
                    sorted(pairsAfter(visitorOnly(src), base), outerOpen));
            assertNoLog(guard);
        }
    }

    /** Orders the given pairs outer first (the one opening at outerOpen) so the assertion is deterministic. */
    private static List<String> sorted(final List<String> pairs, final int outerOpen) {
        final List<String> ret = new ArrayList<>(pairs);
        ret.sort((a, b) -> Integer.compare(Integer.parseInt(a.substring(0, a.indexOf('-'))), Integer.parseInt(b.substring(0, b.indexOf('-')))));
        assertEquals(outerOpen, Integer.parseInt(ret.get(0).substring(0, ret.get(0).indexOf('-'))));
        return ret;
    }

    @Test
    void templateIdInExpressionIsPaired() {
        final String code = "void f() { auto p = make<int>(1); }"; //$NON-NLS-1$
        final String src = DECLS + code;
        final int base = src.indexOf(code);
        final int open = base + code.indexOf('<');
        final int close = base + code.indexOf('>');
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            assertEquals(Arrays.asList(pair(open, close)), pairsAfter(visitorOnly(src), base));
            assertNoLog(guard);
        }
    }

    @Test
    void commentInsideTemplateArgumentsKeepsPair() {
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            for (final String code : new String[] { "map</*c*/ string, string> m;", "map<string, string /*c*/> m;" }) { //$NON-NLS-1$ //$NON-NLS-2$
                final String src = DECLS + code;
                final int base = src.indexOf(code);
                final int open = base + code.indexOf('<');
                final int close = base + code.lastIndexOf('>');
                assertEquals(Arrays.asList(pair(open, close)), pairsAfter(visitorOnly(src), base), code);
            }
            assertNoLog(guard);
        }
    }

    @Test
    void commentBeforeTemplateArgumentsGivesNoPair() {
        final String code = "map /*c*/ <string, string> m;"; //$NON-NLS-1$
        final String src = DECLS + code;
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            assertEquals(Arrays.asList(), pairsAfter(visitorOnly(src), src.indexOf(code)));
            assertNoLog(guard);
        }
    }

    @Test
    void singleBeforeInactiveRegionIsReported() {
        final String src = "void f() { )\n#if 0\nint x;\n#endif\n}"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            assertTrue(CppSources.process(src).singleOffsets().contains(src.indexOf("{ )") + 2));
            assertNoLog(guard);
        }
    }

    @Test
    void singleAtEndOfInactiveRegionIsNotReported() {
        // the unterminated region reaches the end of the document, so its last character is inside it
        final String src = "void f() { }\n#if 0\nint x )"; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            assertTrue(!CppSources.process(src).singleOffsets().contains(src.length() - 1));
            assertNoLog(guard);
        }
    }

    @Test
    void preprocessorDirectiveWithoutLocationSkipped() {
        final String src = "#if A\nint x;\n#endif\n#ifdef B\nint y;\n#endif\n"; //$NON-NLS-1$
        final IASTPreprocessorStatement[] real = CppSources.parse(src).getAllPreprocessorStatements();
        final IASTPreprocessorStatement noLocation = (IASTPreprocessorStatement) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] { IASTPreprocessorEndifStatement.class },
                (proxy, method, args) -> {
                    if (method.getName().equals("getFileLocation")) { //$NON-NLS-1$
                        return null;
                    }
                    if (method.getName().equals("hashCode")) { //$NON-NLS-1$
                        return 1;
                    }
                    if (method.getName().equals("equals")) { //$NON-NLS-1$
                        return proxy == args[0];
                    }
                    return null;
                });
        final List<IASTPreprocessorStatement> stmts = new ArrayList<>();
        stmts.addAll(Arrays.asList(real).subList(0, 3)); // #if, #endif, #ifdef
        stmts.add(noLocation); // while a condition is open: it must neither close it nor throw
        stmts.addAll(Arrays.asList(real).subList(3, real.length)); // #endif
        final RecordingContainer out = new RecordingContainer();
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            new PreprocessorVisitor(out, CppSources.document(src), new MutableBool(false), null)
                    .visit(stmts.toArray(new IASTPreprocessorStatement[0]));
            assertEquals(2, out.hintsOfType("preprocess").size()); //$NON-NLS-1$
            assertNoLog(guard);
        }
    }

    @Test
    void nodeBeyondDocumentIsSkipped() {
        final String longSrc = "void f() { }\nvoid g() { int a = 0; if (a) { a = 1; } while (a) { break; } }\n"; //$NON-NLS-1$
        final String shortSrc = longSrc.substring(0, 30); // ends inside g
        final IDocument doc = CppSources.document(shortSrc);
        final IASTTranslationUnit ast = CppSources.parse(longSrc);
        final RecordingContainer out = new RecordingContainer();
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            assertTrue(ProcessorTestAccess.create(doc, () -> ast).process(out));
            assertNotNull(out.hintsOfType("function")); //$NON-NLS-1$
            assertEquals(1, out.hintsOfType("function").size(), String.valueOf(out.hints())); //$NON-NLS-1$
            for (final Hint h : out.hints()) {
                final Position p = h.getHintPositionRaw();
                assertTrue(p.getOffset() >= 0 && p.getOffset() + p.getLength() <= doc.getLength(), h.getType() + " " + p); //$NON-NLS-1$
            }
            assertNoLog(guard);
        }
    }
}
