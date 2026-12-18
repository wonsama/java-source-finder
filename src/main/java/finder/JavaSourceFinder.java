package finder;

import finder.analyzer.CallTreeBuilder;
import finder.config.FinderConfig;
import finder.index.ProjectIndex;
import finder.index.ProjectIndexer;
import finder.model.CallTreeResult;
import finder.model.ClassInfo;
import finder.model.MethodInfo;
import finder.parser.JavaSourceParser;
import finder.parser.JavaSourceParser.ParseResult;
import java.io.IOException;
import java.util.List;

public final class JavaSourceFinder {

    public record AnalysisOutput(
            CallTreeResult tree,
            List<String> parseDiagnostics,
            List<String> warnings
    ) {
    }

    private final JavaSourceParser parser = new JavaSourceParser();
    private final ProjectIndexer indexer = new ProjectIndexer();

    public AnalysisOutput analyze(FinderConfig config) throws IOException {
        ParseResult parseResult = parser.parsePackageSources(config.sourceRoots(), config.basePackages());
        if (parseResult.units().isEmpty()) {
            throw new IllegalArgumentException(
                    "패키지 '" + String.join(", ", config.basePackages())
                            + "' 하위에서 분석할 .java 파일을 찾지 못했습니다 (roots: "
                            + config.sourceRoots() + ")."
            );
        }

        ProjectIndex index = indexer.index(config.basePackages(), parseResult.units());
        ClassInfo startClass = index.resolveStartClass(config.startClass());
        MethodInfo startMethod = index.resolveStartMethod(
                startClass, config.startMethod(), config.overloadIndex()
        );

        CallTreeBuilder builder = new CallTreeBuilder(index, config.maxDepth());
        CallTreeResult tree = builder.build(startClass, startMethod);
        return new AnalysisOutput(tree, parseResult.diagnostics(), index.getDuplicateWarnings());
    }
}
