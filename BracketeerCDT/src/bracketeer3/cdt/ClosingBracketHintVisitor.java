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
package bracketeer3.cdt;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import org.eclipse.cdt.core.dom.ast.ASTVisitor;
import org.eclipse.cdt.core.dom.ast.IASTBreakStatement;
import org.eclipse.cdt.core.dom.ast.IASTCastExpression;
import org.eclipse.cdt.core.dom.ast.IASTCaseStatement;
import org.eclipse.cdt.core.dom.ast.IASTCompositeTypeSpecifier;
import org.eclipse.cdt.core.dom.ast.IASTCompoundStatement;
import org.eclipse.cdt.core.dom.ast.IASTContinueStatement;
import org.eclipse.cdt.core.dom.ast.IASTDeclSpecifier;
import org.eclipse.cdt.core.dom.ast.IASTDeclarator;
import org.eclipse.cdt.core.dom.ast.IASTDeclaration;
import org.eclipse.cdt.core.dom.ast.IASTDefaultStatement;
import org.eclipse.cdt.core.dom.ast.IASTDoStatement;
import org.eclipse.cdt.core.dom.ast.IASTExpression;
import org.eclipse.cdt.core.dom.ast.IASTFileLocation;
import org.eclipse.cdt.core.dom.ast.IASTForStatement;
import org.eclipse.cdt.core.dom.ast.IASTFunctionDeclarator;
import org.eclipse.cdt.core.dom.ast.IASTFunctionDefinition;
import org.eclipse.cdt.core.dom.ast.IASTIfStatement;
import org.eclipse.cdt.core.dom.ast.IASTInitializerClause;
import org.eclipse.cdt.core.dom.ast.IASTName;
import org.eclipse.cdt.core.dom.ast.IASTNode;
import org.eclipse.cdt.core.dom.ast.IASTParameterDeclaration;
import org.eclipse.cdt.core.dom.ast.IASTSimpleDeclaration;
import org.eclipse.cdt.core.dom.ast.IASTStandardFunctionDeclarator;
import org.eclipse.cdt.core.dom.ast.IASTStatement;
import org.eclipse.cdt.core.dom.ast.IASTTypeId;
import org.eclipse.cdt.core.dom.ast.IASTSwitchStatement;
import org.eclipse.cdt.core.dom.ast.IASTWhileStatement;
import org.eclipse.cdt.core.dom.ast.gnu.c.ICASTKnRFunctionDeclarator;
import org.eclipse.cdt.core.dom.ast.cpp.ICPPASTForStatement;
import org.eclipse.cdt.core.dom.ast.cpp.ICPPASTIfStatement;
import org.eclipse.cdt.core.dom.ast.cpp.ICPPASTLambdaExpression;
import org.eclipse.cdt.core.dom.ast.cpp.ICPPASTRangeBasedForStatement;
import org.eclipse.cdt.core.dom.ast.cpp.ICPPASTSwitchStatement;
import org.eclipse.cdt.core.dom.ast.cpp.ICPPASTCastExpression;
import org.eclipse.cdt.core.dom.ast.cpp.ICPPASTTemplateDeclaration;
import org.eclipse.cdt.core.dom.ast.cpp.ICPPASTTemplateId;
import org.eclipse.cdt.core.dom.ast.cpp.ICPPASTTemplateParameter;
import org.eclipse.cdt.core.dom.ast.cpp.ICPPASTWhileStatement;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;

import bracketeer3.common.BracketsPair;
import bracketeer3.common.Hint;
import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.common.IHintConfiguration;
import bracketeer3.common.MutableBool;

public class ClosingBracketHintVisitor extends ASTVisitor {

    class ScopeInfo {
        public String _str;
        public int _offset;
        public IASTStatement _statement;

        public ScopeInfo(final String str, final int offset, final IASTStatement statement) {
            _str = str;
            _offset = offset;
            _statement = statement;
        }
    }

    public class ScopeTraceException extends Exception {
        private static final long serialVersionUID = 6297837237586982280L;

        public ScopeTraceException(final String message) {
            super(message);
        }
    }

