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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jface.text.IDocument;
import org.junit.jupiter.api.Test;

import bracketeer3.extensionpoint.BracketeerProcessor;
import bracketeer3.jdt.testutil.JavaSources;
import bracketeer3.jdt.testutil.JdtErrorLogGuard;
import bracketeer3.jdt.testutil.LargeJavaSource;
import bracketeer3.jdt.testutil.RecordingContainer;

/** Measures the processor's own work (bracket scan plus visit) on a ~9,500 line source; prints BENCHMARK lines. */
public class JdtProcessingBenchmarkTest {
    private static final int WARMUPS = 3;
    private static final int RUNS = 30;
    private static final long LIMIT_MS = 5000;

    @Test
    void measureProcessing() {
        final String src = LargeJavaSource.generate(500);
        final IDocument doc = JavaSources.document(src);
        final CompilationUnit cu = JavaSources.parse(src, true);

        try (JdtErrorLogGuard guard = new JdtErrorLogGuard()) {
            final RecordingContainer fullOut = new RecordingContainer();
            ProcessorTestAccess.create(doc, (d, m) -> cu).process(fullOut);
            assertFalse(fullOut.pairs().isEmpty(), "full run produced no pairs");
            assertFalse(fullOut.hints().isEmpty(), "full run produced no hints");
            final RecordingContainer bracketsOut = new RecordingContainer();
            ProcessorTestAccess.create(doc, (d, m) -> null).process(bracketsOut);
            assertFalse(bracketsOut.pairs().isEmpty(), "brackets run produced no pairs");

            final long full = median(ProcessorTestAccess.create(doc, (d, m) -> cu));
            final long brackets = median(ProcessorTestAccess.create(doc, (d, m) -> null));
            System.out.println("BENCHMARK jdt full median=" + full);
            System.out.println("BENCHMARK jdt brackets median=" + brackets);
            assertTrue(full < LIMIT_MS, "full " + full + "ms");
            assertTrue(brackets < LIMIT_MS, "brackets " + brackets + "ms");
            assertEquals(0, guard.errors(), () -> "error log: " + guard.notAllowed());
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
