package sa.lphybeast.tobeast.generators;

import beast.base.core.BEASTInterface;
import beast.base.spec.domain.UnitInterval;
import beast.base.spec.inference.parameter.RealScalarParam;
import lphy.base.evolution.birthdeath.FossilizedBirthDeathTree;
import lphybeast.BEASTContext;
import lphybeast.GeneratorToBEAST;
import sa.evolution.speciation.SABirthDeathModel;

/**
 * {@link FossilizedBirthDeathTree} of LPhy, the tree of the fossilized birth-death process given the
 * taxa, their ages and the origin, as {@link SABirthDeathModel} with conditionOnFossilAges: the
 * density of the tree given the taxa and their ages. The origin is the one the generator is given.
 */
public class FossilizedBirthDeathTreeToBEAST implements GeneratorToBEAST<FossilizedBirthDeathTree, SABirthDeathModel> {

    @Override
    public SABirthDeathModel generatorToBEAST(FossilizedBirthDeathTree generator, BEASTInterface tree, BEASTContext context) {
        SABirthDeathModel model = new SABirthDeathModel();
        model.setInputValue("birthRate", context.getAsRealScalar(generator.getBirthRate()));
        model.setInputValue("deathRate", context.getAsRealScalar(generator.getDeathRate()));
        model.setInputValue("rho", context.getAsRealScalar(generator.getRho()));
        model.setInputValue("samplingRate", context.getAsRealScalar(generator.getPsi()));
        model.setInputValue("removalProbability", new RealScalarParam<>(0.0, UnitInterval.INSTANCE));
        model.setInputValue("origin", context.getAsRealScalar(generator.getOriginAge()));
        model.setInputValue("tree", tree);
        model.setInputValue("conditionOnFossilAges", true);
        model.setInputValue("conditionOnSampling", false);
        model.initAndValidate();
        model.setID("FossilizedBirthDeathTree");
        return model;
    }

    @Override
    public Class<FossilizedBirthDeathTree> getGeneratorClass() {
        return FossilizedBirthDeathTree.class;
    }

    @Override
    public Class<SABirthDeathModel> getBEASTClass() {
        return SABirthDeathModel.class;
    }
}
