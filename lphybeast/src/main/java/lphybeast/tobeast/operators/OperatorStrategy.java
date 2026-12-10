package lphybeast.tobeast.operators;

import beast.base.inference.Operator;

import java.util.List;

/**
 * Defines a family of parameter operators
 * which will create in {@link DefaultOperatorStrategy}.
 * @author Walter Xie
 */
public interface OperatorStrategy {

    /*
     * Starting values of the scaleFactor of scale and up-down operators.
     *
     * The BEAST 2.8 operators (ScaleOperator, ScaleTreeOperator, UpDownOperator) multiply by
     * exp(scaleFactor * draw from the kernel), so a LARGER scaleFactor is a bolder move. The BEAST 2.7 operators
     * multiplied by a factor between scaleFactor and 1/scaleFactor, so there a value nearer 0 was bolder.
     * The 2.7 starting values (0.75, and 0.9 for up-down) are therefore far too bold on the 2.8 scale and
     * most early proposals are rejected until tuning has brought them down. The values below are the 2.7
     * values converted by -log (0.75 -> 0.3, 0.9 -> 0.1); a whole-tree scale uses 0.1 as BEAUti 2.8 does.
     */
    /** scale of one parameter, or of the root height */
    double SCALE_FACTOR = 0.3;
    /** scale of all node heights of a tree */
    double TREE_SCALE_FACTOR = 0.1;
    /** up-down move of parameters and trees together */
    double UP_DOWN_SCALE_FACTOR = 0.1;


    /**
     * create the operators for that states retrieved by {@link lphybeast.BEASTContext}
     * @return
     */
    List<Operator> createOperators();

}
