package lphybeast;

import beast.base.inference.Distribution;
import beast.base.inference.MCMC;
import beast.base.parser.XMLParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * PhyloCTMC with an epoch Q (epochRateMatrix) -> beastlabs EpochSubstitutionModel inside the site model.
 * Seasonal discrete phylogeography (summer / winter rate matrices, a winter / summer relative rate):
 * AncestralStateTreeLikelihood; and DNA sequences: a plain tree likelihood.
 */
public class EpochRateMatrixToBEASTTest {

    private Path fPath;

    @BeforeEach
    public void setUp() {
        TestUtils.loadServices();
        fPath = TestUtils.getFileForResources("H5N1.nex");
    }

    private String script(String extraEpochArgs) {
        return String.format("""
                data {
                    options = {ageDirection="forward", ageRegex="_(\\d+)$"};
                    D = readNexus(file="%s", options=options);
                    L = D.nchar();
                    taxa = D.taxa();
                    D_trait = extractTrait(taxa=taxa, sep="_", i=2);
                    K = D_trait.canonicalStateCount();
                    dim = K*(K-1)/2;
                    π_root = rep(element=0.2, times=K);
                    epochAges = [2.0, 4.0, 6.0];
                  }
                  model {
                    κ ~ LogNormal(meanlog=1.0, sdlog=1.25);
                    π ~ Dirichlet(conc=[2.0,2.0,2.0,2.0]);
                    Θ ~ LogNormal(meanlog=0.0, sdlog=1.0);
                    ψ ~ Coalescent(theta=Θ, taxa=taxa);
                    D ~ PhyloCTMC(Q=hky(kappa=κ, freq=π), mu=0.004, tree=ψ);
                    π_trait ~ Dirichlet(conc=rep(element=3.0, times=K));
                    R_summer ~ Dirichlet(conc=rep(element=1.0, times=dim));
                    I_summer ~ Bernoulli(p=0.5, replicates=dim, minSuccesses=dim-2);
                    Q_summer = generalTimeReversible(freq=π_trait, rates=select(x=R_summer, indicator=I_summer));
                    R_winter ~ Dirichlet(conc=rep(element=1.0, times=dim));
                    I_winter ~ Bernoulli(p=0.5, replicates=dim, minSuccesses=dim-2);
                    Q_winter = generalTimeReversible(freq=π_trait, rates=select(x=R_winter, indicator=I_winter));
                    μ_trait ~ LogNormal(meanlog=0, sdlog=1.25);
                    Q_epoch = epochRateMatrix(Q=[Q_summer, Q_winter], epochAges=epochAges%s);
                    D_trait ~ PhyloCTMC(L=1, Q=Q_epoch, freq=π_root, mu=μ_trait, tree=ψ, dataType=D_trait.dataType());
                  }""", fPath.toAbsolutePath(), extraEpochArgs);
    }

    @Test
    public void testEpochWithRelativeRates() throws Exception {
        String xml = TestUtils.lphyScriptToBEASTXML(script(", relativeRates=ρ").replace(
                "μ_trait ~ LogNormal", "ρ ~ Beta(alpha=7.0, beta=4.0, replicates=1);\n                    μ_trait ~ LogNormal"),
                "h5n1Epoch");
        Files.writeString(Path.of("target", "h5n1Epoch.xml"), xml);   // for inspection

        assertTrue(xml.contains("beastlabs.evolution.substitutionmodel.EpochSubstitutionModel"), "EpochSubstitutionModel");
        assertTrue(xml.contains("AncestralStateTreeLikelihood") && xml.contains("id=\"D_trait.treeLikelihood\""), "trait likelihood");
        assertTrue(xml.contains("relativeRates=\"@rho\"") || xml.contains("<relativeRates idref=\"rho\""), "relativeRates -> rho");
        assertTrue(xml.contains("2.0 4.0 6.0"), "epoch dates");
        // 3 boundaries -> 4 epochs: summer, winter, summer, winter
        String epoch = xml.substring(xml.indexOf("EpochSubstitutionModel"));
        epoch = epoch.substring(0, epoch.indexOf("</substModel>"));
        assertEquals(4, epoch.split("<model").length - 1, "one model entry per epoch:\n" + epoch);
        assertTrue(xml.contains("id=\"rho\"") && xml.contains("Beta"), "rho and its Beta prior");

        assertPosteriorFinite(xml);
    }

