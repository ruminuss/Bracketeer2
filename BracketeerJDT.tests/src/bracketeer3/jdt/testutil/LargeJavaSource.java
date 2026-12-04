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
package bracketeer3.jdt.testutil;

/** Generates a large Java source, same shape as tools/stage1/New-LargeSources.ps1 (16 lines per method body). */
public final class LargeJavaSource {
    private LargeJavaSource() {
    }

    public static String generate(final int methods) {
        final String nl = "\n"; //$NON-NLS-1$
        final String ind = "        "; //$NON-NLS-1$
        final StringBuilder sb = new StringBuilder("public class Big {").append(nl); //$NON-NLS-1$
        for (int m = 0; m < methods; m++) {
            sb.append("    public static int method").append(m).append("(int n) {").append(nl); //$NON-NLS-1$ //$NON-NLS-2$
            sb.append(ind).append("int s = 0;").append(nl); //$NON-NLS-1$
            final String[] body = { "if (n > " + m + ") {", //$NON-NLS-1$ //$NON-NLS-2$
                    "    for (int i = 0; i < n; i++) {", //$NON-NLS-1$
                    "        while (s < i + " + m + ") {", //$NON-NLS-1$ //$NON-NLS-2$
                    "            if ((s % 2) == 0) {", //$NON-NLS-1$
                    "                s += i;", //$NON-NLS-1$
                    "            } else {", //$NON-NLS-1$
                    "                s += 1;", //$NON-NLS-1$
                    "            }", //$NON-NLS-1$
                    "        }", //$NON-NLS-1$
                    "        if (s > 1000) {", //$NON-NLS-1$
                    "            s -= (i * 2);", //$NON-NLS-1$
                    "        }", //$NON-NLS-1$
                    "    }", //$NON-NLS-1$
                    "}" }; //$NON-NLS-1$
            for (final String line : body) {
                sb.append(ind).append(line).append(nl);
            }
            sb.append(ind).append("return s;").append(nl); //$NON-NLS-1$
            sb.append("    }").append(nl).append(nl); //$NON-NLS-1$
        }
        return sb.append('}').append(nl).toString();
    }
}
