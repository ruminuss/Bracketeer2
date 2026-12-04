/*******************************************************************************
 * Copyright (c) Gil Barash - chookapp@yahoo.com
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * http://www.eclipse.org/legal/epl-v10.html
 *
 * Contributors:
 *    Gil Barash - initial API and implementation
 *******************************************************************************/
package bracketeer3.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.BadPositionCategoryException;
import org.eclipse.jface.text.DefaultPositionUpdater;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IPositionUpdater;
import org.eclipse.jface.text.Position;
import org.eclipse.ui.services.IDisposable;

import bracketeer3.Activator;
import bracketeer3.common.BracketsPair;
import bracketeer3.common.Hint;
import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.common.SingleBracket;

/**
 * The brackets, pairs and hints of one document, as last applied from a {@link ProcessingResult}. UI thread only: the
 * processing fills a {@link ProcessingResult} in the background and {@link #apply(ProcessingResult)} copies it in on the
 * UI thread, where the highlighter also reads it, so it takes no locks.
 */
public class BracketeerProcessingContainer implements IDisposable, IBracketeerProcessingContainer {
    private class ObjectContainer<T> {
        private final T _object;
        private boolean _toDelete;

        public ObjectContainer(final T obj) {
            _object = obj;
        }

        public T getObject() {
            return _object;
        }

        public boolean isToDelete() {
            return _toDelete;
        }

        public void setToDelete(final boolean toDelete) {
            _toDelete = toDelete;
        }

        @Override
        public boolean equals(final Object other) {
            if (other == null) {
                return false;
            }

            if (other instanceof ObjectContainer<?>) {
                return _object.equals(((ObjectContainer<?>) other)._object);
            }

            return _object.equals(other);
        }

        @Override
        public int hashCode() {
            return _object.hashCode();
        }
    }

    /*
     * The value of an item as a hash key: equal keys exactly when the items are equal(). The items' own hashCode() is
     * no use as a key: jface Position.hashCode() keeps only the low 8 bits of the offset (so the 10,000 brackets of a
     * large file share 256 hash values) and changes when a position is deleted.
     */
    private record BracketKey(int offset, int length, boolean opening) {
        static BracketKey of(final SingleBracket bracket) {
            final Position p = bracket.getPositionRaw();
            return new BracketKey(p.offset, p.length, bracket.isOpening());
        }
    }

    private record PairKey(BracketKey opening, BracketKey closing) {
        static PairKey of(final BracketsPair pair) {
            final List<SingleBracket> brackets = pair.getBrackets();
            return new PairKey(BracketKey.of(brackets.get(0)), BracketKey.of(brackets.get(1)));
        }
    }

    private record HintKey(String txt, String type, int originOffset, int originLength, int hintOffset, int hintLength) {
        static HintKey of(final Hint hint) {
            final Position o = hint.getOriginPositionRaw();
            final Position h = hint.getHintPositionRaw();
            return new HintKey(hint.getTxt(), hint.getType(), o.offset, o.length, h.offset, h.length);
        }
    }

    /**
     * The items by value, for matching the items of a result with the existing ones in constant time. Built from the
     * lists, so only valid while no edit moves a position: within one {@link #apply} (UI thread, which also does the
     * edits) or one {@link #add} call.
     */
    private final class Index {
        final Map<PairKey, ObjectContainer<BracketsPair>> pairs = new HashMap<>();
        final Map<BracketKey, ObjectContainer<SingleBracket>> singles = new HashMap<>();
        final Map<HintKey, ObjectContainer<Hint>> hints = new HashMap<>();

        Index() {
            // the first of equal items wins, as with the linear search this replaces
            for (final ObjectContainer<BracketsPair> c : _bracketsPairList) {
                pairs.putIfAbsent(PairKey.of(c.getObject()), c);
            }
            for (final ObjectContainer<SingleBracket> c : _singleBrackets) {
                singles.putIfAbsent(BracketKey.of(c.getObject()), c);
            }
            for (final ObjectContainer<Hint> c : _hints) {
                hints.putIfAbsent(HintKey.of(c.getObject()), c);
            }
        }
    }

    private final IDocument _doc;

