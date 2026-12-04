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
package bracketeer3.jdt;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.StringJoiner;

import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.Block;
import org.eclipse.jdt.core.dom.BreakStatement;
import org.eclipse.jdt.core.dom.ContinueStatement;
import org.eclipse.jdt.core.dom.DoStatement;
import org.eclipse.jdt.core.dom.EnhancedForStatement;
import org.eclipse.jdt.core.dom.ForStatement;
import org.eclipse.jdt.core.dom.IfStatement;
import org.eclipse.jdt.core.dom.Initializer;
import org.eclipse.jdt.core.dom.LambdaExpression;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.ParameterizedType;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.Statement;
import org.eclipse.jdt.core.dom.SwitchCase;
import org.eclipse.jdt.core.dom.SwitchExpression;
import org.eclipse.jdt.core.dom.SwitchStatement;
import org.eclipse.jdt.core.dom.SynchronizedStatement;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.TypeParameter;
import org.eclipse.jdt.core.dom.WhileStatement;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;

import bracketeer3.common.BracketsPair;
import bracketeer3.common.Hint;
import bracketeer3.common.IBracketeerProcessingContainer;
import bracketeer3.common.IHintConfiguration;
import bracketeer3.common.MutableBool;

/**
 * Adds the closing bracket hints and the {@code <>} pairs of a Java AST. The AST may be the editor's shared AST,
 * so the visitor only reads it. Items whose positions do not fit the document are skipped, not cancelled.
 */
public class ClosingBracketHintVisitor extends ASTVisitor {

    class ScopeInfo {
        public String _str;
        public int _offset;
        public ASTNode _statement;

