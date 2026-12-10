package lphybeast.tobeast.generators;

import beast.base.core.BEASTInterface;
import beast.base.evolution.substitutionmodel.Frequencies;
import beast.base.evolution.substitutionmodel.SubstitutionModel;
import beast.base.inference.StateNode;
import beast.base.inference.parameter.RealParameter;
import beast.base.spec.domain.NonNegativeReal;
import beast.base.spec.inference.parameter.RealVectorParam;
import beastlabs.evolution.substitutionmodel.EpochSubstitutionModel;
import lphy.base.evolution.likelihood.AbstractPhyloCTMC;
import lphy.base.evolution.likelihood.PhyloCTMC;
import lphy.base.evolution.substitutionmodel.EpochRateMatrix;
import lphy.base.evolution.substitutionmodel.EpochRateModel;
import lphy.base.evolution.substitutionmodel.RateMatrix;
import lphy.base.evolution.tree.TimeTree;
import lphy.base.evolution.tree.TimeTreeNode;
import lphy.core.logger.LoggerUtils;
import lphy.core.model.Generator;
import lphy.core.model.Value;
import lphy.core.vectorization.array.ArrayFunction;
import lphybeast.BEASTContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Builds the beastlabs {@link EpochSubstitutionModel} for a PhyloCTMC whose Q is an LPhy epoch rate model:
 * <pre>
 * Q_epoch = epochRateMatrix(Q=[Q_summer, Q_winter], epochAges=epochAges, relativeRates=ρ);
 * D ~ PhyloCTMC(tree=ψ, Q=Q_epoch, freq=π_root, ...);
 * </pre>
 * Built here rather than by a mapper of {@link EpochRateMatrix}, because it needs the tree (epoch ages become
 * heights above the youngest tip) and the root frequencies of the PhyloCTMC.
 * <ul>
 *   <li>model list: one entry per epoch, youngest first, the BEAST object of Q[modelIndex[k]] (default cycling
 *       Q[0], Q[1], ..., Q[K-1], Q[0], ...); repeated epochs reuse the same object, so they share their parameters</li>
 *   <li>epochDates: epochAges, as heights above the youngest tip</li>
 *   <li>relativeRates: the LPhy relativeRates (rates of Q[1..K-1] relative to Q[0]), if given. BEAST measures them
 *       relative to the first model to appear, youngest epoch first, so the matrices must first appear in the
 *       order Q[0], Q[1], ..., Q[K-1]</li>
 *   <li>frequencies: the root frequencies (freq of the PhyloCTMC), which must be given and fixed
 *       (EpochSubstitutionModel uses its own frequencies at the root, not the equilibrium of the root epoch)</li>
 * </ul>
 * Q of epochRateMatrix must be an array literal of rate matrices, e.g. Q=[Q_summer, Q_winter], each converted by
 * its own mapper. Not supported: per-epoch epochRates (use relativeRates), meanRate on the Q matrices.
 * relativeRates needs a beast-labs build with that input (BEASTLabs 2.1.1).
 */
public final class EpochSubstitutionModelBuilder {

    private EpochSubstitutionModelBuilder() {
    }

