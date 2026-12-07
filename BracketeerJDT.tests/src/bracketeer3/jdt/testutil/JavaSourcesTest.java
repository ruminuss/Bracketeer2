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
package bracketeer3.jdt.testutil;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.jdt.ui.text.IJavaPartitions;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.TextUtilities;
import org.junit.jupiter.api.Test;

import bracketeer3.common.Hint;

public class JavaSourcesTest {

    @Test
    void documentHasJavaPartitions() throws BadLocationException {
        final String src = "class A { String s = \"(\"; }";
        final IDocument doc = JavaSources.document(src);
        final int offset = src.indexOf('(');
        assertEquals(IJavaPartitions.JAVA_STRING, TextUtilities.getContentType(doc, IJavaPartitions.JAVA_PARTITIONING, offset, false));
    }

    @Test
    void processFindsPairsAndHints() {
        final String src = "class A { void f() { for (;;) { break; } } }";
        final RecordingContainer c;
        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            c = JavaSources.process(src);
            assertEquals(0, guard.errors(), () -> "error log: " + guard.notAllowed());
        }
        assertTrue(c.pairOffsets().contains(src.indexOf('{') + "-" + src.lastIndexOf('}')), "class braces: " + c.pairOffsets());
        assertTrue(c.pairOffsets().contains(src.indexOf("f(") + 1 + "-" + (src.indexOf("f(") + 2)), "method parens: " + c.pairOffsets());
        assertTrue(c.pairOffsets().contains(src.indexOf("{ for") + "-" + src.lastIndexOf("} }")), "method braces: " + c.pairOffsets());
        assertEquals(1, c.hintsOfType("for").size(), "for hints");
        assertEquals(1, c.hintsOfType("break-for").size(), "break-for hints");
        final Hint forHint = c.hintsOfType("for").get(0);
        assertSame(forHint, c.hintClosingAt(forHint.getHintPositionRaw().getOffset() + 1));
    }
}