    private final List<ObjectContainer<SingleBracket>> _singleBrackets;
    private final List<ObjectContainer<BracketsPair>> _bracketsPairList;
    private final List<ObjectContainer<Hint>> _hints;

    private final String _positionCategory;
    private final IPositionUpdater _positionUpdater;
    private final List<IProcessingContainerListener> _listeners;

    private boolean _bracketsPairsTouched;
    private boolean _singleBracketsTouched;
    private boolean _hintsTouched;

    public BracketeerProcessingContainer(final IDocument doc) {
        _singleBrackets = new ArrayList<>();
        _bracketsPairList = new ArrayList<>();
        _hints = new ArrayList<>();

        _doc = doc;

        // one category per container: two containers of one document must not move each other's positions
        _positionCategory = "bracketeer3.position@" + System.identityHashCode(this); //$NON-NLS-1$

        _doc.addPositionCategory(_positionCategory);
        _positionUpdater = new DefaultPositionUpdater(_positionCategory);
        _doc.addPositionUpdater(_positionUpdater);

        _listeners = new CopyOnWriteArrayList<>();
    }

    @Override
    public void dispose() {
        _doc.removePositionUpdater(_positionUpdater);
        try {
            _doc.removePositionCategory(_positionCategory);
        } catch (final BadPositionCategoryException e) {
            Activator.log(e);
        }
    }

    public void addListener(final IProcessingContainerListener listener) {
        _listeners.add(listener);
    }

    public void removeListener(final IProcessingContainerListener listener) {
        if (!_listeners.remove(listener)) {
            Activator.log(Messages.BracketeerProcessingContainer_listsnerNotFound);
        }
    }

    @Override
    public BracketsPair getMatchingPair(final int openOffset, final int closeOffset) {

        for (final ObjectContainer<BracketsPair> objCont : _bracketsPairList) {
            if (objCont.isToDelete()) {
                continue;
            }

            final BracketsPair pair = objCont.getObject();
            final Position openPos = pair.getOpeningBracket().getPosition();
            if (openPos != null && openPos.getOffset() == openOffset) {
                final Position closePos = pair.getClosingBracket().getPosition();
                if (closePos != null && closePos.getOffset() == closeOffset) {
                    return pair;
                }

                Activator.log(String.format("[%1$d,%2$d] paritally found - %3$s", //$NON-NLS-1$
                        openOffset, closeOffset, pair.toString()));
                return null;
            }
        }

        return null;
    }

    public List<BracketsPair> getPairsSurrounding(final int offset) {
        final List<BracketsPair> retVal = new LinkedList<>();

        for (final ObjectContainer<BracketsPair> objCont : _bracketsPairList) {
            if (objCont.isToDelete()) {
                continue;
            }
            final BracketsPair pair = objCont.getObject();

            final Position opBrPos = pair.getOpeningBracket().getPosition();
            final Position clBrPos = pair.getClosingBracket().getPosition();
            if (opBrPos == null || clBrPos == null) {
                continue;
            }

            if (opBrPos.offset <= offset && clBrPos.offset > offset) {
                if (!retVal.contains(pair)) {
                    retVal.add(pair);
                }
            }
        }
        return retVal;
    }

    public List<BracketsPair> getMatchingPairs(final int startOffset, final int length) {
        final List<BracketsPair> retVal = new LinkedList<>();

        for (final ObjectContainer<BracketsPair> objCont : _bracketsPairList) {
            if (objCont.isToDelete()) {
                continue;
            }
            final BracketsPair pair = objCont.getObject();

            for (final SingleBracket br : pair.getBrackets()) {
                final Position pos = br.getPosition();
                if (pos != null && pos.overlapsWith(startOffset, length) && !retVal.contains(pair)) {
                    retVal.add(pair);
                    break;
                }
            }
        }
        return retVal;
    }

    public List<SingleBracket> getSingleBrackets() {
        final List<SingleBracket> ret = new LinkedList<>();
        for (final ObjectContainer<SingleBracket> objCont : _singleBrackets) {
            final SingleBracket br = objCont.getObject();

            if (br.getPosition() != null) {
                ret.add(br);
            }
        }
        return ret;
    }

    public Hint getHint(final int startOffset) {
        for (final ObjectContainer<Hint> objCont : _hints) {
            final Hint hint = objCont.getObject();

            final Position pos = hint.getHintPosition();
            if (pos != null && pos.overlapsWith(startOffset, 1)) {
                return hint;
            }
        }
        return null;
    }

