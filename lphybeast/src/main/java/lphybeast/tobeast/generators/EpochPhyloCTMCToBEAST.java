package lphybeast.tobeast.generators;

import beast.base.core.BEASTInterface;
import beast.base.evolution.datatype.DataType;
import beast.base.evolution.datatype.UserDataType;
import beast.base.evolution.substitutionmodel.Frequencies;
import beast.base.evolution.substitutionmodel.SubstitutionModel;
import beast.base.inference.StateNode;
import beast.base.inference.parameter.RealParameter;
import beast.base.spec.domain.NonNegativeReal;
import beast.base.spec.evolution.sitemodel.SiteModel;
import beast.base.spec.inference.parameter.RealVectorParam;
import beastclassic.evolution.alignment.AlignmentFromTrait;
import beastclassic.evolution.likelihood.AncestralStateTreeLikelihood;
import beastclassic.evolution.substitutionmodel.SVSGeneralSubstitutionModel;
import beastclassic.evolution.substitutionmodel.SVSGeneralSubstitutionModelLogger;
// TODO restore once ABySS is on Maven Central: import abyss.substitutionmodel.ABySSubstitutionModel;
import beastlabs.evolution.substitutionmodel.EpochSubstitutionModel;
import lphy.base.evolution.likelihood.AbstractPhyloCTMC;
import lphy.base.evolution.likelihood.EpochPhyloCTMC;
import lphy.base.evolution.substitutionmodel.RateMatrix;
import lphy.base.evolution.tree.TimeTree;
import lphy.base.evolution.tree.TimeTreeNode;
import lphy.core.logger.LoggerUtils;
import lphy.core.model.Generator;
import lphy.core.model.RandomVariable;
import lphy.core.model.Value;
import lphybeast.BEASTContext;
import lphybeast.GeneratorToBEAST;
import lphybeast.tobeast.loggers.TraitTreeLogger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * LPhy {@link EpochPhyloCTMC} (a discrete trait whose rate matrix switches between Q1 and Q2 at given ages)
 * to BEAST: an {@link AncestralStateTreeLikelihood} on the trait alignment, whose site model holds a beastlabs
 * {@link EpochSubstitutionModel}.
 *
 * <ul>
 *   <li>model list: one entry per epoch, youngest first, the BEAST object of Q1 or Q2 (modelIndex, default
 *       alternating Q1, Q2, ...); repeated epochs reuse the same object, so they share their parameters</li>
 *   <li>epochDates: epochAges, as heights above the youngest tip</li>
 *   <li>relativeRates: the LPhy relativeRates (rate of Q2 relative to Q1), if given</li>
 *   <li>frequencies: the root frequencies (freq), which must be given and fixed (EpochSubstitutionModel uses its
 *       own frequencies at the root, it cannot take the equilibrium of the root epoch)</li>
 *   <li>clock: mu (and branchRates) as in {@link PhyloCTMCToBEAST}, with the up/down operator on clock and tree
 *       when both are estimated</li>
 * </ul>
 * Not supported: per-epoch epochRates (use relativeRates), siteRates, meanRate on Q1 / Q2.
 * The Q matrices are converted by their own mappers (e.g. abyss nonReversible -> ABySSubstitutionModel, which also
 * adds its equilibrium loggers); an SVSGeneralSubstitutionModel gets an SVSGeneralSubstitutionModelLogger here.
 * relativeRates needs a beast-labs build with that input (BEASTLabs 2.1.1).
 */
public class EpochPhyloCTMCToBEAST implements GeneratorToBEAST<EpochPhyloCTMC, AncestralStateTreeLikelihood> {

    private static final String LOCATION = "location";

