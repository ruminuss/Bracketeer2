/*******************************************************************************
 * Copyright (c) Gil Barash - chookapp@yahoo.com
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * http://www.eclipse.org/legal/epl-v10.html
 *
 * Contributors:
 *    Gil Barash - initial API and implementation
 * 
 *******************************************************************************/
package bracketeer3.cdt;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EmptyStackException;
import java.util.List;
import java.util.Stack;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.cdt.core.dom.ast.IASTFileLocation;
import org.eclipse.cdt.core.dom.ast.IASTPreprocessorElifStatement;
import org.eclipse.cdt.core.dom.ast.IASTPreprocessorElseStatement;
import org.eclipse.cdt.core.dom.ast.IASTPreprocessorEndifStatement;
import org.eclipse.cdt.core.dom.ast.IASTPreprocessorIfStatement;
import org.eclipse.cdt.core.dom.ast.IASTPreprocessorIfdefStatement;
import org.eclipse.cdt.core.dom.ast.IASTPreprocessorIfndefStatement;
import org.eclipse.cdt.core.dom.ast.IASTPreprocessorStatement;
import org.eclipse.cdt.core.dom.ast.IASTTranslationUnit;
//import org.eclipse.cdt.internal.core.model.ASTCache;
//import org.eclipse.cdt.internal.ui.editor.ASTProvider;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.Position;
import org.eclipse.ui.IEditorPart;

import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.extensionpoint.BracketeerProcessor;

public class BracketeerCdtProcessor extends BracketeerProcessor {
    private IDocument _doc;

    private final AstSupplier _astSupplier;

//    @SuppressWarnings("restriction")
//    class AstRunner implements ASTCache.ASTRunnable
//    {
//        IBracketeerProcessingContainer _container;
//
//        public AstRunner(IBracketeerProcessingContainer container)
//        {
//            _container = container;
//        }
//
//        @Override
//        public IStatus runOnAST(ILanguage lang, IASTTranslationUnit ast) throws CoreException
//        {
//            ClosingBracketHintVisitor visitor = new ClosingBracketHintVisitor(_container,
//                                                                              _cancelProcessing,
//                                                                              _hintConf);
//            ast.accept(visitor);
//            return Status.OK_STATUS;
//        }
//
//    }

    public BracketeerCdtProcessor(final IEditorPart part, final IDocument doc) {
        this(doc, new EditorAstSupplier(part));
    }

    BracketeerCdtProcessor(final IDocument doc, final AstSupplier astSupplier) {
        super(doc);

        _astSupplier = astSupplier;
        _doc = doc;
    }

    /** The supplier of the AST; for tests. */
    AstSupplier astSupplier() {
        return _astSupplier;
    }

    @Override
    protected void processDocument(final IDocument doc, final IBracketeerProcessingContainer container) {
        if (Activator.DEBUG) {
            Activator.trace("starting process..."); //$NON-NLS-1$
        }

        try {
            _doc = doc;
            // the AST is only valid inside the action (the index read lock is held there); the bracket scan
            // needs just the inactive positions, so it runs after the lock is released
            final AtomicReference<List<Position>> inactiveCode = new AtomicReference<>();
            _astSupplier.withAst(doc, _cancelProcessing, ast -> {
                inactiveCode.set(collectInactiveCodePositions(ast, doc));
                processAst(ast, container);
            });
            if (inactiveCode.get() != null) {
                BracketScanner.scan(doc, inactiveCode.get(), _cancelProcessing, container);
            }
        } catch (final BadLocationException e) {
            _cancelProcessing.set(true);
        }

        if (Activator.DEBUG) {
            Activator.trace("process ended (" + _cancelProcessing + ")"); //$NON-NLS-1$ //$NON-NLS-2$
        }
    }

//    @SuppressWarnings("restriction")
    private void processAst(final IASTTranslationUnit ast, final IBracketeerProcessingContainer container) {
        if (ast == null) {
            return;
        }

//        AstRunner runner = new AstRunner(container);
//        ASTProvider provider = CUIPlugin.getDefault().getASTProvider();
//
//        if( provider.runOnAST(_celem, ASTProvider.WAIT_ACTIVE_ONLY, null, runner) == Status.OK_STATUS)
//            return;

        final ClosingBracketHintVisitor visitor = new ClosingBracketHintVisitor(container, _doc, _cancelProcessing, _hintConf);

        ast.accept(visitor);
        // runner.runOnAST(null, ast);

        final IASTPreprocessorStatement[] stmts = ast.getAllPreprocessorStatements();
        final PreprocessorVisitor preVisotor = new PreprocessorVisitor(container, _doc, _cancelProcessing, _hintConf);
        preVisotor.visit(stmts);
    }