    @Override
    public List<Hint> getHints() {
        final List<Hint> ret = new LinkedList<>();
        for (final ObjectContainer<Hint> objCont : _hints) {
            final Hint hint = objCont.getObject();

            if (!hint.hasDeletedPosition()) {
                ret.add(hint);
            }
        }
        return ret;
    }

    public List<BracketsPair> getBracketPairs() {
        final List<BracketsPair> ret = new LinkedList<>();
        for (final ObjectContainer<BracketsPair> objCont : _bracketsPairList) {
            final BracketsPair pair = objCont.getObject();
            if (!pair.hasDeletedPosition()) {
                ret.add(pair);
            }
        }
        return ret;
    }

    private void markAllToBeDeleted() {
        for (final ObjectContainer<BracketsPair> objCont : _bracketsPairList) {
            objCont.setToDelete(true);
        }

        for (final ObjectContainer<SingleBracket> objCont : _singleBrackets) {
            objCont.setToDelete(true);
        }

        for (final ObjectContainer<Hint> objCont : _hints) {
            objCont.setToDelete(true);
        }
    }

    /** Removes the marked items and their positions; linear (removeIf, not one remove per item). */
    private void deleteAllMarked() {
        _bracketsPairsTouched |= _bracketsPairList.removeIf(objCont -> {
            if (!objCont.isToDelete()) {
                return false;
            }
            for (final SingleBracket bracket : objCont.getObject().getBrackets()) {
                delete(bracket.getPositionRaw());
            }
            return true;
        });

        _singleBracketsTouched |= _singleBrackets.removeIf(objCont -> {
            if (!objCont.isToDelete()) {
                return false;
            }
            delete(objCont.getObject().getPositionRaw());
            return true;
        });

        _hintsTouched |= _hints.removeIf(objCont -> {
            if (!objCont.isToDelete()) {
                return false;
            }
            delete(objCont.getObject().getOriginPositionRaw());
            delete(objCont.getObject().getHintPositionRaw());
            return true;
        });
        if (Activator.DEBUG) {
            try {
                Activator.trace("Positions tracked = " + _doc.getPositions(_positionCategory).length); //$NON-NLS-1$
            } catch (final BadPositionCategoryException e) {
                Activator.log(e);
            }
            Activator.trace("Pairs = " + _bracketsPairList.size()); //$NON-NLS-1$
            Activator.trace("Singles = " + _singleBrackets.size()); //$NON-NLS-1$
            Activator.trace("Hints = " + _hints.size()); //$NON-NLS-1$
        }
    }

    private void updateComplete() {
        for (final IProcessingContainerListener listener : _listeners) {
            listener.containerUpdated(_bracketsPairsTouched, _singleBracketsTouched, _hintsTouched);
        }

        _bracketsPairsTouched = false;
        _singleBracketsTouched = false;
        _hintsTouched = false;
    }

    /**
     * Replaces the content with a processing result and notifies the listeners. UI thread only. Items equal to
     * existing ones keep the existing objects, so their positions keep following the edits.
     */
    public void apply(final ProcessingResult result) {
        final Index index = new Index();
        markAllToBeDeleted();
        for (final BracketsPair pair : result.pairs()) {
            try {
                add(pair, index);
            } catch (final BadLocationException e) {
                skipped(e);
            }
        }
        for (final SingleBracket bracket : result.singles()) {
            try {
                add(bracket, index);
            } catch (final BadLocationException e) {
                skipped(e);
            }
        }
        for (final Hint hint : result.hints()) {
            try {
                add(hint, index);
            } catch (final BadLocationException e) {
                skipped(e);
            }
        }
        deleteAllMarked();
        updateComplete();
    }

    private static void skipped(final BadLocationException e) {
        // the result is for the current text, so this does not happen; an item outside the text is just left out
        if (Activator.DEBUG) {
            Activator.trace("item outside the document skipped: " + e.getMessage()); //$NON-NLS-1$
        }
    }

    /** Not used by the plug-in (results go through {@link #apply}); kept for the interface. UI thread only. */
    @Override
    public void add(final BracketsPair pair) throws BadLocationException {
        add(pair, new Index());
        deleteAllMarked();
    }

