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

import java.util.Arrays;

import org.eclipse.cdt.core.dom.ast.IASTTranslationUnit;
import org.eclipse.jface.text.IDocument;
import org.junit.jupiter.api.Test;

import bracketeer3.cdt.testutil.CdtErrorLogGuard;
import bracketeer3.cdt.testutil.CppSources;
import bracketeer3.cdt.testutil.LargeCppSource;
import bracketeer3.cdt.testutil.RecordingContainer;
import bracketeer3.extensionpoint.BracketeerProcessor;

/** Measures the processor's own work (bracket scan plus visit) on a ~9,500 line source; prints BENCHMARK lines. */
public class CdtProcessingBenchmarkTest {
    private static final int WARMUPS = 3;
    private static final int RUNS = 30;
    private static final long LIMIT_MS = 10000;

    @Test
    void measureProcessing() {
        final String src = LargeCppSource.generate(500);
        final IDocument doc = CppSources.document(src);
        final IASTTranslationUnit ast = CppSources.parse(src);

        try (CdtErrorLogGuard guard = new CdtErrorLogGuard()) {
            final RecordingContainer fullOut = new RecordingContainer();
            ProcessorTestAccess.create(doc, () -> ast).process(fullOut);
            assertFalse(fullOut.pairs().isEmpty(), "full run produced no pairs"); //$NON-NLS-1$
            assertFalse(fullOut.hints().isEmpty(), "full run produced no hints"); //$NON-NLS-1$
            final RecordingContainer bracketsOut = new RecordingContainer();
            ProcessorTestAccess.create(doc, () -> null).process(bracketsOut);
            assertFalse(bracketsOut.pairs().isEmpty(), "brackets run produced no pairs"); //$NON-NLS-1$

            final long full = median(ProcessorTestAccess.create(doc, () -> ast));
            final long brackets = median(ProcessorTestAccess.create(doc, () -> null));
            System.out.println("BENCHMARK cdt full median=" + full); //$NON-NLS-1$
            System.out.println("BENCHMARK cdt brackets median=" + brackets); //$NON-NLS-1$
            assertTrue(full < LIMIT_MS, "full " + full + "ms"); //$NON-NLS-1$ //$NON-NLS-2$
            assertTrue(brackets < LIMIT_MS, "brackets " + brackets + "ms"); //$NON-NLS-1$ //$NON-NLS-2$
            assertEquals(0, guard.errors(), () -> "error log: " + guard.notAllowed()); //$NON-NLS-1$
        }
    }

    private static long median(final BracketeerProcessor processor) {
        for (int i = 0; i < WARMUPS; i++) {
            processor.process(new RecordingContainer());
        }
        final long[] times = new long[RUNS];
        for (int i = 0; i < RUNS; i++) {
            final RecordingContainer c = new RecordingContainer();
            final long t0 = System.nanoTime();
            processor.process(c);
            times[i] = (System.nanoTime() - t0) / 1_000_000;
        }
        Arrays.sort(times);
        return (times[RUNS / 2 - 1] + times[RUNS / 2]) / 2;
    }
}
