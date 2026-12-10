package lphybeast;

import beast.base.core.BEASTInterface;
import beast.base.spec.inference.parameter.VectorElement;
import lphy.core.model.Value;
import lphy.core.parser.REPL;
import lphy.core.vectorization.CompoundVector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link BEASTContext#getBEASTObject(lphy.core.model.GraphicalModelNode)} for LPhy values that have no BEAST object:
 * only a real element x_i of a vector x becomes a BEAST VectorElement; other names with "_" give null.
 */
public class BEASTContextLookupTest {

    private REPL parser;
    private BEASTContext context;

    @BeforeEach
    public void setUp() throws Exception {
        TestUtils.loadServices();
        parser = new REPL();
        parser.parse("""
                data {
                  my_label = "a string, never converted to BEAST";
                  x_2 = "a variable named like an element of x";
                }
                model {
                  x ~ LogNormal(meanlog=0.0, sdlog=1.0, replicates=3);
                }""");
        context = new BEASTContext(parser, new LPhyBeastConfig());
        context.toBEASTXML("lookupTest");
    }

    /** "my_label" used to be read as element "label" of "my": NumberFormatException */
    @Test
    public void nameWithSeparatorIsNotAnElement() {
        Value<?> label = parser.getDataDictionary().get("my_label");
        assertNotNull(label);
        assertNull(assertDoesNotThrow(() -> context.getBEASTObject(label)));
    }

    /** a variable the user named x_2 used to be taken for element 2 of the vector x */
    @Test
    public void scriptVariableNamedLikeAnElementIsNotAnElement() {
        Value<?> x2 = parser.getDataDictionary().get("x_2");
        assertNotNull(x2);
        assertNull(context.getBEASTObject(x2));
    }

    /** a real element of a vector is still mapped to a BEAST VectorElement of the vector's parameter */
    @Test
    public void vectorElementIsStillMapped() {
        Value<?> x = parser.getModelDictionary().get("x");
        assertInstanceOf(CompoundVector.class, x, "x is vectorized");
        Value<?> x1 = ((CompoundVector<?>) x).getComponentValue(1);

        BEASTInterface element = context.getBEASTObject(x1);
        assertInstanceOf(VectorElement.class, element);
        assertEquals("x_1", element.getID());
        // and the lookup is stable
        assertSame(element, context.getBEASTObject(x1));
    }
}
