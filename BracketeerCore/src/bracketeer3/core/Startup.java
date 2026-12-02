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

import org.eclipse.ui.IStartup;
import org.eclipse.ui.PlatformUI;

public class Startup implements IStartup {
    @Override
    public void earlyStartup() {
        // Runs after the workbench is up (non-UI thread); install() is idempotent.
        PlatformUI.getWorkbench().getDisplay().asyncExec(() -> PartListener.getInstance().install());
    }
}