    /**
     * copied from org.eclipse.cdt.internal.ui.editor.InactiveCodeHighlighting.
     * 
     * Collect source positions of preprocessor-hidden branches in the given translation unit.
     * 
     * @param translationUnit the {@link IASTTranslationUnit}, may be <code>null</code>
     * @return a {@link List} of {@link IRegion}s
     */
    static List<Position> collectInactiveCodePositions(final IASTTranslationUnit translationUnit, final IDocument doc) {
        if (translationUnit == null) {
            return Collections.emptyList();
        }
        final String fileName = translationUnit.getFilePath();
        if (fileName == null) {
            return Collections.emptyList();
        }
        final List<Position> positions = new ArrayList<>();
        int inactiveCodeStart = -1;
        boolean inInactiveCode = false;
        final Stack<Boolean> inactiveCodeStack = new Stack<>();

        final IASTPreprocessorStatement[] preprocStmts = translationUnit.getAllPreprocessorStatements();

        for (final IASTPreprocessorStatement statement : preprocStmts) {
            final IASTFileLocation floc = statement.getFileLocation();
            if (floc == null || !fileName.equals(floc.getFileName())) {
                // preprocessor directive is from a different file
                continue;
            }
            if (statement instanceof final IASTPreprocessorIfStatement ifStmt) {
                inactiveCodeStack.push(inInactiveCode);
                if (!ifStmt.taken()) {
                    if (!inInactiveCode) {
                        inactiveCodeStart = floc.getNodeOffset();
                        inInactiveCode = true;
                    }
                }
            } else if (statement instanceof final IASTPreprocessorIfdefStatement ifdefStmt) {
                inactiveCodeStack.push(inInactiveCode);
                if (!ifdefStmt.taken()) {
                    if (!inInactiveCode) {
                        inactiveCodeStart = floc.getNodeOffset();
                        inInactiveCode = true;
                    }
                }
            } else if (statement instanceof final IASTPreprocessorIfndefStatement ifndefStmt) {
                inactiveCodeStack.push(inInactiveCode);
                if (!ifndefStmt.taken()) {
                    if (!inInactiveCode) {
                        inactiveCodeStart = floc.getNodeOffset();
                        inInactiveCode = true;
                    }
                }
            } else if (statement instanceof final IASTPreprocessorElseStatement elseStmt) {
                if (!elseStmt.taken() && !inInactiveCode) {
                    inactiveCodeStart = floc.getNodeOffset();
                    inInactiveCode = true;
                } else if (elseStmt.taken() && inInactiveCode) {
                    final int inactiveCodeEnd = floc.getNodeOffset();
                    positions.add(createInactiveCodePosition(doc, inactiveCodeStart, inactiveCodeEnd, false));
                    inInactiveCode = false;
                }
            } else if (statement instanceof final IASTPreprocessorElifStatement elifStmt) {
                if (!elifStmt.taken() && !inInactiveCode) {
                    inactiveCodeStart = floc.getNodeOffset();
                    inInactiveCode = true;
                } else if (elifStmt.taken() && inInactiveCode) {
                    final int inactiveCodeEnd = floc.getNodeOffset();
                    positions.add(createInactiveCodePosition(doc, inactiveCodeStart, inactiveCodeEnd, false));
                    inInactiveCode = false;
                }
            } else if (statement instanceof IASTPreprocessorEndifStatement) {
                try {
                    final boolean wasInInactiveCode = inactiveCodeStack.pop();
                    if (inInactiveCode && !wasInInactiveCode) {
                        final int inactiveCodeEnd = floc.getNodeOffset() + floc.getNodeLength();
                        positions.add(createInactiveCodePosition(doc, inactiveCodeStart, inactiveCodeEnd, true));
                    }
                    inInactiveCode = wasInInactiveCode;
                } catch (final EmptyStackException e) {
                }
            }
        }
        if (inInactiveCode) {
            // handle unterminated #if - http://bugs.eclipse.org/255018
            final int inactiveCodeEnd = doc.getLength();
            positions.add(createInactiveCodePosition(doc, inactiveCodeStart, inactiveCodeEnd, true));
        }
        return positions;
    }

    /**
     * Create a highlight position aligned to start at a line offset. The region's start is decreased to
     * the line offset, and the end offset decreased to the line start if <code>inclusive</code> is
     * <code>false</code>.
     * 
     * @param startOffset the start offset of the region to align
     * @param endOffset   the (exclusive) end offset of the region to align
     * @param inclusive   whether the last line should be included or not
     * @param key         the highlight key
     * @return a position aligned for background highlighting
     */
    private static Position createInactiveCodePosition(final IDocument document, int startOffset, int endOffset, final boolean inclusive) {
        try {
            if (document != null) {
                final int start = document.getLineOfOffset(startOffset);
                final int end = document.getLineOfOffset(endOffset);
                startOffset = document.getLineOffset(start);
                if (!inclusive) {
                    endOffset = document.getLineOffset(end);
                }
            }
        } catch (final BadLocationException x) {
            // concurrent modification?
        }
        return new Position(startOffset, endOffset - startOffset);
    }

}
