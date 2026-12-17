package finder.parser;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.Trees;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

public final class JavaSourceParser {

    public record ParsedUnit(
            Path filePath,
            String relativePath,
            CompilationUnitTree compilationUnit,
            SourcePositions sourcePositions
    ) {
    }

    public record ParseResult(
            List<ParsedUnit> units,
            List<String> diagnostics
    ) {
    }

    public ParseResult parsePackageSources(Path sourceRoot, String basePackage) throws IOException {
        List<Path> javaFiles = collectJavaFiles(sourceRoot, basePackage);
        if (javaFiles.isEmpty()) {
            return new ParseResult(List.of(), List.of());
        }

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("JDK 컴파일러(ToolProvider.getSystemJavaCompiler)를 찾을 수 없습니다. JRE가 아닌 JDK 17로 실행해 주세요.");
        }

        DiagnosticCollector<JavaFileObject> diagnosticCollector = new DiagnosticCollector<>();
        List<ParsedUnit> units = new ArrayList<>();

        try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(
                diagnosticCollector, null, StandardCharsets.UTF_8)) {

            Iterable<? extends JavaFileObject> fileObjects = fileManager.getJavaFileObjectsFromPaths(javaFiles);
            JavacTask task = (JavacTask) compiler.getTask(
                    null,
                    fileManager,
                    diagnosticCollector,
                    List.of("-proc:none"),
                    null,
                    fileObjects
            );

            SourcePositions sourcePositions = Trees.instance(task).getSourcePositions();
            Iterable<? extends CompilationUnitTree> trees = task.parse();

            for (CompilationUnitTree cu : trees) {
                if (!matchesBasePackage(cu, basePackage)) {
                    continue;
                }
                Path filePath = Path.of(cu.getSourceFile().toUri()).toAbsolutePath().normalize();
                String relativePath = sourceRoot.relativize(filePath).toString().replace('\\', '/');
                units.add(new ParsedUnit(filePath, relativePath, cu, sourcePositions));
            }
        }

        List<String> warningMessages = new ArrayList<>();
        for (Diagnostic<? extends JavaFileObject> diag : diagnosticCollector.getDiagnostics()) {
            if (diag.getKind() == Diagnostic.Kind.ERROR) {
                String source = diag.getSource() != null ? diag.getSource().getName() : "<unknown>";
                warningMessages.add(source + ":" + diag.getLineNumber() + " - " + diag.getMessage(null));
            }
        }

        units.sort(Comparator.comparing(ParsedUnit::relativePath));
        return new ParseResult(List.copyOf(units), List.copyOf(warningMessages));
    }

    private List<Path> collectJavaFiles(Path sourceRoot, String basePackage) throws IOException {
        Path packageDir = sourceRoot.resolve(basePackage.replace('.', '/'));
        Path searchDir = (Files.exists(packageDir) && Files.isDirectory(packageDir)) ? packageDir : sourceRoot;

        try (Stream<Path> stream = Files.walk(searchDir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".java"))
                    .sorted()
                    .toList();
        }
    }

    public static boolean matchesBasePackage(CompilationUnitTree cu, String basePackage) {
        ExpressionTree pkgTree = cu.getPackageName();
        String pkg = pkgTree == null ? "" : pkgTree.toString();
        if (basePackage == null || basePackage.isEmpty()) {
            return true;
        }
        return pkg.equals(basePackage) || pkg.startsWith(basePackage + ".");
    }
}
