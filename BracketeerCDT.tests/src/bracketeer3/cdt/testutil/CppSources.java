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
package bracketeer3.cdt.testutil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;

import org.eclipse.cdt.core.dom.ast.IASTTranslationUnit;
import org.eclipse.cdt.core.dom.ast.gnu.c.GCCLanguage;
import org.eclipse.cdt.core.dom.ast.gnu.cpp.GPPLanguage;
import org.eclipse.cdt.core.model.ILanguage;
import org.eclipse.cdt.core.parser.DefaultLogService;
import org.eclipse.cdt.core.parser.FileContent;
import org.eclipse.cdt.core.parser.IncludeFileContentProvider;
import org.eclipse.cdt.core.parser.ScannerInfo;
import org.eclipse.cdt.ui.CDTUITools;
import org.eclipse.core.filebuffers.LocationKind;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Path;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.IDocument;

import bracketeer3.cdt.ProcessorTestAccess;

/** Builds documents (with C partitions) and ASTs from source strings, and runs the CDT processor on them. */
public final class CppSources {
    private CppSources() {
    }

    /** A document with the C partitioner set up, as the C editor does. */
    public static IDocument document(final String src) {
        final IDocument doc = new Document(src);
        CDTUITools.setupCDocument(doc, new Path("test.cpp"), LocationKind.NORMALIZE); //$NON-NLS-1$
        return doc;
    }

    public static IASTTranslationUnit parse(final String src) {
        return parse(GPPLanguage.getDefault(), "/test.cpp", src); //$NON-NLS-1$
    }

    public static IASTTranslationUnit parseC(final String src) {
        return parse(GCCLanguage.getDefault(), "/test.c", src); //$NON-NLS-1$
    }

    private static IASTTranslationUnit parse(final ILanguage lang, final String file, final String src) {
        try {
            return lang.getASTTranslationUnit(FileContent.create(file, src.toCharArray()), new ScannerInfo(),
                    IncludeFileContentProvider.getEmptyFilesProvider(), null, 0, new DefaultLogService());
        } catch (final CoreException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Parses {@code src} as {@code main.cpp} in a new temporary folder that also holds the given files, so its
     * quoted includes are read from disk and their nodes become part of the AST (no index skips them).
     */
    public static RecordingContainer processWithIncludes(final String src, final Map<String, String> files) {
        try {
            final java.nio.file.Path dir = Files.createTempDirectory("bracketeer3-cdt"); //$NON-NLS-1$
            try {
                for (final Map.Entry<String, String> f : files.entrySet()) {
                    Files.writeString(dir.resolve(f.getKey()), f.getValue(), StandardCharsets.UTF_8);
                }
                final String main = dir.resolve("main.cpp").toString(); //$NON-NLS-1$
                final IASTTranslationUnit ast = GPPLanguage.getDefault().getASTTranslationUnit(FileContent.create(main, src.toCharArray()),
                        new ScannerInfo(), IncludeFileContentProvider.getSavedFilesProvider(), null, 0, new DefaultLogService());
                final RecordingContainer container = new RecordingContainer();
                ProcessorTestAccess.create(document(src), () -> ast).process(container);
                return container;
            } finally {
                for (final String name : files.keySet()) {
                    Files.deleteIfExists(dir.resolve(name));
                }
                Files.deleteIfExists(dir);
            }
        } catch (final IOException | CoreException e) {
            throw new IllegalStateException(e);
        }
    }

    public static RecordingContainer process(final String src) {
        final RecordingContainer container = new RecordingContainer();
        ProcessorTestAccess.create(document(src), () -> parse(src)).process(container);
        return container;
    }

    public static RecordingContainer processC(final String src) {
        final RecordingContainer container = new RecordingContainer();
        ProcessorTestAccess.create(document(src), () -> parseC(src)).process(container);
        return container;
    }
}
