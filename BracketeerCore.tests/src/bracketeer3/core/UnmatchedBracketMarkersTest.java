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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.Position;
import org.eclipse.jface.text.source.Annotation;
import org.eclipse.jface.text.source.AnnotationModel;
import org.eclipse.jface.text.source.IAnnotationModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import bracketeer3.testutil.ErrorLogGuard;

/** Test 8b (Core-9): annotations and markers of unmatched brackets. */
public class UnmatchedBracketMarkersTest {
    private static final String TEXT = "(a"; //$NON-NLS-1$

    private ErrorLogGuard _guard;
    private IProject _project;
    private IFile _file;
    private Document _doc;
    private IAnnotationModel _model;
    private UnmatchedBracketAnnotations _annotations;

    @BeforeEach
    void setUp() throws CoreException {
        _guard = new ErrorLogGuard();
        _project = ResourcesPlugin.getWorkspace().getRoot().getProject("bracketeer3-markers-" + System.nanoTime()); //$NON-NLS-1$
        _project.create(null);
        _project.open(null);
        _file = _project.getFile("t.txt"); //$NON-NLS-1$
        _file.create(new ByteArrayInputStream(TEXT.getBytes(StandardCharsets.UTF_8)), true, null);
        _doc = new Document(TEXT);
        _model = new AnnotationModel();
        _annotations = new UnmatchedBracketAnnotations(_model, _doc);
    }

    @AfterEach
    void tearDown() throws CoreException {
        try {
            _annotations.dispose();
            _project.delete(true, true, null);
            assertEquals(0, _guard.errors(), () -> "logged problems: " + _guard.notAllowed()); //$NON-NLS-1$
        } finally {
            _guard.close();
        }
    }

    private int annotationCount() {
        int n = 0;
        for (final Iterator<Annotation> it = _model.getAnnotationIterator(); it.hasNext();) {
            if (UnmatchedBracketAnnotations.ANNOTATION_TYPE.equals(it.next().getType())) {
                n++;
            }
        }
        return n;
    }

    private int markerCount() throws CoreException {
        return _file.findMarkers(UnmatchedBracketAnnotations.MARKER_TYPE, false, IResource.DEPTH_ZERO).length;
    }

    @Test
    void annotationCountEqualsUnmatchedAfterFiftyUpdates() throws CoreException {
        for (int i = 0; i < 50; i++) {
            _annotations.update(List.of(new Position(0, 1)));
        }

        assertEquals(1, annotationCount(), "annotations"); //$NON-NLS-1$
        assertEquals(0, markerCount(), "markers"); //$NON-NLS-1$
    }

    @Test
    void disposeRemovesAnnotations() {
        _annotations.update(List.of(new Position(0, 1)));
        assertEquals(1, annotationCount(), "before dispose"); //$NON-NLS-1$

        _annotations.dispose();

        assertEquals(0, annotationCount(), "after dispose"); //$NON-NLS-1$
    }

    @Test
    void nullAnnotationModelIsIgnored() {
        final UnmatchedBracketAnnotations noModel = new UnmatchedBracketAnnotations(null, _doc);

        assertDoesNotThrow(() -> noModel.update(List.of(new Position(0, 1))));
        assertDoesNotThrow(noModel::dispose);
    }

    @Test
    void deleteLegacyMarkersRemovesOldMarkers() throws CoreException {
        _file.createMarker(UnmatchedBracketAnnotations.MARKER_TYPE);
        _file.createMarker(UnmatchedBracketAnnotations.MARKER_TYPE);
        assertEquals(2, markerCount(), "before"); //$NON-NLS-1$

        UnmatchedBracketAnnotations.deleteLegacyMarkers(_file);

        assertEquals(0, markerCount(), "after"); //$NON-NLS-1$
        assertDoesNotThrow(() -> UnmatchedBracketAnnotations.deleteLegacyMarkers(null));
    }
}
