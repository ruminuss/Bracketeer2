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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import bracketeer3.cdt.testutil.CdtErrorLogGuard;
import bracketeer3.cdt.testutil.CppSources;
import bracketeer3.cdt.testutil.RecordingContainer;
import bracketeer3.common.Hint;

/**
 * CDT-7: nodes and directives of included files are in the AST when no index skips the file, with offsets of
 * that file; they get no hints. The main sources end in a long comment so that the included files' offsets fit
 * the document and only the file check can keep them out.
 */
public class OtherFileNodesTest {
    private static final String PADDING = "// " + "x".repeat(120) + "\n"; //$NON-NLS-1$ //$NON-NLS-2$

    private static List<String> types(final RecordingContainer out) {
        return out.hints().stream().map(Hint::getType).toList();
    }

    @Test
    void headerNodesAndDirectivesAreSkipped() {
        final String header = "inline int h() { for(;;) { break; } return 0; }\n#if 1\n#endif\n"; //$NON-NLS-1$
        final String src = "#include \"h.h\"\nint f() { return h(); }\n" + PADDING; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final RecordingContainer out = CppSources.processWithIncludes(src, Map.of("h.h", header)); //$NON-NLS-1$

            assertEquals(1, out.hints().size(), () -> "only f's hint: " + types(out)); //$NON-NLS-1$
            assertTrue(out.hintsOfType("function").get(0).getTxt().startsWith("f("), () -> "f's hint: " + types(out)); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed()); //$NON-NLS-1$
        }
    }

    @Test
    void includedBodyNodesAndDirectivesAreSkipped() {
        final String body = "for(;;) { break; }\n#if 1\n#endif\n"; //$NON-NLS-1$
        final String src = "int f() {\n#include \"body.inc\"\n}\n" + PADDING; //$NON-NLS-1$
        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final RecordingContainer out = CppSources.processWithIncludes(src, Map.of("body.inc", body)); //$NON-NLS-1$

            assertEquals(1, out.hints().size(), () -> "only f's hint: " + types(out)); //$NON-NLS-1$
            assertEquals(1, out.hintsOfType("function").size(), () -> "function hints: " + types(out)); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals(src.indexOf('}'), out.hintsOfType("function").get(0).getHintPositionRaw().getOffset(), "f's hint at its '}'"); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals(0, guard.errors(), () -> "logged: " + guard.notAllowed()); //$NON-NLS-1$
        }
    }
}