    @Test
    public void testEpochWithoutRelativeRates() throws Exception {
        String xml = TestUtils.lphyScriptToBEASTXML(script(""), "h5n1Epoch1");
        assertTrue(xml.contains("EpochSubstitutionModel") && !xml.contains("relativeRates"), "no relativeRates");
        assertPosteriorFinite(xml);
    }

    /**
     * three matrices: summer, spring, winter; relativeRates of spring and winter against summer.
     * With relativeRates the matrices must first appear in the order of Q (youngest epoch first).
     */
    @Test
    public void testThreeMatricesWithRelativeRates() throws Exception {
        String lphy = script(", modelIndex=[0, 1, 2, 1], relativeRates=ρ")
                .replace("Q=[Q_summer, Q_winter]", "Q=[Q_summer, Q_spring, Q_winter]")
                .replace("μ_trait ~ LogNormal", """
                    R_spring ~ Dirichlet(conc=rep(element=1.0, times=dim));
                    I_spring ~ Bernoulli(p=0.5, replicates=dim, minSuccesses=dim-2);
                    Q_spring = generalTimeReversible(freq=π_trait, rates=select(x=R_spring, indicator=I_spring));
                    ρ ~ LogNormal(meanlog=0.0, sdlog=0.5, replicates=2);
                    μ_trait ~ LogNormal""");
        String xml = TestUtils.lphyScriptToBEASTXML(lphy, "h5n1Epoch3");
        Files.writeString(Path.of("target", "h5n1Epoch3.xml"), xml);   // for inspection

        String epoch = xml.substring(xml.indexOf("EpochSubstitutionModel"));
        epoch = epoch.substring(0, epoch.indexOf("</substModel>"));
        assertEquals(4, epoch.split("<model").length - 1, "one model entry per epoch:\n" + epoch);
        assertTrue(xml.contains("relativeRates=\"@rho\"") || xml.contains("<relativeRates idref=\"rho\""), "relativeRates -> rho");
        // 3 SVS models, each with its logger
        assertEquals(3, xml.split("SVSGeneralSubstitutionModelLogger").length - 1, "one SVS logger per matrix");

        assertPosteriorFinite(xml);
    }

    @Test
    public void testThreeMatricesWithoutRelativeRates() throws Exception {
        String lphy = script(", modelIndex=[0, 2, 1, 2]")
                .replace("Q=[Q_summer, Q_winter]", "Q=[Q_summer, Q_winter, Q_spring]")
                .replace("μ_trait ~ LogNormal", """
                    R_spring ~ Dirichlet(conc=rep(element=1.0, times=dim));
                    I_spring ~ Bernoulli(p=0.5, replicates=dim, minSuccesses=dim-2);
                    Q_spring = generalTimeReversible(freq=π_trait, rates=select(x=R_spring, indicator=I_spring));
                    μ_trait ~ LogNormal""");
        String xml = TestUtils.lphyScriptToBEASTXML(lphy, "h5n1Epoch3b");
        assertTrue(xml.contains("EpochSubstitutionModel") && !xml.contains("relativeRates"), "no relativeRates");
        assertPosteriorFinite(xml);
    }

    /** BEAST measures relativeRates against the youngest epoch's model, so it must be Q[0] */
    @Test
    public void testRelativeRatesNeedQ0InYoungestEpoch() {
        String lphy = script(", modelIndex=[1, 0, 1, 0], relativeRates=ρ").replace(
                "μ_trait ~ LogNormal", "ρ ~ Beta(alpha=7.0, beta=4.0, replicates=1);\n                    μ_trait ~ LogNormal");
        Exception e = assertThrows(Exception.class, () -> TestUtils.getLPhyBeast().lphyStrToXML(lphy, "h5n1EpochOrder"));
        Throwable t = e;
        while (t.getCause() != null && !(t instanceof IllegalArgumentException)) t = t.getCause();
        assertTrue(String.valueOf(t.getMessage()).contains("first used in the order"), t.toString());
    }