        public ScopeInfo(final String str, final int offset, final ASTNode statement) {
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
    IBracketeerProcessingContainer _container;
    IHintConfiguration _hintConf;
    IDocument _doc;
    /**
     * One scope stack per method, lambda and initializer body (innermost on top), so that a body nested in a
     * loop neither sees nor clears the scopes of the code around it.
     */
    final Deque<Deque<ScopeInfo>> _scopeStacks;

    public ClosingBracketHintVisitor(final IBracketeerProcessingContainer container, final IDocument doc, final MutableBool cancelProcessing,
            final IHintConfiguration hintConf) {
        _cancelProcessing = cancelProcessing;
        _container = container;
        _doc = doc;
        _hintConf = hintConf;

        _scopeStacks = new ArrayDeque<>();
        _scopeStacks.push(new ArrayDeque<>());
    }

    /** The scope stack of the innermost method, lambda or initializer body. */
    private Deque<ScopeInfo> scopes() {
        return _scopeStacks.peek();
    }

    private void pushScope(final String str, final int offset, final ASTNode node) {
        scopes().push(new ScopeInfo(str, offset, node));
    }

    private void enterBody() {
        _scopeStacks.push(new ArrayDeque<>());
    }

    private void leaveBody() {
        if (_scopeStacks.size() > 1) {
            _scopeStacks.pop();
        }
    }

    private void removeFromStack(final ASTNode node) {
        final Deque<ScopeInfo> scopes = scopes();
        ScopeInfo scope = scopes.peek();
        if (scope != null && scope._statement instanceof SwitchCase && scope._statement.getParent() == node) {
            scopes.pop();
            scope = scopes.peek();
        }

        if (scope != null && scope._statement == node) {
            scopes.pop();
        } else if (Activator.DEBUG) {
            Activator.log("Lost track of scope. Expected:" + node + //$NON-NLS-1$
                    " but was:" + (scope == null ? null : scope._statement)); //$NON-NLS-1$
        }
    }

    /** Whether {@code start..end} is a non-empty range of characters inside the document. */
    private boolean isValidRange(final int start, final int end) {
        return 0 <= start && start <= end && end < _doc.getLength();
    }

    /** Adds the hint unless its positions do not fit the document. */
    private void addHint(final String type, final int startLoc, final int endLoc, final String txt) {
        if (!isValidRange(startLoc, endLoc)) {
            return;
        }
        try {
            _container.add(new Hint(type, startLoc, endLoc, txt));
        } catch (final BadLocationException e) {
            // skip this hint only
        }
    }

    /** Adds the pair unless its positions do not fit the document. */
    private void addPair(final int startLoc, final char open, final int endLoc, final char close) {
        if (!isValidRange(startLoc, endLoc)) {
            return;
        }
        try {
            _container.add(new BracketsPair(startLoc, open, endLoc, close));
        } catch (final BadLocationException e) {
            // skip this pair only
        }
    }

    private void addBrackets(final ParameterizedType node) {
        @SuppressWarnings("unchecked")
        final List<Type> args = node.typeArguments();
        if (args.isEmpty()) {
            return;
        }

        Type type = args.get(0);
        final int startLoc = type.getStartPosition() - 1;
        type = args.get(args.size() - 1);
        final int endLoc = type.getStartPosition() + type.getLength();
        addPair(startLoc, '<', endLoc, '>');

    }

    private void addBrackets(final List<TypeParameter> typeParameters) {
        if (typeParameters == null || typeParameters.isEmpty()) {
            return;
        }

        TypeParameter type = typeParameters.get(0);
        final int startLoc = type.getStartPosition() - 1;
        type = typeParameters.get(typeParameters.size() - 1);
        final int endLoc = type.getStartPosition() + type.getLength();
        addPair(startLoc, '<', endLoc, '>');
    }

    @Override
    public boolean visit(final ParameterizedType node) {
        addBrackets(node);
        return shouldContinue();
    }

    @Override
    public boolean visit(final SwitchCase node) {
        /* TODO: specific params: don't show the switch part (only the case argument) */

        try {
            final ASTNode parent = node.getParent();
            final Deque<ScopeInfo> scopes = scopes();
            ScopeInfo scope = scopes.peek();
            if (scope != null && scope._statement instanceof SwitchCase && scope._statement.getParent() == parent) {
                scopes.pop();
                scope = scopes.peek();
            }

            if (scope == null || scope._statement != parent) {
                throw new ScopeTraceException("Lost track of stack (in case), found:" + (scope == null ? null : scope._statement)); //$NON-NLS-1$
            }

            String hint = ""; //$NON-NLS-1$
            if (node.isDefault()) {
                hint = "default"; //$NON-NLS-1$
            } else {
                // expressions() replaces the deprecated getExpression() and covers "case A, B ->"
                final StringJoiner labels = new StringJoiner(", "); //$NON-NLS-1$
                for (final Object expr : node.expressions()) {
                    labels.add(String.valueOf(expr));
                }
                hint = "case: " + labels; //$NON-NLS-1$
            }

            final int startLoc = node.getStartPosition();
            pushScope(scope._str + " - " + hint, startLoc, node); //$NON-NLS-1$
        } catch (final ScopeTraceException e) {
            if (Activator.DEBUG) {
                Activator.log(e);
            }
        }

        return shouldContinue();
    }

    @Override
    public boolean visit(final DoStatement node) {
        String hint = GetNodeText(node.getExpression());
        final int startLoc = node.getStartPosition();
        hint = "do_while( " + hint + " )"; //$NON-NLS-1$ //$NON-NLS-2$
        pushScope(hint, startLoc, node);
        return shouldContinue();
    }

    @Override
    public void endVisit(final DoStatement node) {
        removeFromStack(node);
        super.endVisit(node);
    }

    @Override
    public boolean visit(final BreakStatement node) {
        // ignoring break with labels on them
        if (node.getLabel() == null) {
            addBreakHint(node, findScope(node, false));
        }
        return shouldContinue();
    }

    @Override
    public boolean visit(final ContinueStatement node) {
        // ignoring continue with labels on them
        if (node.getLabel() == null) {
            addBreakHint(node, findScope(node, true));
        }
        return shouldContinue();
    }

    private static boolean isLoop(final ASTNode node) {
        return node instanceof ForStatement || node instanceof EnhancedForStatement || node instanceof WhileStatement
                || node instanceof DoStatement;
    }

    /**
     * The scope a break or continue leaves: the innermost loop, or for a break also the innermost case of a switch
     * statement. Null if there is none.
     */
    private ScopeInfo findScope(final Statement node, final boolean isContinue) {
        for (final ScopeInfo scope : scopes()) {
            if (isLoop(scope._statement)) {
                return scope;
            }
            if (!isContinue && scope._statement instanceof SwitchCase && scope._statement.getParent() instanceof SwitchStatement) {
                return scope;
            }
        }
        if (Activator.DEBUG) {
            Activator.log("break/continue without scope: " + node); //$NON-NLS-1$
        }
        return null;
    }

    private void addBreakHint(final Statement node, final ScopeInfo scope) {
        if (scope == null) {
            return;
        }

        final String hintType;
        if (scope._statement instanceof ForStatement) {
            hintType = "break-for"; //$NON-NLS-1$
        } else if (scope._statement instanceof EnhancedForStatement) {
            hintType = "break-foreach"; //$NON-NLS-1$
        } else if (scope._statement instanceof WhileStatement) {
            hintType = "break-while"; //$NON-NLS-1$
        } else if (scope._statement instanceof DoStatement) {
            hintType = "break-do"; //$NON-NLS-1$
        } else {
            hintType = "break-case"; //$NON-NLS-1$
        }

        final int endLoc = node.getStartPosition() + node.getLength() - 1;
        addHint(hintType, scope._offset, endLoc, scope._str);
    }

    @SuppressWarnings("unchecked")
    @Override
    public boolean visit(final TypeDeclaration node) {
        final String hint = node.getName().getIdentifier();
        final int startLoc = node.getName().getStartPosition();
        final int endLoc = node.getStartPosition() + node.getLength() - 1;
        addHint("type", startLoc, endLoc, hint); //$NON-NLS-1$
        addBrackets(node.typeParameters());
        return shouldContinue();
    }

    @Override
    public boolean visit(final MethodDeclaration node) {
        // a method body has its own scopes; the ones around it (a loop around a local class) come back at endVisit
        enterBody();

        final StringBuilder hint = new StringBuilder();
        hint.append(node.getName().getIdentifier());
        /* TODO: specific params: exclude function parameters (show only the name) */
        hint.append("( "); //$NON-NLS-1$
        for (@SuppressWarnings("rawtypes")
        final Iterator iterator = node.parameters().iterator(); iterator.hasNext();) {
            final SingleVariableDeclaration param = (SingleVariableDeclaration) iterator.next();
            hint.append(param.getName());
            if (iterator.hasNext()) {
                hint.append(", "); //$NON-NLS-1$
            }
        }
        hint.append(" )"); //$NON-NLS-1$
        final int startLoc = node.getName().getStartPosition();
        final int endLoc = node.getStartPosition() + node.getLength() - 1;
        addHint("function", startLoc, endLoc, hint.toString()); //$NON-NLS-1$
        return shouldContinue();
    }

    @Override
    public void endVisit(final MethodDeclaration node) {
        leaveBody();
        super.endVisit(node);
    }

    @Override
    public boolean visit(final LambdaExpression node) {
        enterBody();
        return shouldContinue();
    }

    @Override
    public void endVisit(final LambdaExpression node) {
        leaveBody();
        super.endVisit(node);
    }

    @Override
    public boolean visit(final Initializer node) {
        enterBody();
        return shouldContinue();
    }

    @Override
    public void endVisit(final Initializer node) {
        leaveBody();
        super.endVisit(node);
    }

    @Override
    public boolean visit(final ForStatement node) {
        /* TODO: specific params: show also initializer && increment expressions */
        String hint = GetNodeText(node.getExpression());
        hint = "for( " + hint + " )"; //$NON-NLS-1$ //$NON-NLS-2$
        final int startLoc = node.getStartPosition();
        final int endLoc = startLoc + node.getLength() - 1;
        pushScope(hint, startLoc, node);
        addHint("for", startLoc, endLoc, hint); //$NON-NLS-1$
        return shouldContinue();
    }

    @Override
    public void endVisit(final ForStatement node) {
        removeFromStack(node);
        super.endVisit(node);
    }

    @Override
    public boolean visit(final EnhancedForStatement node) {
        /* TODO: specific params: put 2 checkboxes: the var name & the collection */
        String hint = GetNodeText(node.getExpression());
        final int startLoc = node.getStartPosition();
        final int endLoc = startLoc + node.getLength() - 1;
        hint = "foreach( " + hint + " )"; //$NON-NLS-1$ //$NON-NLS-2$
        pushScope(hint, startLoc, node);
        addHint("foreach", startLoc, endLoc, hint); //$NON-NLS-1$
        return shouldContinue();
    }

    @Override
    public void endVisit(final EnhancedForStatement node) {
        removeFromStack(node);
        super.endVisit(node);
    }

    @Override
    public boolean visit(final SwitchStatement node) {
        visitSwitch(node, node.getExpression());
        return shouldContinue();
    }

    @Override
    public void endVisit(final SwitchStatement node) {
        removeFromStack(node);
        super.endVisit(node);
    }

    @Override
    public boolean visit(final SwitchExpression node) {
        visitSwitch(node, node.getExpression());
        return shouldContinue();
    }

    @Override
    public void endVisit(final SwitchExpression node) {
        removeFromStack(node);
        super.endVisit(node);
    }

    private void visitSwitch(final ASTNode node, final ASTNode expression) {
        String hint = GetNodeText(expression);
        final int startLoc = node.getStartPosition();
        final int endLoc = startLoc + node.getLength() - 1;
        hint = "switch( " + hint + " )"; //$NON-NLS-1$ //$NON-NLS-2$
        pushScope(hint, startLoc, node);
        addHint("switch", startLoc, endLoc, hint); //$NON-NLS-1$
    }

    @Override
    public boolean visit(final WhileStatement node) {
        String hint = GetNodeText(node.getExpression());
        final int startLoc = node.getStartPosition();
        final int endLoc = startLoc + node.getLength() - 1;
        hint = "while( " + hint + " )"; //$NON-NLS-1$ //$NON-NLS-2$
        pushScope(hint, startLoc, node);
        addHint("while", startLoc, endLoc, hint); //$NON-NLS-1$
        return shouldContinue();
    }

    @Override
    public void endVisit(final WhileStatement node) {
        removeFromStack(node);
        super.endVisit(node);
    }

    @Override
    public boolean visit(final SynchronizedStatement node) {
        final String hint = GetNodeText(node.getExpression());
        final int startLoc = node.getStartPosition();
        final int endLoc = startLoc + node.getLength() - 1;
        addHint("synchronized", startLoc, endLoc, "synchronized( " + hint + " )"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        return shouldContinue();
    }

    @Override
    public boolean visit(final IfStatement node) {
        final Statement thenStmt = node.getThenStatement();
        final Statement elseStmt = node.getElseStatement();
        final String hint = GetNodeText(node.getExpression());

        boolean showIfHint = elseStmt == null;
        int endLoc = -1;

        try {

            if (!showIfHint) {

                if (_doc.getLineOfOffset(elseStmt.getStartPosition()) != _doc.getLineOfOffset(thenStmt.getStartPosition() + thenStmt.getLength())) {
                    showIfHint = true;
                }

                // if the else looks like this "} else {", then show the hint on the "{"
                if (!showIfHint && !(elseStmt instanceof IfStatement)) {
                    endLoc = elseStmt.getStartPosition();
                    showIfHint = true;
                }
            }

            if (showIfHint && !(thenStmt instanceof Block)) {
                showIfHint = false;
            }

            if (showIfHint) {
                if (endLoc == -1) {
                    endLoc = thenStmt.getStartPosition() + thenStmt.getLength() - 1;
                }
                final int startLoc = node.getStartPosition();
                addHint("if", startLoc, endLoc, "if( " + hint + " )"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
            }

            if (elseStmt != null && !(elseStmt instanceof IfStatement) && elseStmt instanceof Block) {
                endLoc = elseStmt.getStartPosition() + elseStmt.getLength() - 1;
                final int startLoc = elseStmt.getStartPosition();
                addHint("if", startLoc, endLoc, "else_of_if( " + hint + " )"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
            }

        } catch (final BadLocationException e) {
            // the positions of this if do not fit the document: skip its hints only
        }

        return shouldContinue();
    }

    private String GetNodeText(final ASTNode node) {
        if (node == null) {
            return ""; //$NON-NLS-1$
        }

        try {
            return _doc.get(node.getStartPosition(), node.getLength());
        } catch (final BadLocationException e) {
            return ""; //$NON-NLS-1$
        }
    }

    private boolean shouldContinue() {
        return !_cancelProcessing.get();
    }
}