    @Override
    public AncestralStateTreeLikelihood generatorToBEAST(EpochPhyloCTMC epochCTMC, BEASTInterface value, BEASTContext context) {
        if (!(value instanceof AlignmentFromTrait traitAlignment))
            throw new UnsupportedOperationException("EpochPhyloCTMC is only supported for a discrete trait " +
                    "(one site of a standard data type), but got " + value.getClass().getSimpleName() + " !");
        DataType userDataType = traitAlignment.getDataType();
        if (!(userDataType instanceof UserDataType))
            throw new IllegalArgumentException("Expect BEAST user defined datatype ! But find " + userDataType.getTypeDescription());
        if (epochCTMC.getEpochRates() != null)
            throw new UnsupportedOperationException(EpochPhyloCTMC.epochRatesParamName + " (one rate per epoch) has no BEAST " +
                    "equivalent: use " + EpochPhyloCTMC.relativeRatesParamName + " (the rate of Q2 relative to Q1) instead !");
        if (epochCTMC.getSiteRates() != null)
            throw new UnsupportedOperationException("Discrete traits will only have 1 site !");

        AncestralStateTreeLikelihood treeLikelihood = new AncestralStateTreeLikelihood();
        treeLikelihood.setInputValue("tag", LOCATION);
        treeLikelihood.setInputValue("data", traitAlignment);

        // tree, strict / relaxed clock, up/down operator
        PhyloCTMCToBEAST.constructTreeAndBranchRate(epochCTMC, treeLikelihood, context, false);

        EpochSubstitutionModel epochModel = createEpochSubstitutionModel(epochCTMC, traitAlignment, context, (UserDataType) userDataType);

        SiteModel siteModel = new SiteModel();
        siteModel.setInputValue("gammaCategoryCount", 1);
        siteModel.setInputValue("substModel", epochModel);
        siteModel.initAndValidate();
        siteModel.setID("geo." + siteModel);
        treeLikelihood.setInputValue("siteModel", siteModel);

        treeLikelihood.initAndValidate();
        treeLikelihood.setID(traitAlignment.getID() + ".treeLikelihood");

        context.addExtraLoggable(treeLikelihood);
        context.addExtraLogger(new TraitTreeLogger(treeLikelihood, context));
        return treeLikelihood;
    }

    private EpochSubstitutionModel createEpochSubstitutionModel(EpochPhyloCTMC epochCTMC, AlignmentFromTrait traitAlignment,
                                                                BEASTContext context, UserDataType userDataType) {
        SubstitutionModel[] q = {getSubstitutionModel(epochCTMC.getQ1(), context), getSubstitutionModel(epochCTMC.getQ2(), context)};

        // epoch boundaries: LPhy ages -> BEAST heights, which are measured from the youngest tip
        Value<Number[]> epochAges = epochCTMC.getEpochAges();
        if (epochAges instanceof RandomVariable)
            throw new UnsupportedOperationException(EpochPhyloCTMC.epochAgesParamName + " must be fixed, not random !");
        double youngest = youngestTipAge(epochCTMC.getTree().value());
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
        epochDates.setID(epochAges.getCanonicalId() == null ? traitAlignment.getID() + ".epochDates" : epochAges.getCanonicalId());

        // one model per epoch, youngest first
        int numEpochs = ages.length + 1;
        Integer[] modelIndex = epochCTMC.getModelIndex() == null ? null : epochCTMC.getModelIndex().value();
        List<SubstitutionModel> models = new ArrayList<>(numEpochs);
        for (int k = 0; k < numEpochs; k++)
            models.add(q[modelIndex == null ? k % 2 : modelIndex[k]]);

        // root frequencies: EpochSubstitutionModel extends the legacy SubstitutionModel.Base -> legacy Frequencies
        @SuppressWarnings("unchecked")
        Value<Double[]> rootFreq = (Value<Double[]>) epochCTMC.getParams().get(AbstractPhyloCTMC.rootFreqParamName);
        if (rootFreq == null)
            throw new UnsupportedOperationException("Give EpochPhyloCTMC fixed root frequencies (" + AbstractPhyloCTMC.rootFreqParamName +
                    "): BEAST's EpochSubstitutionModel uses its own frequencies at the root, not the equilibrium of the root epoch !");
        if (rootFreq instanceof RandomVariable)
            throw new UnsupportedOperationException("Estimated root frequencies are not supported for EpochPhyloCTMC: give fixed freq !");
        Double[] f = rootFreq.value();
        if (f.length != userDataType.getStateCount())
            throw new IllegalArgumentException("freq has " + f.length + " states, but the trait has " + userDataType.getStateCount() + " !");
        RealParameter freqParam = new RealParameter(f);
        freqParam.setInputValue("estimate", false);
        freqParam.initAndValidate();
        freqParam.setID(traitAlignment.getID() + ".rootFrequencies");
        Frequencies frequencies = new Frequencies();
        frequencies.setInputValue("frequencies", freqParam);
        frequencies.initAndValidate();
        frequencies.setID(traitAlignment.getID() + ".traitfreqs");

        EpochSubstitutionModel epochModel = new EpochSubstitutionModel();
        epochModel.setInputValue("model", models);
        epochModel.setInputValue("epochDates", epochDates);
        epochModel.setInputValue("frequencies", frequencies);

        Value<Number[]> relativeRates = epochCTMC.getRelativeRates();
        if (relativeRates != null) {
            BEASTInterface rr = context.getBEASTObject(relativeRates);
            if (rr == null)
                throw new IllegalArgumentException("No BEAST object for " + EpochPhyloCTMC.relativeRatesParamName + " !");
            if (!epochModel.getInputs().containsKey("relativeRates"))
                throw new UnsupportedOperationException("This beast-labs build has no relativeRates input in EpochSubstitutionModel: " +
                        "use BEASTLabs 2.1.1 or later !");
            // An ARRAY LITERAL, relativeRates=[seasonRatio], is a NEW deterministic Value: LPhyBEAST turns it into
            // a fixed parameter holding whatever value seasonRatio happened to have, so the sampled seasonRatio
            // drives nothing.  The chain then runs at a constant season ratio and seasonRatio's posterior comes
            // out EXACTLY equal to its prior -- silently, and with a perfectly healthy ESS.  Pass the random
            // variable itself: seasonRatio ~ Beta(alpha=7.0, beta=4.0, replicates=1); relativeRates=seasonRatio
            if (relativeRates.isRandom() && rr instanceof StateNode sn && !sn.isEstimatedInput.get())
                throw new IllegalArgumentException(EpochPhyloCTMC.relativeRatesParamName + " depends on a random " +
                        "variable but converts to a FIXED parameter (" + rr.getID() + " = " +
                        Arrays.toString(relativeRates.value()) + "), so nothing would estimate it.\n" +
                        "  An array literal does this, e.g. relativeRates=[seasonRatio].  Pass the random variable " +
                        "itself instead:\n" +
                        "    seasonRatio ~ Beta(alpha=7.0, beta=4.0, replicates=1);  ... relativeRates=seasonRatio");
            epochModel.setInputValue("relativeRates", rr);
        }

        epochModel.initAndValidate();
        epochModel.setID(traitAlignment.getID() + ".epochSubstModel");

        // SVS models need their own logger; ABySS models get theirs (equilibrium frequencies, detailed balance)
        // from the ABySS mappers; no other model is supported
        for (SubstitutionModel m : distinct(q)) {
            if (m instanceof SVSGeneralSubstitutionModel svs) {
                SVSGeneralSubstitutionModelLogger svsLogger = new SVSGeneralSubstitutionModelLogger();
                svsLogger.setInputValue("dataType", userDataType);
                svsLogger.setInputValue("model", m);
                svsLogger.initAndValidate();
                svsLogger.setID(svs.getID() + ".logger");
                context.addExtraLoggable(svsLogger);
            } else if (!"abyss.substitutionmodel.ABySSubstitutionModel".equals(m.getClass().getName())) {
                throw new UnsupportedOperationException("Epoch rate matrix " + ((BEASTInterface) m).getID() + " is a " + m.getClass().getName() +
                        ": only beast-classic SVSGeneralSubstitutionModel and ABySS ABySSubstitutionModel are supported !");
            }
        }
        return epochModel;
    }

