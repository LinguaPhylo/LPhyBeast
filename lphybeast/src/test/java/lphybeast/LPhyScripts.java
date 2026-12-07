package lphybeast;

/**
 * @author Walter Xie
 */
public class LPhyScripts {

    public static String simpleCoal = """
            data {
              L = 200;
              taxa = taxa(names=1:%s);
            }
            model {
              Θ ~ LogNormal(meanlog=3.0, sdlog=1.0);
              ψ ~ Coalescent(theta=Θ, taxa=taxa);
              D ~ PhyloCTMC(tree=ψ, L=L, Q=jukesCantor());
            }""";

    public static String binaryCovarion = """
            alpha ~ Uniform(lower=1.0E-4, upper=1.0);
            switchRate ~ Gamma(shape=0.05, scale=10.0);
            Q = binaryCovarion(alpha=alpha, s=switchRate, vfreq=[0.2, 0.8], hfreq=[0.5, 0.5]);
            ψ ~ Yule(lambda=10, n=10);
            D ~ PhyloCTMC(tree=ψ, L=100, Q=Q, dataType=binaryDataType());""";

    public static String relaxClock = """
            λ ~ LogNormal(meanlog=3.0, sdlog=1.0);
            ψ ~ Yule(lambda=λ, n=%s);
            branchRates ~ LogNormal(meanlog=-0.25, sdlog=0.5, replicates=(2*%s-2));
            D ~ PhyloCTMC(L=200, Q=jukesCantor(), tree=ψ, branchRates=branchRates);""";

    /** UCLN relaxed clock with mu, single partition. */
    public static String uclnClock = """
            λ ~ LogNormal(meanlog=3.0, sdlog=1.0);
            ψ ~ Yule(lambda=λ, n=%s);
            sigma ~ LogNormal(meanlog=-0.693, sdlog=0.5);
            branchRates ~ UCLN_Mean1(tree=ψ, uclnSigma=sigma);
            mRate ~ LogNormal(meanlog=-9, sdlog=5);
            D ~ PhyloCTMC(L=200, Q=jukesCantor(), tree=ψ, branchRates=branchRates, mu=mRate);""";

    /** Same as {@link #uclnClock} but vectorised into 2 partitions. */
    public static String uclnClockPartitioned = """
            λ ~ LogNormal(meanlog=3.0, sdlog=1.0);
            ψ ~ Yule(lambda=λ, n=%s);
            sigma ~ LogNormal(meanlog=-0.693, sdlog=0.5);
            branchRates ~ UCLN_Mean1(tree=ψ, uclnSigma=sigma);
            mRate ~ LogNormal(meanlog=-9, sdlog=5);
            D ~ PhyloCTMC(L=[200,200], Q=jukesCantor(), tree=ψ, branchRates=branchRates, mu=mRate);""";
}
