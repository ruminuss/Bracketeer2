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

import java.util.concurrent.atomic.AtomicLong;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.text.DocumentEvent;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentListener;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.widgets.Display;

import bracketeer3.Activator;
import bracketeer3.extensionpoint.BracketeerProcessor;

/**
 * Processes one document in an Eclipse {@link Job}. Every document change bumps the generation, cancels the job and
 * schedules it again after {@link #DELAY_MS}, so a burst of edits is processed once. The run collects into a
 * {@link ProcessingResult}; the result is applied to the container on the UI thread, and only if no change happened
 * since the run started.
 * <p>
 * Outcomes of a run: completed (applied), cancelled by a change (dropped, the change already scheduled a new run),
 * cancelled without a change (retried once for that generation), failed (exception or the second such cancel: logged
 * once per failure streak, the highlights are cleared, no new run until the next change).
 */
final class JobDocumentProcessing implements IDocumentProcessing, IDocumentListener {
    /** Delay after the last change before processing. */
    static final long DELAY_MS = 250;

    private final IDocument _doc;
    private final BracketeerProcessor _processor;
    private final Display _display;
    private final BracketeerProcessingContainer _container;
    private final Job _job;

    private final AtomicLong _generation = new AtomicLong();
    private volatile boolean _disposed;
    /** UI thread only. */
    private boolean _started;

    // Written by the job only; the job never runs twice at the same time.
    private volatile long _retriedGeneration = -1;
    private volatile boolean _failureLogged;

    JobDocumentProcessing(final IDocument doc, final BracketeerProcessor processor, final Display display) {
        _doc = doc;
        _processor = processor;
        _display = display;
        _container = new BracketeerProcessingContainer(doc);
        _job = new Job("Bracketeer3 processing") { //$NON-NLS-1$
            @Override
            protected IStatus run(final IProgressMonitor monitor) {
                if (!monitor.isCanceled()) {
                    runOnce();
                }
                return Status.OK_STATUS;
            }

            @Override
            protected void canceling() {
                // forwards cancel() (change or dispose) to a run in flight
                _processor.requestCancel();
            }

            @Override
            public boolean belongsTo(final Object family) {
                return family == JobDocumentProcessing.this;
            }
        };
        _job.setSystem(true);
        _job.setPriority(Job.SHORT);
        _job.setRule(DocumentRule.of(doc));
    }

    @Override
    public void addListener(final IProcessingContainerListener l) {
        _container.addListener(l);
    }

    @Override
    public void removeListener(final IProcessingContainerListener l) {
        _container.removeListener(l);
    }

    @Override
    public void start() {
        if (_started || _disposed) {
            return;
        }
        _started = true;
        _doc.addDocumentListener(this);
        _job.schedule(0);
    }

    @Override
    public BracketeerProcessingContainer getContainer() {
        return _container;
    }

    @Override
    public void dispose() {
        if (_disposed) {
            return;
        }
        _disposed = true;
        _doc.removeDocumentListener(this);
        // does not wait: a running job is asked to stop (canceling()), finishes on its own and its result is dropped
        _job.cancel();
        _container.dispose();
    }

    @Override
    public void documentAboutToBeChanged(final DocumentEvent event) {
        // the processor cancels itself on this event
    }

    @Override
    public void documentChanged(final DocumentEvent event) {
        if (_disposed) {
            return;
        }
        ProcessingTimer.mark("T0", _doc); //$NON-NLS-1$
        _generation.incrementAndGet();
        _job.cancel();
        _job.schedule(DELAY_MS);
    }

    /** The job body. */
    private void runOnce() {
        if (_disposed) {
            return;
        }
        final long g = _generation.get();
        final ProcessingResult result = new ProcessingResult(g);
        boolean completed = false;
        Exception failure = null;
        ProcessingTimer.mark("T1", _doc); //$NON-NLS-1$
        try {
            completed = _processor.process(result);
        } catch (final Exception e) {
            failure = e;
        }
        ProcessingTimer.mark("T2", _doc); //$NON-NLS-1$
        if (_disposed) {
            return;
        }
        if (failure != null && _generation.get() != g) {
            return; // overtaken by a change (it may have read a half-edited document); the next run decides
        }

        if (failure == null && completed) {
            _failureLogged = false;
            result.freeze();
            post(result);
            return;
        }
        if (failure == null) {
            if (_generation.get() != g) {
                return; // overtaken by a change, which already scheduled a new run
            }
            if (_retriedGeneration != g) {
                _retriedGeneration = g;
                _job.schedule(DELAY_MS);
                return;
            }
        }
        fail(g, failure);
    }

    private void fail(final long g, final Exception failure) {
        if (!_failureLogged) {
            _failureLogged = true;
            if (failure != null) {
                Activator.log(failure);
            } else {
                Activator.log(Messages.JobDocumentProcessing_CancelledWithoutChange + _processor.getClass().getName());
            }
        }
        post(ProcessingResult.empty(g));
    }

    private void post(final ProcessingResult result) {
        final Display display = _display;
        if (display == null || display.isDisposed()) {
            return;
        }
        try {
            display.asyncExec(() -> applyIfCurrent(result));
        } catch (final SWTException e) {
            // the display was disposed in between: nothing to show the result on
        }
    }

    /** UI thread. */
    private void applyIfCurrent(final ProcessingResult result) {
        if (_disposed || result.generation() != _generation.get()) {
            return;
        }
        final long uStart = System.nanoTime();
        try {
            _container.apply(result);
        } catch (final RuntimeException e) {
            Activator.log(e);
        }
        final long uNanos = System.nanoTime() - uStart;
        ProcessingTimer.mark("T3", _doc); //$NON-NLS-1$
        ProcessingTimer.mark("U", _doc, uNanos); //$NON-NLS-1$
    }
}