    MutableBool _cancelProcessing;
    IDocument _doc;
    IBracketeerProcessingContainer _container;
    IHintConfiguration _hintConf;
    /** One scope stack per function definition / lambda (the top one is the current). */
    final Deque<Deque<ScopeInfo>> _scopeStacks = new ArrayDeque<>();
    /** Statements that actually pushed a scope, so that leave() pops only what was pushed. */
    private final Set<IASTNode> _pushedStatements = Collections.newSetFromMap(new IdentityHashMap<>());
    /** Opening offsets of the template brackets already added (a name can be reached more than once). */
    private final Set<Integer> _templateOpenings = new HashSet<>();

    public ClosingBracketHintVisitor(final IBracketeerProcessingContainer container, final IDocument doc, final MutableBool cancelProcessing,
            final IHintConfiguration hintConf) {
        _doc = doc;
        _cancelProcessing = cancelProcessing;
        _container = container;
        _hintConf = hintConf;

        shouldVisitStatements = true;
        shouldVisitDeclarations = true;
        shouldVisitExpressions = true; // needed for lambdas, see bug 370637.
        shouldVisitNames = true; // template ids, see addTemplateBrackets

        _scopeStacks.push(new ArrayDeque<>());
    }

    private Deque<ScopeInfo> scopes() {
        return _scopeStacks.peek();
    }

    private void pushScope(final IASTStatement statement, final String str, final int offset) {
        scopes().push(new ScopeInfo(str, offset, statement));
        _pushedStatements.add(statement);
    }

    /** Whether the closed range [start, end] lies inside the document. */
    boolean fits(final int start, final int end) {
        return 0 <= start && start <= end && end < _doc.getLength();
    }

    /** Adds the hint unless a position does not fit the document (a stale or foreign node): only that hint is lost. */
    private void addHint(final String type, final int start, final int end, final String text) {
        if (!fits(start, end)) {
            return;
        }
        try {
            _container.add(new Hint(type, start, end, text));
        } catch (final BadLocationException e) {
            if (Activator.DEBUG) {
                Activator.log(e);
            }
        }
    }

    /**
     * The location of a node in this document, or null when it has none or comes from another file (a header, or
     * a file included in a function body): offsets in another file mean nothing in this document.
     */
    private static IASTFileLocation locationInFile(final IASTNode node) {
        if (node == null || !node.isPartOfTranslationUnitFile()) {
            return null;
        }
        return node.getFileLocation();
    }

    /** The start offset of the node in this document, -1 if it has none (see {@link #locationInFile}). */
    private static int offsetOf(final IASTNode node) {
        final IASTFileLocation location = locationInFile(node);
        return location == null ? -1 : location.getNodeOffset();
    }

    /** The offset of the last character of the node in this document, -1 if it has none. */
    private static int endOffsetOf(final IASTNode node) {
        final IASTFileLocation location = locationInFile(node);
        return location == null ? -1 : location.getNodeOffset() + location.getNodeLength() - 1;
    }

    @Override
    public int visit(final IASTExpression expression) {
        if (expression instanceof ICPPASTLambdaExpression) {
            _scopeStacks.push(new ArrayDeque<>());
        } else if (expression instanceof ICPPASTCastExpression) {
            addCastBrackets((ICPPASTCastExpression) expression);
        }
        return shouldContinue();
    }

    @Override
    public int leave(final IASTExpression expression) {
        if (expression instanceof ICPPASTLambdaExpression && _scopeStacks.size() > 1) {
            _scopeStacks.pop();
        }
        return super.leave(expression);
    }

    @Override
    public int leave(final IASTStatement statement) {
        if (_pushedStatements.remove(statement)) {
            final Deque<ScopeInfo> scopes = scopes();
            // pops also the case/default entry of a switch
            while (!scopes.isEmpty()) {
                if (scopes.pop()._statement == statement) {
                    break;
                }
            }
        }

        return super.leave(statement);
    }

