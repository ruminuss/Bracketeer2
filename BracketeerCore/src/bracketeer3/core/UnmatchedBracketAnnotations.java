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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.Position;
import org.eclipse.jface.text.source.Annotation;
import org.eclipse.jface.text.source.IAnnotationModel;
import org.eclipse.jface.text.source.IAnnotationModelExtension;
import org.eclipse.ui.texteditor.SimpleMarkerAnnotation;

import bracketeer3.Activator;

/**
 * Shows the unmatched brackets of one editor in its annotation model (rulers).
 * <p>
 * Moved out of {@link BracketsHighlighter} unchanged: every update creates a marker per unmatched bracket and never
 * deletes the old markers, and {@link #dispose()} leaves the annotations in the model (REVIEW.md Core-9).
 */
public class UnmatchedBracketAnnotations {
    static final String MARKER_TYPE = "bracketeer3.unmatchedBracket.marker"; //$NON-NLS-1$
    static final String ANNOTATION_TYPE = "bracketeer3.unmatchedBracket.annotation"; //$NON-NLS-1$

    private final IResource _resource;
    private final IAnnotationModel _annotationModel;
    private final IDocument _doc;
    private Map<Annotation, Position> _annotationMap;

    public UnmatchedBracketAnnotations(final IResource resource, final IAnnotationModel model, final IDocument doc) {
        _resource = resource;
        _annotationModel = model;
        _doc = doc;
        _annotationMap = new HashMap<>();
    }

    /** Replaces the shown annotations with one per given position (an unmatched bracket). */
    public void update(final List<Position> unmatched) {
        final Map<Annotation, Position> newMap = new HashMap<>();
        if (_resource != null) {
            for (final Position pos : unmatched) {
                try {
                    final IMarker marker = _resource.createMarker(MARKER_TYPE);

                    final SimpleMarkerAnnotation ma = new SimpleMarkerAnnotation(ANNOTATION_TYPE, marker);

                    final Position newPos = new Position(pos.getOffset());
                    newMap.put(ma, newPos);
                } catch (final CoreException e) {
                    Activator.log(e);
                }
            }
        }

        final Set<Annotation> oldKeySet = _annotationMap.keySet();
        if (!oldKeySet.isEmpty() || !newMap.isEmpty()) {
            _annotationModel.connect(_doc);

            if (_annotationModel instanceof IAnnotationModelExtension) {
                ((IAnnotationModelExtension) _annotationModel).replaceAnnotations(oldKeySet.toArray(new Annotation[oldKeySet.size()]), newMap);
            } else {
                for (final Annotation annotation : oldKeySet) {
                    _annotationModel.removeAnnotation(annotation);
                }
                for (final Entry<Annotation, Position> mapEntry : newMap.entrySet()) {
                    _annotationModel.addAnnotation(mapEntry.getKey(), mapEntry.getValue());
                }
            }

            _annotationMap = newMap;
            _annotationModel.disconnect(_doc);
        }
    }

    /** Does nothing yet: the old behaviour leaves the annotations in the model (Core-9). */
    public void dispose() {
        // intentionally empty: the old behaviour (Core-9)
    }
}
