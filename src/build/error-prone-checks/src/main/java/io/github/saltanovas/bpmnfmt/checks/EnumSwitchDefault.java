package io.github.saltanovas.bpmnfmt.checks;

import java.util.List;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.type.DeclaredType;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.sun.source.tree.CaseTree;
import com.sun.source.tree.DefaultCaseLabelTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.SwitchExpressionTree;
import com.sun.source.tree.SwitchTree;

/**
 * Refuses {@code default} in a switch over a small enum, so that a new constant doesn't compile until every switch
 * handles it. Listing every constant of a big enum would be noise, so there a {@code default} is fine.
 */
@BugPattern(
    summary = "A switch over a small enum must list every constant instead of using default",
    severity = SeverityLevel.ERROR
)
public final class EnumSwitchDefault extends BugChecker
    implements
        BugChecker.SwitchTreeMatcher,
        BugChecker.SwitchExpressionTreeMatcher {
    private static final long serialVersionUID = 1L;

    /** The most constants an enum can have for its switches to have to list them all. */
    static final String MAX_CONSTANTS = "EnumSwitchDefault:MaxConstants";

    @Override
    public Description matchSwitch(SwitchTree tree, VisitorState state) {
        return check(tree.getExpression(), tree.getCases(), state);
    }

    @Override
    public Description matchSwitchExpression(SwitchExpressionTree tree, VisitorState state) {
        return check(tree.getExpression(), tree.getCases(), state);
    }

    private Description check(ExpressionTree selector, List<? extends CaseTree> cases, VisitorState state) {
        if (!(ASTHelpers.getType(selector) instanceof DeclaredType type)) {
            return Description.NO_MATCH;
        }
        Element element = type.asElement();
        if (element.getKind() != ElementKind.ENUM) {
            return Description.NO_MATCH;
        }
        long constants = element.getEnclosedElements()
            .stream()
            .filter(member -> member.getKind() == ElementKind.ENUM_CONSTANT)
            .count();
        if (constants > Setting.integer(state, MAX_CONSTANTS)) {
            return Description.NO_MATCH;
        }
        for (CaseTree branch : cases) {
            // Also finds "case null, default".
            if (branch.getLabels().stream().anyMatch(DefaultCaseLabelTree.class::isInstance)) {
                return buildDescription(branch).setMessage(
                    element.getSimpleName() + " has only " + constants
                        + " constants: list them all instead of using default, "
                        + "so that a new one doesn't compile until it is handled"
                ).build();
            }
        }
        return Description.NO_MATCH;
    }
}
