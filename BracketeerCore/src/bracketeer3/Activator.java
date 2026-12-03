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
package bracketeer3;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;

import bracketeer3.core.PartListener;
import bracketeer3.preferences.LegacyPreferencesImporter;
import bracketeer3.preferences.Messages;

/**
 * The activator class controls the plug-in life cycle
 */
public class Activator extends AbstractUIPlugin {

    // The plug-in ID
    public static final String PLUGIN_ID = "bracketeer3.core"; //$NON-NLS-1$

    public static final boolean DEBUG = false;

    // The shared instance
    private static Activator plugin;

    /**
     * The constructor
     */
    public Activator() {
    }

    /*
     * (non-Javadoc)
     *
     * @see org.eclipse.ui.plugin.AbstractUIPlugin#start(org.osgi.framework.BundleContext)
     */
    @Override
    public void start(final BundleContext context) throws Exception {
        super.start(context);
        plugin = this;
        // Preferences work headless, so import before (and outside) the workbench guard.
        LegacyPreferencesImporter.runAtStartup();
        final boolean upstreamPresent = detectUpstream();
        // Normal install happens from core.Startup.earlyStartup(). Everything below runs only when
        // the workbench is already up (plugin activated late); skipped in headless tests.
        if (PlatformUI.isWorkbenchRunning()) {
            // install() is idempotent, so this is safe alongside earlyStartup().
            Display.getDefault().asyncExec(() -> PartListener.getInstance().install());
            if (upstreamPresent) {
                Display.getDefault().asyncExec(Activator::showUpstreamWarningOnce);
            }
        }
    }

    private static final String UPSTREAM_WARNING_SHOWN = "Upstream.WarningShown"; //$NON-NLS-1$

    /** Never throws; logs a warning when the original Bracketeer2 is running alongside. */
    private static boolean detectUpstream() {
        try {
            final boolean present = UpstreamConflictDetector.isUpstreamPresent(name -> {
                final Bundle b = Platform.getBundle(name);
                return b == null ? null : Integer.valueOf(b.getState());
            });
            if (present) {
                warn(Messages.UpstreamConflict_text);
            }
            return present;
        } catch (final RuntimeException e) {
            log(e);
            return false;
        }
    }

    private static void showUpstreamWarningOnce() {
        try {
            final IEclipsePreferences node = InstanceScope.INSTANCE.getNode(PLUGIN_ID);
            if (node.getBoolean(UPSTREAM_WARNING_SHOWN, false)) {
                return;
            }
            node.putBoolean(UPSTREAM_WARNING_SHOWN, true);
            node.flush();
            MessageDialog.openInformation(PlatformUI.getWorkbench().getDisplay().getActiveShell(), "Bracketeer3", //$NON-NLS-1$
                    Messages.UpstreamConflict_text);
        } catch (final Exception e) {
            log(e);
        }
    }

    /*
     * (non-Javadoc)
     *
     * @see org.eclipse.ui.plugin.AbstractUIPlugin#stop(org.osgi.framework.BundleContext)
     */
    @Override
    public void stop(final BundleContext context) throws Exception {
        try {
            PartListener.getInstance().uninstall();
            plugin = null;
        } finally {
            super.stop(context);
        }
    }

    /**
     * Returns the shared instance
     *
     * @return the shared instance
     */
    public static Activator getDefault() {
        return plugin;
    }

    /**
     * @param e
     */
    public static void log(final Throwable e) {
        pluginLog().log(getStatus(e));
    }

    public static void log(final String message) {
        pluginLog().log(new Status(IStatus.ERROR, PLUGIN_ID, message));
    }

    public static void warn(final String message) {
        pluginLog().log(new Status(IStatus.WARNING, PLUGIN_ID, message));
    }

    public static void trace(final String message) {
        pluginLog().log(new Status(IStatus.INFO, PLUGIN_ID, message));
    }

    /** Test-only: replaces the shared instance (null simulates a stopped bundle). */
    static void setDefaultForTest(final Activator instance) {
        plugin = instance;
    }

    /** The plug-in log, or the bundle's log when the plug-in is already stopped (late calls from other threads). */
    private static ILog pluginLog() {
        final Activator instance = plugin;
        return instance != null ? instance.getLog() : ILog.of(Activator.class);
    }

    /**
     * @param e
     * @return
     */
    public static IStatus getStatus(final Throwable e) {
        return new Status(IStatus.WARNING, PLUGIN_ID, e.getLocalizedMessage(), e);
    }

}