    private static SubstitutionModel getSubstitutionModel(Value<Double[][]> q, BEASTContext context) {
        Generator generator = q.getGenerator();
        if (!(generator instanceof RateMatrix rateMatrix))
            throw new IllegalArgumentException("BEAST2 only supports Q matrices constructed by a RateMatrix function, " +
                    "but " + q.getCanonicalId() + " is not !");
        if (rateMatrix.getMeanRate() != null)
            throw new UnsupportedOperationException("meanRate on an epoch rate matrix is not supported: " +
                    "use mu for the overall rate and relativeRates for Q2 !");
        BEASTInterface beastQ = context.getBEASTObject(generator);
        if (!(beastQ instanceof SubstitutionModel substitutionModel))
            throw new IllegalArgumentException("No BEAST substitution model for " + q.getCanonicalId() + " !");
        return substitutionModel;
    }

    private static List<SubstitutionModel> distinct(SubstitutionModel[] q) {
        return q[0] == q[1] ? List.of(q[0]) : Arrays.asList(q);
    }

    private static double youngestTipAge(TimeTree tree) {
        double min = Double.POSITIVE_INFINITY;
        for (TimeTreeNode leaf : tree.getLeafNodes())
            min = Math.min(min, leaf.getAge());
        return min;
    }

    @Override
    public Class<EpochPhyloCTMC> getGeneratorClass() {
        return EpochPhyloCTMC.class;
    }

    @Override
    public Class<AncestralStateTreeLikelihood> getBEASTClass() {
        return AncestralStateTreeLikelihood.class;
    }
}
