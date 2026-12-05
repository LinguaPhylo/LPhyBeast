open module lphy.beast {
    requires beast.base;
    requires beast.pkgmgmt;
    requires beast.labs;
    requires beast.classic;
    // TODO restore once ABySS is on Maven Central: requires abyss.beast;
    requires lphy.base;
    requires info.picocli;
    requires com.google.common;
    requires beagle;
    requires java.xml;

    exports lphybeast;
    exports lphybeast.spi;
    exports lphybeast.tobeast;
    exports lphybeast.tobeast.values;
    exports lphybeast.tobeast.generators;
    exports lphybeast.tobeast.loggers;
    exports lphybeast.tobeast.operators;
    exports lphybeast.util;

    uses lphybeast.spi.LPhyBEASTMapping;
    uses lphybeast.spi.MCMCStrategy;
    uses lphybeast.spi.ValueHandler;
    uses lphybeast.spi.TreeLikelihoodStrategy;
    uses lphybeast.spi.OperatorContributor;
    uses lphybeast.spi.ClockOperatorContributor;
    uses lphybeast.spi.AlignmentHandler;

    provides lphybeast.spi.LPhyBEASTMapping with lphybeast.spi.LPhyBEASTMappingImpl;
    provides lphybeast.spi.MCMCStrategy with lphybeast.spi.DefaultMCMCStrategy;
    provides lphybeast.spi.TreeLikelihoodStrategy with lphybeast.spi.DefaultTreeLikelihoodStrategy;
    provides lphybeast.spi.AlignmentHandler with lphybeast.spi.DefaultAlignmentHandler;
}
