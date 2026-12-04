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

import bracketeer3.Activator;

/**
 * Shows the unmatched brackets of one editor in its annotation model (rulers). UI thread only.
 * <p>
 * Plain {@link Annotation}s of type {@link #ANNOTATION_TYPE}; no resource markers (REVIEW.md Core-9). The rulers and
 * the Annotations preference entry come from the {@code markerAnnotationSpecification} of that type.
 */
public class UnmatchedBracketAnnotations {
    /** Marker type that older versions created for every unmatched bracket; only deleted now. */
    static final String MARKER_TYPE = "bracketeer3.unmatchedBracket.marker"; //$NON-NLS-1$
    static final String ANNOTATION_TYPE = "bracketeer3.unmatchedBracket.annotation"; //$NON-NLS-1$

    private final IAnnotationModel _annotationModel;
    private final IDocument _doc;
    private Map<Annotation, Position> _annotationMap;

    /**
     * @param model
     *            the editor's annotation model; null shows nothing
     */
    public UnmatchedBracketAnnotations(final IAnnotationModel model, final IDocument doc) {
        _annotationModel = model;
        _doc = doc;
        _annotationMap = new HashMap<>();
    }

    /**
     * Deletes the markers older versions left on the resource. Never throws: a failure is logged.
     *
     * @param resource
     *            may be null (nothing to do)
     */
    public static void deleteLegacyMarkers(final IResource resource) {
        if (resource == null) {
            return;
        }
        try {
            final IMarker[] old = resource.findMarkers(MARKER_TYPE, false, IResource.DEPTH_ZERO);
            if (old.length > 0) {
                resource.deleteMarkers(MARKER_TYPE, false, IResource.DEPTH_ZERO);
            }
        } catch (final CoreException | RuntimeException e) {
            Activator.log(e);
        }
    }

    /** Replaces the shown annotations with one per given position (an unmatched bracket). */
    public void update(final List<Position> unmatched) {
        if (_annotationModel == null) {
            return;
        }
        final Map<Annotation, Position> newMap = new HashMap<>();
        for (final Position pos : unmatched) {
            newMap.put(new Annotation(ANNOTATION_TYPE, false, null), new Position(pos.getOffset()));
        }
        replace(newMap);
    }

    /** Removes every annotation this object added. */
    public void dispose() {
        if (_annotationModel == null) {
            return;
        }
        replace(new HashMap<>());
    }

    private void replace(final Map<Annotation, Position> newMap) {
        final Set<Annotation> oldKeySet = _annotationMap.keySet();
        if (oldKeySet.isEmpty() && newMap.isEmpty()) {
            return;
        }
        _annotationModel.connect(_doc);
        try {
            if (_annotationModel instanceof final IAnnotationModelExtension extension) {
                extension.replaceAnnotations(oldKeySet.toArray(new Annotation[oldKeySet.size()]), newMap);
            } else {
                for (final Annotation annotation : oldKeySet) {
                    _annotationModel.removeAnnotation(annotation);
                }
                for (final Entry<Annotation, Position> mapEntry : newMap.entrySet()) {
                    _annotationModel.addAnnotation(mapEntry.getKey(), mapEntry.getValue());
                }
            }
            _annotationMap = newMap;
        } finally {
            _annotationModel.disconnect(_doc);
        }
    }
}
