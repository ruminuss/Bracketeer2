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
package bracketeer3.testutil;

import java.util.function.BooleanSupplier;

import org.eclipse.swt.widgets.Display;

public final class UiWait {
    private UiWait() {
    }

    /** Pumps the UI event loop until cond is true or the timeout expires. */
    public static boolean waitUntil(final Display d, final BooleanSupplier cond, final long timeoutMs) {
        final long end = System.currentTimeMillis() + timeoutMs;
        while (true) {
            if (cond.getAsBoolean()) {
                return true;
            }
            if (System.currentTimeMillis() >= end) {
                return false;
            }
            if (!d.readAndDispatch()) {
                sleep(10);
            }
        }
    }

    /** Pumps the UI event loop for the given time. */
    public static void pump(final Display d, final long ms) {
        final long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (!d.readAndDispatch()) {
                sleep(10);
            }
        }
    }

    private static void sleep(final long ms) {
        try {
            Thread.sleep(ms);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
