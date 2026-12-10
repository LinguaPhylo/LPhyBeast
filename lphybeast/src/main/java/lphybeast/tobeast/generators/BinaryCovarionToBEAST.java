package lphybeast.tobeast.generators;

import beast.base.core.BEASTInterface;
import beast.base.spec.evolution.substitutionmodel.BinaryCovarion;
import lphy.core.model.Value;
import lphybeast.BEASTContext;
import lphybeast.GeneratorToBEAST;

import beast.base.spec.inference.parameter.SimplexParam;
import beast.base.spec.type.Simplex;

import java.util.Arrays;
import java.util.Set;

import static lphy.base.evolution.substitutionmodel.BinaryCovarion.*;

public class BinaryCovarionToBEAST implements GeneratorToBEAST<lphy.base.evolution.substitutionmodel.BinaryCovarion, BinaryCovarion> {
    @Override
    public BinaryCovarion generatorToBEAST(
            lphy.base.evolution.substitutionmodel.BinaryCovarion binaryCovarion, BEASTInterface value, BEASTContext context) {

        BinaryCovarion beastBinaryCovarion = new BinaryCovarion();

        beastBinaryCovarion.setInputValue("alpha", context.getBEASTObject(binaryCovarion.getParams().get(AlphaParamName)));
        beastBinaryCovarion.setInputValue("switchRate", context.getBEASTObject(binaryCovarion.getParams().get(SwitchRateParamName)));
        beastBinaryCovarion.setInputValue("vfrequencies", toSimplex(binaryCovarion.getParams().get(vfreqParamName), context));
        beastBinaryCovarion.setInputValue("hfrequencies", toSimplex(binaryCovarion.getParams().get(hfreqParamName), context));

        beastBinaryCovarion.initAndValidate();
        return beastBinaryCovarion;
    }

    // BEAST needs a Simplex; a fixed array like [0.2, 0.8] maps to a RealVectorParam
    private static Simplex toSimplex(Value<Number[]> freq, BEASTContext context) {
        if (context.getBEASTObject(freq) instanceof Simplex simplex) return simplex;
        SimplexParam simplex = new SimplexParam(Arrays.stream(freq.value()).mapToDouble(Number::doubleValue).toArray());
        simplex.setInputValue("estimate", false);
        simplex.initAndValidate();
        return simplex;
    }

    // BEAST's switchRate is a RealVector; LPhy's is a scalar
    @Override
    public Set<Value<?>> vectorInputs(lphy.base.evolution.substitutionmodel.BinaryCovarion binaryCovarion) {
        return Set.of(binaryCovarion.getParams().get(SwitchRateParamName));
    }

    @Override
    public Class<lphy.base.evolution.substitutionmodel.BinaryCovarion> getGeneratorClass() { return lphy.base.evolution.substitutionmodel.BinaryCovarion.class; }

    @Override
    public Class<BinaryCovarion> getBEASTClass() {
        return BinaryCovarion.class;
    }
}
