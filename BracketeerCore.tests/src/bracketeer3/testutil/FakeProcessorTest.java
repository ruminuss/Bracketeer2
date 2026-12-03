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

import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.text.Document;
import org.junit.jupiter.api.Test;

import bracketeer3.common.BracketsPair;
import bracketeer3.common.Hint;
import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.common.SingleBracket;

public class FakeProcessorTest {

    static class ListContainer implements IBracketeerProcessingContainer {
        final List<BracketsPair> pairs = new ArrayList<>();
        final List<SingleBracket> singles = new ArrayList<>();
        final List<Hint> hints = new ArrayList<>();

        @Override
        public void add(final BracketsPair pair) {
            pairs.add(pair);
        }

        @Override
        public void add(final SingleBracket bracket) {
            singles.add(bracket);
        }

        @Override
        public void add(final Hint hint) {
            hints.add(hint);
        }

        @Override
        public BracketsPair getMatchingPair(final int openOffset, final int closeOffset) {
            for (final BracketsPair p : pairs) {
                if (p.getOpeningBracket().getPosition().getOffset() == openOffset
                        && p.getClosingBracket().getPosition().getOffset() == closeOffset) {
                    return p;
                }
            }
            return null;
        }

        @Override
        public List<Hint> getHints() {
            return hints;
        }
    }

    @Test
    void normalModePairsBracketsWithStack() {
        final Document doc = new Document("a(b)c)");
        final FakeProcessor processor = new FakeProcessor(doc, FakeProcessor.Mode.NORMAL);
        final ListContainer container = new ListContainer();

        processor.processDocument(doc, container);

        assertEquals(1, container.pairs.size());
        assertEquals(1, container.pairs.get(0).getOpeningBracket().getPosition().getOffset());
        assertEquals(3, container.pairs.get(0).getClosingBracket().getPosition().getOffset());
        assertEquals(1, container.singles.size());
        assertEquals(5, container.singles.get(0).getPosition().getOffset());
        assertEquals(1, processor.runs.get());
    }
}
