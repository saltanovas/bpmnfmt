package io.github.saltanovas.bpmnfmt.checks;

import java.util.ArrayList;
import java.util.List;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LineMap;
import com.sun.source.tree.Tree.Kind;

/**
 * Wants every condition on its own line once {@code &&} or {@code ||} joins more than a few. The formatter can't count
 * them, but it keeps the line breaks and lines the conditions up.
 */
@BugPattern(
    summary = "A long chain of conditions must have each condition on its own line",
    severity = SeverityLevel.ERROR
)
public final class ConditionPerLine extends BugChecker implements BugChecker.BinaryTreeMatcher {
    private static final long serialVersionUID = 1L;

    /** The most conditions that may share a line. */
    static final String MAX_ON_ONE_LINE = "ConditionPerLine:MaxOnOneLine";

    @Override
    public Description matchBinary(BinaryTree tree, VisitorState state) {
        Kind operator = tree.getKind();
        boolean isCondition = operator == Kind.CONDITIONAL_AND || operator == Kind.CONDITIONAL_OR;
        // The inner parts of a chain are checked with the whole chain.
        if (!isCondition || state.getPath().getParentPath().getLeaf().getKind() == operator) {
            return Description.NO_MATCH;
        }
        List<ExpressionTree> conditions = new ArrayList<>();
        collect(tree, operator, conditions);
        if (conditions.size() <= Setting.integer(state, MAX_ON_ONE_LINE)) {
            return Description.NO_MATCH;
        }
        LineMap lines = state.getPath().getCompilationUnit().getLineMap();
        for (int i = 1; i < conditions.size(); i++) {
            long previousEnd = lines.getLineNumber(state.getEndPosition(conditions.get(i - 1)));
            if (lines.getLineNumber(ASTHelpers.getStartPosition(conditions.get(i))) == previousEnd) {
                return buildDescription(tree).setMessage(
                    "Put each of these " + conditions.size()
                        + " conditions on its own line, then run ./mvnw spotless:apply"
                ).build();
            }
        }
        return Description.NO_MATCH;
    }

    /** The conditions in order; one in parentheses counts as one, and is checked on its own. */
    private static void collect(ExpressionTree tree, Kind operator, List<ExpressionTree> conditions) {
        if (tree instanceof BinaryTree binary && binary.getKind() == operator) {
            collect(binary.getLeftOperand(), operator, conditions);
            collect(binary.getRightOperand(), operator, conditions);
        } else {
            conditions.add(tree);
        }
    }
}
