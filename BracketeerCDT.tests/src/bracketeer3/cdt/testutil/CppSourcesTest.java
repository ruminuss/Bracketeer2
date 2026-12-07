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
package bracketeer3.cdt.testutil;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.cdt.ui.text.ICPartitions;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.TextUtilities;
import org.junit.jupiter.api.Test;

public class CppSourcesTest {
    @Test
    void documentHasCPartitions() throws BadLocationException {
        final String src = "int f() { const char* s = \"(\"; }"; //$NON-NLS-1$
        final IDocument doc = CppSources.document(src);
        final int offset = src.indexOf("\"(\"") + 1; //$NON-NLS-1$
        assertEquals(ICPartitions.C_STRING, TextUtilities.getContentType(doc, ICPartitions.C_PARTITIONING, offset, false));
    }

    @Test
    void processFindsPairsAndHints() {
        final String src = "int f() { for (;;) { break; } }"; //$NON-NLS-1$
        final RecordingContainer out = CppSources.process(src);
        // function ( ) = 5-6, function { } = 8-30, for ( ) = 14-17, for { } = 19-28
        for (final String pair : new String[] { "5-6", "8-30", "14-17", "19-28" }) { //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
            assertTrue(out.pairOffsets().contains(pair), pair + " in " + out.pairOffsets()); //$NON-NLS-1$
        }
        assertEquals(1, out.hintsOfType("for").size()); //$NON-NLS-1$
        assertEquals(1, out.hintsOfType("break-for").size()); //$NON-NLS-1$
    }
}