    /** epochs work for sequences too: two HKY matrices switching at ages 2 and 4 */
    @Test
    public void testEpochForSequences() throws Exception {
        String lphy = String.format("""
                data {
                    options = {ageDirection="forward", ageRegex="_(\\d+)$"};
                    D = readNexus(file="%s", options=options);
                    taxa = D.taxa();
                  }
                  model {
                    π ~ Dirichlet(conc=[2.0,2.0,2.0,2.0]);
                    κ_young ~ LogNormal(meanlog=1.0, sdlog=1.25);
                    κ_old ~ LogNormal(meanlog=1.0, sdlog=1.25);
                    r ~ LogNormal(meanlog=0.0, sdlog=0.5, replicates=1);
                    Θ ~ LogNormal(meanlog=0.0, sdlog=1.0);
                    ψ ~ Coalescent(theta=Θ, taxa=taxa);
                    Q_epoch = epochRateMatrix(Q=[hky(kappa=κ_young, freq=π), hky(kappa=κ_old, freq=π)],
                                              epochAges=[2.0, 4.0], modelIndex=[0, 1, 1], relativeRates=r);
                    D ~ PhyloCTMC(Q=Q_epoch, freq=[0.25, 0.25, 0.25, 0.25], mu=0.004, tree=ψ);
                  }""", fPath.toAbsolutePath());
        String xml = TestUtils.lphyScriptToBEASTXML(lphy, "h5n1EpochSeq");
        Files.writeString(Path.of("target", "h5n1EpochSeq.xml"), xml);   // for inspection
        assertTrue(xml.contains("beastlabs.evolution.substitutionmodel.EpochSubstitutionModel"), "EpochSubstitutionModel");
        assertTrue(xml.contains("id=\"D.treeLikelihood\""), "sequence tree likelihood");
        assertFalse(xml.contains("AncestralStateTreeLikelihood"), "not a trait likelihood");
        assertPosteriorFinite(xml);
    }

    /** two alignments sharing one epoch Q but with different root frequencies; jukesCantor reports 0 states */
    @Test
    public void testSharedEpochQWithDifferentRootFreqs() throws Exception {
        String lphy = String.format("""
                data {
                    options = {ageDirection="forward", ageRegex="_(\\d+)$"};
                    D = readNexus(file="%s", options=options);
                    taxa = D.taxa();
                  }
                  model {
                    π ~ Dirichlet(conc=[2.0,2.0,2.0,2.0]);
                    κ ~ LogNormal(meanlog=1.0, sdlog=1.25);
                    Θ ~ LogNormal(meanlog=0.0, sdlog=1.0);
                    ψ ~ Coalescent(theta=Θ, taxa=taxa);
                    Q_epoch = epochRateMatrix(Q=[jukesCantor(), hky(kappa=κ, freq=π)], epochAges=[2.0]);
                    D1 ~ PhyloCTMC(L=50, Q=Q_epoch, freq=[0.25, 0.25, 0.25, 0.25], mu=0.004, tree=ψ);
                    D2 ~ PhyloCTMC(L=50, Q=Q_epoch, freq=[0.7, 0.1, 0.1, 0.1], mu=0.004, tree=ψ);
                  }""", fPath.toAbsolutePath());
        String xml = TestUtils.lphyScriptToBEASTXML(lphy, "h5n1SharedEpoch");
        assertTrue(xml.contains(">0.25 0.25 0.25 0.25</parameter>"), "root frequencies of D1");
        assertTrue(xml.contains(">0.7 0.1 0.1 0.1</parameter>"), "root frequencies of D2");
        assertEquals(2, xml.split("spec=\"beastlabs.evolution.substitutionmodel.EpochSubstitutionModel\"").length - 1,
                "one epoch model per root frequencies");
    }

    @Test
    public void testPerEpochRatesAreRejected() {
        assertThrows(Exception.class, () -> TestUtils.getLPhyBeast().lphyStrToXML(
                script(", epochRates=[1.0, 0.5, 1.0, 0.5]"), "h5n1EpochRates"));
    }

    /** the XML must parse in BEAST and give a finite posterior at its starting values */
    private static void assertPosteriorFinite(String xml) throws Exception {
        File f = Files.createTempFile("epochCTMC", ".xml").toFile();
        f.deleteOnExit();
        Files.writeString(f.toPath(), xml);
        MCMC mcmc = (MCMC) new XMLParser().parseFile(f);
        Distribution posterior = mcmc.posteriorInput.get();
        // as MCMC does before its first step
        beast.base.inference.State state = mcmc.startStateInput.get();
        state.initialise();
        state.setPosterior(posterior);
        double logP = state.robustlyCalcPosterior(posterior);
        StringBuilder parts = new StringBuilder();
        logPs(posterior, "", parts);
        assertTrue(Double.isFinite(logP), "posterior = " + logP + "\n" + parts);
    }

    private static void logPs(Distribution d, String indent, StringBuilder out) {
        out.append(indent).append(d.getID()).append(" = ").append(d.getCurrentLogP()).append('\n');
        if (d instanceof beast.base.inference.CompoundDistribution c)
            for (Distribution child : c.pDistributions.get())
                logPs(child, indent + "  ", out);
    }
}