    /**
     * @return the EpochSubstitutionModel of the PhyloCTMC's epoch rate model, built once per LPhy epoch value.
     */
    public static EpochSubstitutionModel build(PhyloCTMC phyloCTMC, BEASTContext context) {
        Value<EpochRateModel> epochQ = phyloCTMC.getEpochQValue();
        if (epochQ == null)
            throw new IllegalArgumentException("Q of this PhyloCTMC is not an epoch rate model !");
        if (!(epochQ.getGenerator() instanceof EpochRateMatrix epochRateMatrix))
            throw new IllegalArgumentException("BEAST2 only supports epoch rate models created by epochRateMatrix !");
        if (epochRateMatrix.getEpochRates() != null)
            throw new UnsupportedOperationException(EpochRateMatrix.epochRatesParamName + " (one rate per epoch) has no BEAST " +
                    "equivalent: use " + EpochRateMatrix.relativeRatesParamName + " (the rates of Q[1..K-1] relative to Q[0]) instead !");

        String id = epochQ.getCanonicalId() != null ? epochQ.getCanonicalId() : "epochSubstModel";
        SubstitutionModel[] q = getSubstitutionModels(epochRateMatrix.getQ(), context);

        // epoch boundaries: LPhy ages -> BEAST heights, which are measured from the youngest tip
        Value<Number[]> epochAges = epochRateMatrix.getEpochAges();
        // isRandom(), not instanceof RandomVariable: a value computed from a random variable is random too
        if (epochAges.isRandom())
            throw new UnsupportedOperationException(EpochRateMatrix.epochAgesParamName + " must be fixed, not random !");
        double youngest = youngestTipAge(phyloCTMC.getTree().value());
        if (youngest != 0)
            LoggerUtils.log.info("The youngest tip has age " + youngest + ": epoch dates are shifted by it to BEAST heights.");
        Number[] ages = epochAges.value();
        double[] heights = new double[ages.length];
        for (int i = 0; i < ages.length; i++) {
            heights[i] = ages[i].doubleValue() - youngest;
            if (heights[i] <= 0)
                throw new IllegalArgumentException("Epoch age " + ages[i] + " is not older than the youngest tip (age " + youngest + ") !");
        }
        RealVectorParam<NonNegativeReal> epochDates = new RealVectorParam<>(heights, NonNegativeReal.INSTANCE);
        epochDates.setInputValue("estimate", false);
        epochDates.initAndValidate();
        epochDates.setID(epochAges.getCanonicalId() == null ? id + ".epochDates" : epochAges.getCanonicalId());

        // one model per epoch, youngest first
        int numEpochs = ages.length + 1;
        Integer[] modelIndex = epochRateMatrix.getModelIndex() == null ? null : epochRateMatrix.getModelIndex().value();
        List<SubstitutionModel> models = new ArrayList<>(numEpochs);
        for (int k = 0; k < numEpochs; k++)
            models.add(q[modelIndex == null ? k % q.length : modelIndex[k]]);

        // root frequencies: EpochSubstitutionModel extends the legacy SubstitutionModel.Base -> legacy Frequencies
        @SuppressWarnings("unchecked")
        Value<Double[]> rootFreq = (Value<Double[]>) phyloCTMC.getParams().get(AbstractPhyloCTMC.rootFreqParamName);
        if (rootFreq == null)
            throw new UnsupportedOperationException("Give the PhyloCTMC fixed root frequencies (" + AbstractPhyloCTMC.rootFreqParamName +
                    ") with an epoch Q: BEAST's EpochSubstitutionModel uses its own frequencies at the root, " +
                    "not the equilibrium of the root epoch !");
        if (rootFreq.isRandom())
            throw new UnsupportedOperationException("Estimated root frequencies are not supported with an epoch Q: give fixed freq !");
        Double[] f = rootFreq.value();
        // as EpochSubstitutionModel checks it: getStateCount() is 0 for some models, e.g. JukesCantor
        int numStates = q[0].getFrequencies().length;
        if (f.length != numStates)
            throw new IllegalArgumentException("freq has " + f.length + " states, but the rate matrices have " + numStates + " !");

        // the same epoch value already used by another PhyloCTMC with the same epoch heights and root frequencies:
        // share its model. Different root frequencies (or youngest tip) need their own model, sharing the matrices.
        // Not context.getBEASTObject(epochQ): for an unmapped value it reads "name_suffix" as a vector element.
        for (var entry : context.getBEASTToLPHYMap().entrySet())
            if (entry.getValue() == epochQ && entry.getKey() instanceof EpochSubstitutionModel built &&
                    Arrays.equals(built.m_epochDates.get().getValues(), heights) &&
                    Arrays.equals(built.getFrequencies(), Arrays.stream(f).mapToDouble(Double::doubleValue).toArray()))
                return built;
        RealParameter freqParam = new RealParameter(f);
        freqParam.setInputValue("estimate", false);
        freqParam.initAndValidate();
        freqParam.setID(id + ".rootFrequencies");
        Frequencies frequencies = new Frequencies();
        frequencies.setInputValue("frequencies", freqParam);
        frequencies.initAndValidate();
        frequencies.setID(id + ".rootfreqs");

        EpochSubstitutionModel epochModel = new EpochSubstitutionModel();
        epochModel.setInputValue("model", models);
        epochModel.setInputValue("epochDates", epochDates);
        epochModel.setInputValue("frequencies", frequencies);

        Value<Number[]> relativeRates = epochRateMatrix.getRelativeRates();
        if (relativeRates != null) {
            BEASTInterface rr = context.getBEASTObject(relativeRates);
            if (rr == null)
                throw new IllegalArgumentException("No BEAST object for " + EpochRateMatrix.relativeRatesParamName + " !");
            if (!epochModel.getInputs().containsKey("relativeRates"))
                throw new UnsupportedOperationException("This beast-labs build has no relativeRates input in EpochSubstitutionModel: " +
                        "use BEASTLabs 2.1.1 or later !");
            // An ARRAY LITERAL, relativeRates=[seasonRatio], is a NEW deterministic Value: LPhyBEAST turns it into
            // a fixed parameter holding whatever value seasonRatio happened to have, so the sampled seasonRatio
            // drives nothing.  The chain then runs at a constant season ratio and seasonRatio's posterior comes
            // out EXACTLY equal to its prior -- silently, and with a perfectly healthy ESS.  Pass the random
            // variable itself: seasonRatio ~ Beta(alpha=7.0, beta=4.0, replicates=1); relativeRates=seasonRatio
            if (relativeRates.isRandom() && rr instanceof StateNode sn && !sn.isEstimatedInput.get())
                throw new IllegalArgumentException(EpochRateMatrix.relativeRatesParamName + " depends on a random " +
                        "variable but converts to a FIXED parameter (" + rr.getID() + " = " +
                        Arrays.toString(relativeRates.value()) + "), so nothing would estimate it.\n" +
                        "  An array literal does this, e.g. relativeRates=[seasonRatio].  Pass the random variable " +
                        "itself instead:\n" +
                        "    seasonRatio ~ Beta(alpha=7.0, beta=4.0, replicates=1);  ... relativeRates=seasonRatio");
            checkReferenceOrder(q, models);
            epochModel.setInputValue("relativeRates", rr);
        }

        epochModel.initAndValidate();
        epochModel.setID(id);
        context.putBEASTObject(epochQ, epochModel);
        return epochModel;
    }