    /** See {@link #add(BracketsPair)}. */
    @Override
    public void add(final SingleBracket bracket) throws BadLocationException {
        add(bracket, new Index());
        deleteAllMarked();
    }

    /** See {@link #add(BracketsPair)}. */
    @Override
    public void add(final Hint hint) throws BadLocationException {
        add(hint, new Index());
        deleteAllMarked();
    }

    /*
     * An item equal to an existing one keeps the existing one (unmarks it). An existing equal item whose position was
     * deleted by an edit is replaced: it stays marked and goes in deleteAllMarked.
     */

    private void add(final BracketsPair pair, final Index index) throws BadLocationException {
        final PairKey key = PairKey.of(pair);
        final ObjectContainer<BracketsPair> existing = index.pairs.get(key);
        if (existing != null) {
            if (!existing.getObject().hasDeletedPosition()) {
                existing.setToDelete(false);
                return;
            }
            existing.setToDelete(true);
        }
        for (final SingleBracket br : pair.getBrackets()) {
            checkInDocument(br.getPositionRaw());
        }

        _bracketsPairsTouched = true;
        final ObjectContainer<BracketsPair> pairContainer = new ObjectContainer<>(pair);
        _bracketsPairList.add(pairContainer);
        index.pairs.put(key, pairContainer);
        for (final SingleBracket br : pair.getBrackets()) {
            addPosition(br.getPosition());
        }
    }

    private void add(final SingleBracket bracket, final Index index) throws BadLocationException {
        final BracketKey key = BracketKey.of(bracket);
        final ObjectContainer<SingleBracket> existing = index.singles.get(key);
        if (existing != null) {
            if (existing.getObject().getPosition() != null) {
                existing.setToDelete(false);
                return;
            }
            existing.setToDelete(true);
        }
        checkInDocument(bracket.getPositionRaw());

        _singleBracketsTouched = true;
        final ObjectContainer<SingleBracket> bracketContainer = new ObjectContainer<>(bracket);
        _singleBrackets.add(bracketContainer);
        index.singles.put(key, bracketContainer);
        addPosition(bracket.getPosition());
    }

    private void add(final Hint hint, final Index index) throws BadLocationException {
        final HintKey key = HintKey.of(hint);
        final ObjectContainer<Hint> existing = index.hints.get(key);
        if (existing != null) {
            if (!existing.getObject().hasDeletedPosition()) {
                existing.setToDelete(false);
                return;
            }
            existing.setToDelete(true);
        }
        checkInDocument(hint.getHintPositionRaw());
        checkInDocument(hint.getOriginPositionRaw());

        _hintsTouched = true;
        final ObjectContainer<Hint> hintContainer = new ObjectContainer<>(hint);
        _hints.add(hintContainer);
        index.hints.put(key, hintContainer);
        addPosition(hint.getHintPositionRaw());
        addPosition(hint.getOriginPositionRaw());
    }

    /** Fails before anything is added, so an item outside the text is left out whole (not with half its positions). */
    private void checkInDocument(final Position p) throws BadLocationException {
        if (p.offset < 0 || p.length < 0 || p.offset + p.length > _doc.getLength()) {
            throw new BadLocationException(p.toString());
        }
    }

    private void addPosition(final Position position) throws BadLocationException {
        try {
            if (position != null) {
                _doc.addPosition(_positionCategory, position);
            }
        } catch (final BadPositionCategoryException e) {
            Activator.log(e);
        }
    }

    private void delete(final Position position) {
        if (position.isDeleted) {
            // the position updater deleted it and already took it out of the document; looking for it would scan
            // every position of the category
            return;
        }
        try {
            _doc.removePosition(_positionCategory, position);
        } catch (final BadPositionCategoryException e) {
            Activator.log(e);
        }
    }

    /*
     * private static <T> List<T> mapObjListToObjList(Collection<ObjectContainer<T>> vals) { List<T>
     * retVal = new LinkedList<T>(); for (ObjectContainer<T> mapObj : vals) { if(
     * !retVal.contains(mapObj.getObject()) && !mapObj.isToDelete() ) retVal.add(mapObj.getObject()); }
     * return retVal; }
     */

}
