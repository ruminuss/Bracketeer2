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
package bracketeer3.cdt;

import org.eclipse.cdt.core.CCorePlugin;
import org.eclipse.cdt.core.dom.IPDOMManager;
import org.eclipse.cdt.core.dom.ast.IASTTranslationUnit;
import org.eclipse.cdt.core.index.IIndex;
import org.eclipse.cdt.core.index.IIndexManager;
import org.eclipse.cdt.core.model.ICElement;
import org.eclipse.cdt.core.model.ICProject;
import org.eclipse.cdt.core.model.ITranslationUnit;
import org.eclipse.cdt.ui.CDTUITools;
import org.eclipse.cdt.ui.CUIPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;

import bracketeer3.common.MutableBool;

/**
 * The AST of a C/C++ editor, parsed like the CDT editor does: the editor's working copy (unsaved edits included)
 * with the project index, so macros of indexed headers are known and indexed headers are not parsed again. The
 * translation unit is looked up on every run, as the editor input or its working copy can change. The index read
 * lock is held while the action runs, as the AST refers to the index. Without an index (no project, or the
 * project's indexer is off) all headers are skipped, as before.
 */
final class EditorAstSupplier implements AstSupplier {
    enum Source {
        /** no AST: cancelled, no translation unit or a parse error */
        NONE,
        /** parsed with the project index */
        INDEXED,
        /** parsed without an index, all headers skipped */
        NO_INDEX
    }

    // no AST_PARSE_INACTIVE_CODE: the visitors do not look at inactive code (CDT-9)
    private static final int COMMON_STYLE = ITranslationUnit.AST_CONFIGURE_USING_SOURCE_CONTEXT
            | ITranslationUnit.AST_SKIP_TRIVIAL_EXPRESSIONS_IN_AGGREGATE_INITIALIZERS;
    private static final int INDEXED_STYLE = ITranslationUnit.AST_SKIP_INDEXED_HEADERS | COMMON_STYLE;
    private static final int NO_INDEX_STYLE = ITranslationUnit.AST_SKIP_ALL_HEADERS | COMMON_STYLE;

    private final IEditorPart _part;
    private volatile Source _lastSource = Source.NONE;

    EditorAstSupplier(final IEditorPart part) {
        _part = part;
    }

    @Override
    public void withAst(final IDocument doc, final MutableBool cancel, final AstAction action) throws BadLocationException {
        _lastSource = Source.NONE;
        if (cancel.get()) {
            // the result would be discarded anyway
            return;
        }

        final ITranslationUnit tu = translationUnit();
        if (tu == null) {
            action.run(null);
            return;
        }

        final IIndex index = indexOf(tu);
        if (index == null) {
            final IASTTranslationUnit ast = parse(tu, null, NO_INDEX_STYLE);
            _lastSource = ast == null ? Source.NONE : Source.NO_INDEX;
            action.run(ast);
            return;
        }

        try {
            index.acquireReadLock();
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            action.run(null);
            return;
        }
        try {
            if (cancel.get()) {
                // cancelled while waiting for the lock: the result would be discarded anyway
                return;
            }
            final IASTTranslationUnit ast = parse(tu, index, INDEXED_STYLE);
            _lastSource = ast == null ? Source.NONE : Source.INDEXED;
            action.run(ast);
        } finally {
            index.releaseReadLock();
        }
    }

    /** The editor's working copy, or the translation unit of the input when there is none; null for other input. */
    private ITranslationUnit translationUnit() {
        final IEditorInput input = _part.getEditorInput();
        if (input == null) {
            return null;
        }
        // the plugin is gone during shutdown: no working copy then
        final CUIPlugin plugin = CUIPlugin.getDefault();
        ICElement element = plugin == null ? null : plugin.getWorkingCopyManager().getWorkingCopy(input);
        if (element == null) {
            element = CDTUITools.getEditorInputCElement(input);
        }
        return element instanceof final ITranslationUnit tu ? tu : null;
    }

    /**
     * The index the CDT editor parses with, or null when there is none: no project, or the project's indexer is off
     * (its index is empty, so no header would be skipped).
     */
    private static IIndex indexOf(final ITranslationUnit tu) {
        final ICProject project = tu.getCProject();
        if (project == null) {
            return null;
        }
        final IIndexManager manager = CCorePlugin.getIndexManager();
        if (IPDOMManager.ID_NO_INDEXER.equals(manager.getIndexerId(project))) {
            return null;
        }
        try {
            return manager.getIndex(project, IIndexManager.ADD_DEPENDENCIES | IIndexManager.ADD_EXTENSION_FRAGMENTS_EDITOR);
        } catch (final CoreException e) {
            if (Activator.DEBUG) {
                Activator.log(e);
            }
            return null;
        }
    }

    private static IASTTranslationUnit parse(final ITranslationUnit tu, final IIndex index, final int style) {
        try {
            return tu.getAST(index, style);
        } catch (final CoreException e) {
            if (Activator.DEBUG) {
                Activator.log(e);
            }
            return null;
        }
    }

    /** Where the AST of the last {@link #withAst} came from; for tests. */
    Source lastSource() {
        return _lastSource;
    }
}
