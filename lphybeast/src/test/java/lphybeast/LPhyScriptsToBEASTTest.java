package lphybeast;


import beast.base.inference.MCMC;
import beast.base.parser.XMLParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Check the XML
 * @author Walter Xie
 */
public class LPhyScriptsToBEASTTest {

    @BeforeEach
    void setUp() {
        TestUtils.loadServices();
    }

    @Test
    public void testSimpleCoalescent() {
        int ntaxa = 10;
        String simpleCoal = String.format(LPhyScripts.simpleCoal, ntaxa);
        String xml = TestUtils.lphyScriptToBEASTXML(simpleCoal, "simpleCoal");

        TestUtils.assertXMLNTaxa(xml, ntaxa);

        TestUtils.assertJC(xml);

        assertTrue(xml.contains("id=\"Theta.prior\"") && xml.contains("param=\"@Theta\"") &&
                xml.contains("distribution.LogNormal"), "Theta prior");

        assertTrue(xml.contains("id=\"Coalescent\""), "Coalescent");
        assertTrue(xml.contains("popSize=\"@Theta\""), "popSize");
    }

    // fixed freq arrays map to RealVectorParam, which BEAST's Frequencies cannot take
    @Test
    public void testFixedFrequencies(@TempDir Path dir) throws Exception {
        for (String q : new String[]{"hky(kappa=2.0, freq=[0.1, 0.2, 0.3, 0.4])",
                "f81(freq=[0.1, 0.2, 0.3, 0.4])"}) {
            String script = "ψ ~ Yule(lambda=10.0, n=5);\nD ~ PhyloCTMC(tree=ψ, L=50, Q=" + q + ");";
            String xml = TestUtils.lphyScriptToBEASTXML(script, "fixedFreq");
            assertTrue(xml.contains("SimplexParam") && xml.contains("0.1 0.2 0.3 0.4"), q);

            Path f = dir.resolve(q.substring(0, q.indexOf("(")) + ".xml");
            Files.writeString(f, xml);
            MCMC mcmc = (MCMC) new XMLParser().parseFile(f.toFile());
            var state = mcmc.startStateInput.get();
            state.initialise();
            double logP = state.robustlyCalcPosterior(mcmc.posteriorInput.get());
            assertTrue(Double.isFinite(logP), q + " posterior " + logP);
        }
    }

    @Test
    public void testBinaryCovarion() throws Exception {
        String xml = TestUtils.lphyScriptToBEASTXML(LPhyScripts.binaryCovarion, "covarion");

        assertTrue(xml.contains("BinaryCovarion"), "BinaryCovarion");
        assertTrue(xml.contains("TwoStateCovarion") && xml.contains("totalcount=\"4\""), "4-state covarion data type");

        // 2-state likelihood buffers under a 4-state model give -Inf (BEAGLE) or fail at init (Java)
        Path f = Files.createTempFile("covarion", ".xml");
        Files.writeString(f, xml);
        MCMC mcmc = (MCMC) new XMLParser().parseFile(f.toFile());
        var state = mcmc.startStateInput.get();
        state.initialise();
        double logP = state.robustlyCalcPosterior(mcmc.posteriorInput.get());
        assertTrue(Double.isFinite(logP), "posterior " + logP);
    }

    @Test
    public void testRootFrequencies() {
        String script = """
            data {
              L = 200;
              taxa = taxa(names=1:10);
            }
            model {
              Θ ~ LogNormal(meanlog=3.0, sdlog=1.0);
              ψ ~ Coalescent(theta=Θ, taxa=taxa);
              rootPi ~ Dirichlet(conc=[10.0, 1.0, 1.0, 10.0]);
              D ~ PhyloCTMC(tree=ψ, L=L, Q=jukesCantor(), freq=rootPi);
            }""";
        String xml = TestUtils.lphyScriptToBEASTXML(script, "rootFreq");
        assertTrue(xml.contains("<rootFrequencies") && xml.contains("frequencies=\"@rootPi\""),
                "PhyloCTMC freq maps to the tree likelihood's rootFrequencies");

        String noRoot = TestUtils.lphyScriptToBEASTXML(String.format(LPhyScripts.simpleCoal, 10), "noRootFreq");
        assertFalse(noRoot.contains("rootFrequencies"), "no rootFrequencies without PhyloCTMC freq");
    }

    @Test
    public void testRelaxClock() {
        int ntaxa = 16;
        String script = String.format(LPhyScripts.relaxClock, ntaxa, ntaxa);
        String xml = TestUtils.lphyScriptToBEASTXML(script, "relaxClock");

        TestUtils.assertXMLNTaxa(xml, ntaxa);

        TestUtils.assertJC(xml);

        assertTrue(xml.contains("id=\"branchRates\"") &&
                xml.contains("id=\"lambda\"") && xml.contains("id=\"psi\""), "Check parameters");

        assertTrue(xml.contains("id=\"lambda.prior\"") && xml.contains("param=\"@lambda\"") &&
                xml.contains("distribution.LogNormal"), "lambda prior");
        assertTrue(xml.contains("birthDiffRate=\"@lambda\"") && xml.contains("id=\"YuleModel\""),
                "YuleModel");

        assertTrue(xml.contains("id=\"branchRates.prior\"") &&
                xml.contains("distribution.IID"), "branchRates IID prior");
        assertTrue(xml.contains("<branchRateModel") && xml.contains("id=\"branchRates.model\"") &&
                        xml.contains("UCRelaxedClockModel"),
                "UCRelaxedClockModel");

        //TODO operators
    }

    /** mu must reach clock.rate of the UCRelaxedClockModel for both 1 and n partitions. */
    @Test
    public void testUCLNClockRate() {
        int ntaxa = 16;
        String xml = TestUtils.lphyScriptToBEASTXML(String.format(LPhyScripts.uclnClock, ntaxa), "uclnClock");
        assertTrue(xml.contains("UCRelaxedClockModel"), "UCRelaxedClockModel");
        assertTrue(xml.contains("clock.rate=\"@mRate\""), "clock.rate in single partition");
    }

    @Test
    public void testUCLNClockRatePartitioned() {
        int ntaxa = 16;
        String xml = TestUtils.lphyScriptToBEASTXML(String.format(LPhyScripts.uclnClockPartitioned, ntaxa), "uclnClockPart");
        assertTrue(xml.contains("UCRelaxedClockModel"), "UCRelaxedClockModel");
        assertTrue(xml.contains("clock.rate=\"@mRate\""), "clock.rate in partitioned analysis");
    }

}
