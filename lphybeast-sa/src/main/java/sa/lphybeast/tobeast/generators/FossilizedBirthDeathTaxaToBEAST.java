package sa.lphybeast.tobeast.generators;

import beast.base.core.BEASTInterface;
import beast.base.evolution.tree.TreeInterface;
import beast.base.spec.domain.UnitInterval;
import beast.base.spec.inference.parameter.RealScalarParam;
import lphy.base.evolution.Taxa;
import lphy.base.evolution.birthdeath.FossilizedBirthDeathTaxa;
import lphy.base.evolution.tree.TimeTree;
import lphy.core.model.Value;
import lphy.core.parser.graphicalmodel.GraphicalModelUtils;
import lphybeast.BEASTContext;
import lphybeast.GeneratorToBEAST;
import sa.evolution.speciation.SABirthDeathTaxaModel;

/**
 * {@link FossilizedBirthDeathTaxa} of LPhy, the law of the taxa of the fossilized birth-death process
 * given the origin, as {@link SABirthDeathTaxaModel}: the density of the number of taxa and their
 * ages. BEAST has the taxa as the tips of a tree, so the distribution is on the tree generated on
 * these taxa; with the taxa as data it is a likelihood of them, a function of the rates only.
 */
public class FossilizedBirthDeathTaxaToBEAST implements GeneratorToBEAST<FossilizedBirthDeathTaxa, SABirthDeathTaxaModel> {

    @Override
    public SABirthDeathTaxaModel generatorToBEAST(FossilizedBirthDeathTaxa generator, BEASTInterface value, BEASTContext context) {
        SABirthDeathTaxaModel model = new SABirthDeathTaxaModel();
        model.setInputValue("birthRate", context.getAsRealScalar(generator.getBirthRate()));
        model.setInputValue("deathRate", context.getAsRealScalar(generator.getDeathRate()));
        model.setInputValue("rho", context.getAsRealScalar(generator.getRho()));
        model.setInputValue("samplingRate", context.getAsRealScalar(generator.getPsi()));
        model.setInputValue("removalProbability", new RealScalarParam<>(0.0, UnitInterval.INSTANCE));
        model.setInputValue("origin", context.getAsRealScalar(generator.getOriginAge()));
        model.setInputValue("tree", treeOn(generator, context));
        model.initAndValidate();
        model.setID("FossilizedBirthDeathTaxa");
        return model;
    }

    /** The BEAST tree whose taxa are the ones this generator gives: the tree generated with them as its taxa. */
    private static TreeInterface treeOn(FossilizedBirthDeathTaxa generator, BEASTContext context) {
        String taxaId = null;
        for (Value<?> value : GraphicalModelUtils.getAllValuesFromSinks(context.getParserDictionary())) {
            if (value.getGenerator() == generator) taxaId = value.getId();
        }
        if (taxaId == null) throw new IllegalArgumentException("The taxa of " + generator.getName() + " have no name.");
        for (Value<?> value : GraphicalModelUtils.getAllValuesFromSinks(context.getParserDictionary())) {
            if (!(value.value() instanceof TimeTree) || value.getGenerator() == null) continue;
            for (Object param : value.getGenerator().getParams().values()) {
                if (param instanceof Value<?> input && input.value() instanceof Taxa && taxaId.equals(input.getId())) {
                    BEASTInterface tree = context.getBEASTObject(value);
                    if (tree instanceof TreeInterface beastTree) return beastTree;
                }
            }
        }
        throw new IllegalArgumentException("No tree is generated on the taxa " + taxaId
                + ": a law of the taxa is a distribution of the ages of the tips of a tree.");
    }

    @Override
    public Class<FossilizedBirthDeathTaxa> getGeneratorClass() {
        return FossilizedBirthDeathTaxa.class;
    }

    @Override
    public Class<SABirthDeathTaxaModel> getBEASTClass() {
        return SABirthDeathTaxaModel.class;
    }
}
