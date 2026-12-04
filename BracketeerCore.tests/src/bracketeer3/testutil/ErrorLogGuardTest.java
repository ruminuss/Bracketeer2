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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import bracketeer3.Activator;

public class ErrorLogGuardTest {

    @Test
    void countsLoggedExceptionsWhichAreWarnings() {
        try (ErrorLogGuard guard = new ErrorLogGuard()) {
            Activator.log(new RuntimeException("boom")); //$NON-NLS-1$
            Activator.log("an error"); //$NON-NLS-1$
            Activator.trace("just info"); //$NON-NLS-1$

            assertEquals(2, guard.errors());
        }
    }

    @Test
    void allowedMessagesAreNotCounted() {
        try (ErrorLogGuard guard = new ErrorLogGuard()) {
            guard.allow("expected"); //$NON-NLS-1$
            Activator.log("this is expected here"); //$NON-NLS-1$
            Activator.log("surprise"); //$NON-NLS-1$

            assertEquals(1, guard.errors());
            assertEquals(2, guard.total());
            assertEquals(List.of("surprise"), guard.notAllowed()); //$NON-NLS-1$
        }
    }
}
