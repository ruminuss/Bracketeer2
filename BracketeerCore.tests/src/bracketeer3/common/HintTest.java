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
package bracketeer3.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

public class HintTest {

    @Test
    void collapsesNewlineAndSurroundingSpaces() {
        assertEquals("a b", new Hint("type", 0, 1, "a\n   b").getTxt());
    }

    @Test
    void keepsPipeCharacters() {
        assertEquals("if (a || b)", new Hint("t", 0, 1, "if (a || b)").getTxt());
    }

    @Test
    void equalHintsHaveEqualHashCodes() {
        final Hint a = new Hint("t", 0, 1, "x\n y");
        final Hint b = new Hint("t", 0, 1, "x y");
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
    }
}
