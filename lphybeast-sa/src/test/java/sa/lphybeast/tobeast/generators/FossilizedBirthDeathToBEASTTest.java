package sa.lphybeast.tobeast.generators;

import beast.base.inference.CompoundDistribution;
import beast.base.inference.Distribution;
import beast.base.inference.MCMC;
import beast.pkgmgmt.BEASTClassLoader;
import lphybeast.LPhyBEASTLoader;
import lphybeast.LPhyBeast;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The fossilized birth-death process as the law of the taxa and the law of the tree given the taxa:
 * the XML has SABirthDeathTaxaModel and SABirthDeathModel with conditionOnFossilAges on one tree, and
 * runs in BEAST.
 */
class FossilizedBirthDeathToBEASTTest {

    @BeforeEach
    public void setUp() {
        BEASTClassLoader.classLoader.addServices("lphybeast-sa", Map.of(
                "lphybeast.spi.LPhyBEASTMapping", Set.of("sa.lphybeast.spi.SALBImpl")
        ));
        LPhyBEASTLoader.loadServicesForTest(System.getProperty("user.dir") + "/../lphybeast");
    }

    @Test
    public void testTaxaAndTree() throws Exception {
        String xml = new LPhyBeast().lphyStrToXML("""
                lambda ~ LogNormal(meanlog=0.0, sdlog=0.25);
                taxa ~ FossilizedBirthDeathTaxa(lambda=lambda, mu=0.5, rho=0.6, psi=0.7, originAge=3.0);
                tree ~ FossilizedBirthDeathTree(lambda=lambda, mu=0.5, rho=0.6, psi=0.7, taxa=taxa, originAge=3.0);
                D ~ PhyloCTMC(L=100, Q=jukesCantor(), mu=0.05, tree=tree);""", "fbd");
        Path dir = Path.of("target").toAbsolutePath();
        Files.writeString(dir.resolve("fbd.xml"), xml);
        assertTrue(xml.contains("sa.evolution.speciation.SABirthDeathTaxaModel"), xml);
        assertTrue(xml.contains("conditionOnFossilAges=\"true\""), xml);
        assertTrue(xml.contains("id=\"FossilizedBirthDeathTaxa\""));
        assertTrue(xml.contains("id=\"FossilizedBirthDeathTree\""));
        // the origin is the one given, and is not sampled
        assertFalse(xml.contains("tree.origin"), "no origin parameter in the state");

        // a short chain: BEAST asks on the console before it writes over a log that exists
        String shortRun = xml.replaceFirst("chainLength=\"\\d+\"", "chainLength=\"20000\"")
                .replace("fileName=\"fbd.", "fileName=\"" + dir + "/fbd.run.");
        for (String ext : new String[]{"log", "trees", "state"}) Files.deleteIfExists(dir.resolve("fbd.run." + ext));
        Path file = dir.resolve("fbd.run.xml");
        Files.writeString(file, shortRun);
        beast.base.inference.Runnable run = new beast.base.parser.XMLParser().parseFile(file.toFile());
        run.setStateFile(dir.resolve("fbd.run.state").toString(), false);
        run.run();

        CompoundDistribution posterior = (CompoundDistribution) ((MCMC) run).posteriorInput.get();
        CompoundDistribution prior = null;
        for (Distribution d : posterior.pDistributions.get()) if ("prior".equals(d.getID())) prior = (CompoundDistribution) d;
        assertNotNull(prior);
        int found = 0;
        for (Distribution d : prior.pDistributions.get()) {
            if ("FossilizedBirthDeathTaxa".equals(d.getID()) || "FossilizedBirthDeathTree".equals(d.getID())) {
                found++;
                double held = d.getCurrentLogP();
                assertTrue(Double.isFinite(held), d.getID() + " = " + held);
                assertEquals(held, d.calculateLogP(), 1e-8);
                System.out.println("RUN " + d.getID() + " = " + held);
            }
        }
        assertEquals(2, found, "the law of the taxa and the law of the tree are both in the prior");
    }
}