    /** the distinct rate matrices of the epochs, in order of first appearance (youngest epoch first) */
    public static List<SubstitutionModel> distinctModels(EpochSubstitutionModel epochModel) {
        return distinct(epochModel.m_models.get());
    }

    /** the BEAST substitution model of each matrix in Q, which must be an array literal [Q_a, Q_b, ...] */
    private static SubstitutionModel[] getSubstitutionModels(Value<Double[][][]> qArray, BEASTContext context) {
        if (!(qArray.getGenerator() instanceof ArrayFunction<?> arrayFunction))
            throw new IllegalArgumentException(EpochRateMatrix.QParamName + " of epochRateMatrix must be an array of rate matrices, " +
                    "e.g. Q=[Q_summer, Q_winter], but " + (qArray.getCanonicalId() == null ? "it" : qArray.getCanonicalId()) +
                    " is not created by an array literal !");
        Value<?>[] qs = arrayFunction.getValues();
        SubstitutionModel[] models = new SubstitutionModel[qs.length];
        for (int j = 0; j < qs.length; j++)
            models[j] = getSubstitutionModel(qs[j], context);
        return models;
    }

    private static SubstitutionModel getSubstitutionModel(Value<?> q, BEASTContext context) {
        Generator generator = q.getGenerator();
        if (!(generator instanceof RateMatrix rateMatrix))
            throw new IllegalArgumentException("BEAST2 only supports Q matrices constructed by a RateMatrix function, " +
                    "but " + q.getCanonicalId() + " is not !");
        if (rateMatrix.getMeanRate() != null)
            throw new UnsupportedOperationException("meanRate on an epoch rate matrix is not supported: " +
                    "use mu for the overall rate and relativeRates for Q[1..K-1] !");
        BEASTInterface beastQ = context.getBEASTObject(generator);
        if (!(beastQ instanceof SubstitutionModel substitutionModel))
            throw new IllegalArgumentException("No BEAST substitution model for " + q.getCanonicalId() + " !");
        return substitutionModel;
    }

    /**
     * BEAST EpochSubstitutionModel takes relativeRates relative to the first distinct model in its list (youngest
     * epoch first), LPhy relative to Q[0]: they agree only if the distinct models first appear as Q[0], Q[1], ...
     */
    private static void checkReferenceOrder(SubstitutionModel[] q, List<SubstitutionModel> models) {
        List<SubstitutionModel> firstAppearance = distinct(models);
        boolean ok = firstAppearance.size() == q.length;
        for (int j = 0; ok && j < q.length; j++)
            ok = firstAppearance.get(j) == q[j];
        if (!ok)
            throw new IllegalArgumentException("With " + EpochRateMatrix.relativeRatesParamName + ", the " + q.length +
                    " matrices in " + EpochRateMatrix.QParamName + " must be distinct and first used in the order Q[0], Q[1], ... " +
                    "(youngest epoch first), because BEAST measures relativeRates against the model of the youngest epoch. " +
                    "Reorder " + EpochRateMatrix.QParamName + " (and " + EpochRateMatrix.modelIndexParamName + ") to match !");
    }

    /** distinct models by identity, in order of first appearance */
    private static List<SubstitutionModel> distinct(List<SubstitutionModel> models) {
        List<SubstitutionModel> distinct = new ArrayList<>();
        for (SubstitutionModel m : models) {
            boolean seen = false;
            for (SubstitutionModel d : distinct) seen |= d == m;
            if (!seen) distinct.add(m);
        }
        return distinct;
    }

    private static double youngestTipAge(TimeTree tree) {
        double min = Double.POSITIVE_INFINITY;
        for (TimeTreeNode leaf : tree.getLeafNodes())
            min = Math.min(min, leaf.getAge());
        return min;
    }
}
