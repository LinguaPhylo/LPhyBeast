package sa.lphybeast.spi;

import beast.base.evolution.datatype.DataType;
import jebl.evolution.sequences.SequenceType;
import lphy.core.model.Generator;
import lphybeast.GeneratorToBEAST;
import lphybeast.ValueToBEAST;
import lphybeast.spi.LPhyBEASTMapping;
import lphybeast.tobeast.operators.TreeOperatorStrategy;
import sa.lphybeast.operators.SATreeOperatorStrategy;
import sa.lphybeast.tobeast.generators.FossilBirthDeathTreeDTToBEAST;
import sa.lphybeast.tobeast.generators.FossilBirthDeathTreeToBEAST;
import sa.lphybeast.tobeast.generators.FossilizedBirthDeathTaxaToBEAST;
import sa.lphybeast.tobeast.generators.FossilizedBirthDeathTreeToBEAST;
import sa.lphybeast.tobeast.generators.SimFBDAgeDTToBEAST;
import sa.lphybeast.tobeast.generators.SimFBDAgeToBEAST;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The "Container" provider class of SPI
 * which include a list of {@link ValueToBEAST},
 * {@link GeneratorToBEAST}, and {@link DataType}
 * to extend.
 * @author Walter Xie
 */
public class SALBImpl implements LPhyBEASTMapping {

    @Override
    public List<Class<? extends ValueToBEAST>> getValuesToBEASTs() {
        return new ArrayList<>();
    }

    @Override
    public List<Class<? extends GeneratorToBEAST>> getGeneratorToBEASTs() {
        return Arrays.asList( FossilBirthDeathTreeToBEAST.class, FossilBirthDeathTreeDTToBEAST.class,
                SimFBDAgeToBEAST.class, SimFBDAgeDTToBEAST.class,
                FossilizedBirthDeathTaxaToBEAST.class, FossilizedBirthDeathTreeToBEAST.class );
    }

    @Override
    public Map<SequenceType, DataType> getDataTypeMap() {
        return new ConcurrentHashMap<>();
    }

    @Override
    public List<Class<? extends Generator>> getExcludedGenerator() {
        return new ArrayList<>();
    }

    @Override
    public List<Class> getExcludedValueType() {
        // For a complex logic, or arrays, use isExcludedValue
        return new ArrayList<>();
    }

    @Override
    public TreeOperatorStrategy getTreeOperatorStrategy() {
        return new SATreeOperatorStrategy();
    }

}
