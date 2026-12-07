package ssm.lphybeast;

import beast.base.inference.MCMC;
import beast.base.parser.XMLParser;
import beast.pkgmgmt.BEASTClassLoader;
import lphybeast.LPhyBEASTLoader;
import lphybeast.LPhyBeast;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * gtr() with fixed frequencies: a fixed array maps to RealVectorParam,
 * which BEAST's Frequencies cannot take, so GTRToBEAST must turn it into a fixed SimplexParam.
 */
public class GTRFixedFrequenciesTest {

    @BeforeEach
    public void setUp() {
        BEASTClassLoader.classLoader.addServices("lphybeast-ssm", Map.of(
                "lphybeast.spi.LPhyBEASTMapping", Set.of("ssm.lphybeast.spi.SSMLBImpl")
        ));
        LPhyBEASTLoader.loadServicesForTest(System.getProperty("user.dir") + "/../lphybeast");
    }

    @Test
    public void testFixedFrequencies(@TempDir Path dir) throws Exception {
        String script = """
                ψ ~ Yule(lambda=10.0, n=5);
                D ~ PhyloCTMC(tree=ψ, L=50, Q=gtr(freq=[0.1, 0.2, 0.3, 0.4], rates=[1.0, 2.0, 1.0, 1.0, 2.0, 1.0]));""";
        String xml = new LPhyBeast().lphyStrToXML(script, "gtrFixedFreq");
        assertTrue(xml.contains("substmodels.nucleotide.GTR"), "GTR");
        assertTrue(xml.contains("SimplexParam") && xml.contains("0.1 0.2 0.3 0.4"), "fixed frequencies");

        Path f = dir.resolve("gtrFixedFreq.xml");
        Files.writeString(f, xml);
        MCMC mcmc = (MCMC) new XMLParser().parseFile(f.toFile());
        var state = mcmc.startStateInput.get();
        state.initialise();
        double logP = state.robustlyCalcPosterior(mcmc.posteriorInput.get());
        assertTrue(Double.isFinite(logP), "posterior " + logP);
    }
}