    @Override
    public int visit(final IASTStatement statement) {
        try {
            if (statement instanceof IASTIfStatement) {
                visitIf((IASTIfStatement) statement);
            }

            if (statement instanceof IASTSwitchStatement) {
                visitSwitch((IASTSwitchStatement) statement);
            }

            if (statement instanceof IASTForStatement) {
                visitFor((IASTForStatement) statement);
            }

            if (statement instanceof ICPPASTRangeBasedForStatement) {
                visitRangeFor((ICPPASTRangeBasedForStatement) statement);
            }

            if (statement instanceof IASTWhileStatement) {
                visitWhile((IASTWhileStatement) statement);
            }

            if (statement instanceof IASTDoStatement) {
                visitDo((IASTDoStatement) statement);
            }

            if (statement instanceof IASTCaseStatement || statement instanceof IASTDefaultStatement) {
                visitCase(statement);
            }

            if (statement instanceof IASTBreakStatement || statement instanceof IASTContinueStatement) {
                visitBreak(statement);
            }

        } catch (final Exception e) {
            if (Activator.DEBUG) {
                Activator.log(e);
            }
        }
        return shouldContinue();
    }

    private static boolean isLoop(final IASTStatement statement) {
        return statement instanceof IASTForStatement || statement instanceof ICPPASTRangeBasedForStatement
                || statement instanceof IASTWhileStatement || statement instanceof IASTDoStatement;
    }

    private static boolean isCase(final IASTStatement statement) {
        return statement instanceof IASTCaseStatement || statement instanceof IASTDefaultStatement;
    }

    private void visitBreak(final IASTStatement statement) throws ScopeTraceException {
        final boolean isContinue = statement instanceof IASTContinueStatement;

        ScopeInfo scope = null;
        for (final ScopeInfo candidate : scopes()) {
            if (isLoop(candidate._statement) || !isContinue && isCase(candidate._statement)) {
                scope = candidate;
                break;
            }
        }
        if (scope == null) {
            throw new ScopeTraceException("break/continue without scope: " + statement); //$NON-NLS-1$
        }

        final String hintType;
        if (scope._statement instanceof IASTForStatement || scope._statement instanceof ICPPASTRangeBasedForStatement) {
            hintType = "break-for"; //$NON-NLS-1$
        } else if (scope._statement instanceof IASTWhileStatement) {
            hintType = "break-while"; //$NON-NLS-1$
        } else if (scope._statement instanceof IASTDoStatement) {
            hintType = "break-do"; //$NON-NLS-1$
        } else {
            hintType = "break-case"; //$NON-NLS-1$
        }

        final int endLoc = endOffsetOf(statement);
        if (endLoc < 0 || scope._offset < 0) {
            return;
        }
        addHint(hintType, scope._offset, endLoc, scope._str);
    }

    private void visitCase(final IASTStatement statement) throws ScopeTraceException {
        /* TODO: specific params: don't show the switch part (only the case argument) */

        final Deque<ScopeInfo> scopes = scopes();
        ScopeInfo scope = scopes.peek();
        if (scope == null) {
            throw new ScopeTraceException("case without scope: " + statement); //$NON-NLS-1$
        }
        if (!(scope._statement instanceof IASTSwitchStatement)) {
            if (!isCase(scope._statement)) {
                throw new ScopeTraceException("Lost track of stack (in case), found:" + scope._statement); //$NON-NLS-1$
            }

            scopes.pop();
            scope = scopes.peek();
        }

        if (scope == null || !(scope._statement instanceof IASTSwitchStatement)) {
            throw new ScopeTraceException("Lost track of stack (in case2), found:" + (scope == null ? null : scope._statement)); //$NON-NLS-1$
        }

        String hint = ""; //$NON-NLS-1$
        if (statement instanceof IASTCaseStatement) {
            final IASTExpression cond = ((IASTCaseStatement) statement).getExpression();
            if (cond != null) {
                hint = cond.getRawSignature();
            }
            hint = "case: " + hint; //$NON-NLS-1$
        } else // default
        {
            hint = "default"; //$NON-NLS-1$
        }

        scopes.push(new ScopeInfo(scope._str + " - " + hint, offsetOf(statement), statement)); //$NON-NLS-1$
    }

