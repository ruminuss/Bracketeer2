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
package bracketeer3.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ProcessingTimerTest {
    private static final String PROP = "bracketeer3.timing"; //$NON-NLS-1$

    @AfterEach
    void cleanUp() {
        System.clearProperty(PROP);
        ProcessingTimer.resetForTest();
    }

    @Test
    void disabledWithoutPropertyWritesNothing() throws Exception {
        System.clearProperty(PROP);
        ProcessingTimer.resetForTest();
        assertFalse(ProcessingTimer.enabled());
        ProcessingTimer.mark("T1", new Object()); //$NON-NLS-1$
        ProcessingTimer.flush();
    }

    @Test
    void malformedPathDisablesInsteadOfThrowing() {
        System.setProperty(PROP, "bad\u0000path"); //$NON-NLS-1$
        ProcessingTimer.resetForTest();
        assertFalse(ProcessingTimer.enabled());
    }

    @Test
    void enabledRecordsOneCsvLinePerMark() throws Exception {
        final Path csv = Files.createTempFile("timing", ".csv"); //$NON-NLS-1$ //$NON-NLS-2$
        try {
            Files.delete(csv);
            System.setProperty(PROP, csv.toString());
            ProcessingTimer.resetForTest();
            assertTrue(ProcessingTimer.enabled());

            final Object src = new Object();
            ProcessingTimer.mark("T1", src); //$NON-NLS-1$
            ProcessingTimer.mark("T1", src); //$NON-NLS-1$
            ProcessingTimer.mark("U", src, 1234L); //$NON-NLS-1$
            ProcessingTimer.flush();

            final List<String> lines = Files.readAllLines(csv);
            assertEquals(3, lines.size());
            final String id = Integer.toString(System.identityHashCode(src));
            for (int i = 0; i < 2; i++) {
                final String[] cols = lines.get(i).split(",", -1); //$NON-NLS-1$
                assertEquals(4, cols.length);
                assertEquals("T1", cols[1]); //$NON-NLS-1$
                assertEquals(id, cols[2]);
            }
            assertTrue(lines.get(2).endsWith(",U," + id + ",1234")); //$NON-NLS-1$ //$NON-NLS-2$
        } finally {
            Files.deleteIfExists(csv);
        }
    }
}