    private void visitDo(final IASTDoStatement statement) {
        final IASTExpression cond = statement.getCondition();
        String hint = ""; //$NON-NLS-1$
        if (cond != null) {
            hint = cond.getRawSignature();
        }
        hint = "do_while( " + hint + " )"; //$NON-NLS-1$ //$NON-NLS-2$
        pushScope(statement, hint, offsetOf(statement));
    }

    private void visitIf(final IASTIfStatement statement) {
        /*
         * TODO: specific params: don't show the if hint if there's an "else if" after it (by checking if
         * the elseClause is an instance of ifstatment)
         */

        String hint = ""; //$NON-NLS-1$
        if (statement.getConditionExpression() != null) {
            hint = statement.getConditionExpression().getRawSignature();
        } else if (statement instanceof ICPPASTIfStatement && ((ICPPASTIfStatement) statement).getConditionDeclaration() != null) {
            hint = ((ICPPASTIfStatement) statement).getConditionDeclaration().getRawSignature();
        }

        final IASTStatement thenClause = statement.getThenClause();
        final IASTStatement elseClause = statement.getElseClause();

        if (thenClause != null && thenClause.getFileLocation() != null && statement.getFileLocation() != null) {
            boolean showIfHint = elseClause == null;
            int endLoc = -1;
            if (!showIfHint) {
                final IASTFileLocation elseLocation = elseClause.getFileLocation();
                if (elseLocation == null) {
                    showIfHint = false;
                } else {
                    if (elseLocation.getStartingLineNumber() != thenClause.getFileLocation().getEndingLineNumber()) {
                        showIfHint = true;
                    }

                    // if the else looks like this "} else {", then show the hint on the "{"
                    if (!showIfHint && !(elseClause instanceof IASTIfStatement)) {
                        endLoc = offsetOf(elseClause);
                        showIfHint = endLoc >= 0; // not for an else from another file
                    }
                }
            }

            if (showIfHint && !(thenClause instanceof IASTCompoundStatement)) {
                showIfHint = false;
            }

            if (showIfHint) {
                if (endLoc == -1) {
                    endLoc = endOffsetOf(thenClause);
                }
                addHint("if", offsetOf(statement), endLoc, "if( " + hint + " )"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
            }
        }

        if (elseClause != null && elseClause.getFileLocation() != null && elseClause instanceof IASTCompoundStatement) {
            addHint("if", offsetOf(elseClause), endOffsetOf(elseClause), "else_of_if( " + hint + " )"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        }
    }

    private void visitSwitch(final IASTSwitchStatement statement) {
        String hint = ""; //$NON-NLS-1$
        if (statement.getControllerExpression() != null) {
            hint = statement.getControllerExpression().getRawSignature();
        } else if (statement instanceof ICPPASTSwitchStatement && ((ICPPASTSwitchStatement) statement).getControllerDeclaration() != null) {
            hint = ((ICPPASTSwitchStatement) statement).getControllerDeclaration().getRawSignature();
        }
        hint = "switch( " + hint + " )"; //$NON-NLS-1$ //$NON-NLS-2$
        final int startLoc = offsetOf(statement);
        pushScope(statement, hint, startLoc);

        final IASTStatement body = statement.getBody();
        if (body != null && body.getFileLocation() != null && startLoc >= 0) {
            addHint("switch", startLoc, endOffsetOf(body), hint); //$NON-NLS-1$
        }
    }

    private void visitFor(final IASTForStatement statement) {
        /* TODO: specific params: show also initializer && increment expressions */

        final IASTExpression cond = statement.getConditionExpression();
        String hint = ""; //$NON-NLS-1$
        if (cond != null) {
            hint = cond.getRawSignature();
        } else if (statement instanceof ICPPASTForStatement && ((ICPPASTForStatement) statement).getConditionDeclaration() != null) {
            hint = ((ICPPASTForStatement) statement).getConditionDeclaration().getRawSignature();
        }
        addLoop(statement, "for", "for( " + hint + " )", statement.getBody()); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
    }

    private void visitRangeFor(final ICPPASTRangeBasedForStatement statement) {
        final IASTDeclaration declaration = statement.getDeclaration();
        final IASTInitializerClause init = statement.getInitializerClause();
        final String hint = "for( " + (declaration == null ? "" : declaration.getRawSignature()) + " : " //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                + (init == null ? "" : init.getRawSignature()) + " )"; //$NON-NLS-1$ //$NON-NLS-2$
        addLoop(statement, "for", hint, statement.getBody()); //$NON-NLS-1$
    }

    private void visitWhile(final IASTWhileStatement statement) {
        final IASTExpression cond = statement.getCondition();
        String hint = ""; //$NON-NLS-1$
        if (cond != null) {
            hint = cond.getRawSignature();
        } else if (statement instanceof ICPPASTWhileStatement && ((ICPPASTWhileStatement) statement).getConditionDeclaration() != null) {
            hint = ((ICPPASTWhileStatement) statement).getConditionDeclaration().getRawSignature();
        }
        addLoop(statement, "while", "while( " + hint + " )", statement.getBody()); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
    }

    private void addLoop(final IASTStatement statement, final String hintType, final String hint, final IASTStatement body) {
        final int startLoc = offsetOf(statement);
        pushScope(statement, hint, startLoc);

        if (body instanceof IASTCompoundStatement && body.getFileLocation() != null && startLoc >= 0) {
            addHint(hintType, startLoc, endOffsetOf(body), hint);
        }
    }

    @Override
    public int visit(final IASTDeclaration declaration) {
        if (declaration instanceof IASTFunctionDefinition) {
            _scopeStacks.push(new ArrayDeque<>());
        }
        if (declaration instanceof ICPPASTTemplateDeclaration) {
            addTemplateDeclarationBrackets((ICPPASTTemplateDeclaration) declaration);
        }
        try {
            if (declaration instanceof IASTFunctionDefinition) {
                visitFunc((IASTFunctionDefinition) declaration);
            }

            if (declaration instanceof IASTSimpleDeclaration) {
                visitType((IASTSimpleDeclaration) declaration);
            }
        } catch (final Exception e) {
            if (Activator.DEBUG) {
                Activator.log(e);
            }
        }
        return shouldContinue();
    }

    @Override
    public int leave(final IASTDeclaration declaration) {
        if (declaration instanceof IASTFunctionDefinition && _scopeStacks.size() > 1) {
            _scopeStacks.pop();
        }
        return super.leave(declaration);
    }

    private static IASTDeclarator innermost(IASTDeclarator declarator) {
        while (declarator != null && declarator.getNestedDeclarator() != null) {
            declarator = declarator.getNestedDeclarator();
        }
        return declarator;
    }

    private void visitFunc(final IASTFunctionDefinition declaration) {
        final IASTStatement body = declaration.getBody();
        if (!(body instanceof IASTCompoundStatement) || body.getFileLocation() == null) {
            return;
        }

        final int endLoc = endOffsetOf(body);

        final IASTFunctionDeclarator outer = declaration.getDeclarator();
        final int startLoc = offsetOf(outer);
        if (startLoc < 0) {
            return;
        }
        final IASTDeclarator declerator = innermost(outer);

        final StringBuilder hint = new StringBuilder();
        hint.append(declerator.getName().getRawSignature());
        /* TODO: specific params: exclude function parameters (show only the name) */
        hint.append("( "); //$NON-NLS-1$
        final List<String> params = new ArrayList<>();
        if (declerator instanceof final IASTStandardFunctionDeclarator std) {
            for (final IASTParameterDeclaration param : std.getParameters()) {
                final IASTDeclarator paramDeclarator = innermost(param.getDeclarator());
                params.add(paramDeclarator == null ? "" : paramDeclarator.getName().toString()); //$NON-NLS-1$
            }
        } else if (declerator instanceof final ICASTKnRFunctionDeclarator knr) {
            for (final IASTName name : knr.getParameterNames()) {
                params.add(name.toString());
            }
        }
        hint.append(String.join(", ", params)); //$NON-NLS-1$
        hint.append(" )"); //$NON-NLS-1$

        addHint("function", startLoc, endLoc, hint.toString()); //$NON-NLS-1$
    }

    private void visitType(final IASTSimpleDeclaration declaration) {
        /* TODO: specific params: include type('class' / 'struct') */

        final IASTDeclSpecifier spec = declaration.getDeclSpecifier();
        if (spec instanceof IASTCompositeTypeSpecifier) {
            final String hint = ((IASTCompositeTypeSpecifier) spec).getName().getRawSignature();
            if (hint.isEmpty()) {
                return;
            }

            addHint("type", offsetOf(declaration), endOffsetOf(declaration), hint); //$NON-NLS-1$
        }
    }

    @Override
    public int visit(final IASTName name) {
        if (name instanceof ICPPASTTemplateId) {
            addTemplateBrackets((ICPPASTTemplateId) name);
        }
        return shouldContinue();
    }

    /**
     * Pairs the '<' that follows the template name (whitespace skipped) with the last character of the
     * template id. When either is not the expected character (a comment in between, a macro) no pair is
     * added: no pair is better than a wrong one.
     */
    private void addTemplateBrackets(final ICPPASTTemplateId id) {
        final IASTName templateName = id.getTemplateName();
        if (templateName == null) {
            return;
        }
        final int nameEnd = endOffsetOf(templateName);
        final int close = endOffsetOf(id);
        if (nameEnd < 0 || close < 0) {
            return;
        }
        addAnglePair(skipWhitespaceForward(nameEnd + 1), close);
    }

    /**
     * Pairs the '<' before the first template parameter with the '>' after the last one. {@code template<>}
     * has no parameter to anchor on and gets no pair.
     */
    private void addTemplateDeclarationBrackets(final ICPPASTTemplateDeclaration declaration) {
        final ICPPASTTemplateParameter[] parameters = declaration.getTemplateParameters();
        if (parameters == null || parameters.length == 0) {
            return;
        }
        final int first = offsetOf(parameters[0]);
        final int last = endOffsetOf(parameters[parameters.length - 1]);
        if (first < 0 || last < 0) {
            return;
        }
        addAnglePair(skipWhitespaceBackward(first - 1), skipWhitespaceForward(last + 1));
    }

    /** Pairs the '<' before the type id of a C++ cast ({@code static_cast<T>(x)}) with the '>' after it. */
    private void addCastBrackets(final ICPPASTCastExpression cast) {
        if (cast.getOperator() == IASTCastExpression.op_cast) {
            return;
        }
        final IASTTypeId typeId = cast.getTypeId();
        final int first = offsetOf(typeId);
        final int last = endOffsetOf(typeId);
        if (first < 0 || last < 0) {
            return;
        }
        addAnglePair(skipWhitespaceBackward(first - 1), skipWhitespaceForward(last + 1));
    }

    /** The first offset at or after {@code offset} that is not whitespace (may be the document length). */
    private int skipWhitespaceForward(int offset) {
        try {
            while (offset >= 0 && offset < _doc.getLength() && Character.isWhitespace(_doc.getChar(offset))) {
                offset++;
            }
        } catch (final BadLocationException e) {
            return -1;
        }
        return offset;
    }

    /** The last offset at or before {@code offset} that is not whitespace (may be -1). */
    private int skipWhitespaceBackward(int offset) {
        try {
            while (offset >= 0 && offset < _doc.getLength() && Character.isWhitespace(_doc.getChar(offset))) {
                offset--;
            }
        } catch (final BadLocationException e) {
            return -1;
        }
        return offset;
    }

    /**
     * Adds the '<' '>' pair when both offsets are in the document and really hold these characters (a comment in
     * between or a macro would put something else there): no pair is better than a wrong one.
     */
    private void addAnglePair(final int open, final int close) {
        try {
            if (!fits(open, close) || open == close || _doc.getChar(open) != '<' || _doc.getChar(close) != '>') {
                return;
            }
            if (_templateOpenings.add(open)) {
                _container.add(new BracketsPair(open, '<', close, '>'));
            }
        } catch (final BadLocationException e) {
            if (Activator.DEBUG) {
                Activator.log(e);
            }
        }
    }

    private int shouldContinue() {
        if (_cancelProcessing.get()) {
            return PROCESS_ABORT;
        } else {
            return PROCESS_CONTINUE;
        }
    }

}
