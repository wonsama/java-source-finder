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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
            int rootIndex,
            CompilationUnitTree compilationUnit,
            SourcePositions sourcePositions
    ) {
    }

    public record ParseResult(
            List<ParsedUnit> units,
            List<String> diagnostics
    ) {
    }

    private record RootEntry(int index, Path normalizedRoot, Path realRoot) {
    }

    public ParseResult parsePackageSources(Path sourceRoot, String basePackage) throws IOException {
        return parsePackageSources(List.of(sourceRoot), List.of(basePackage));
    }

    public ParseResult parsePackageSources(List<Path> sourceRoots, List<String> basePackages) throws IOException {
        Map<Path, RootEntry> realFileToRoot = new LinkedHashMap<>();
        List<Path> javaFiles = new ArrayList<>();

        for (int i = 0; i < sourceRoots.size(); i++) {
            Path normalizedRoot = sourceRoots.get(i).toAbsolutePath().normalize();
            Path realRoot = toRealPathOrFallback(normalizedRoot);
            RootEntry entry = new RootEntry(i, normalizedRoot, realRoot);

            for (Path file : collectJavaFilesForRoot(normalizedRoot, basePackages)) {
                Path realFile = toRealPathOrFallback(file);
                if (!realFileToRoot.containsKey(realFile)) {
                    realFileToRoot.put(realFile, entry);
                    javaFiles.add(file);
                }
            }
        }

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

            Map<Path, RootEntry> lookupByReal = new HashMap<>(realFileToRoot);
            for (CompilationUnitTree cu : trees) {
                if (!matchesAnyBasePackage(cu, basePackages)) {
                    continue;
                }
                Path filePath = Path.of(cu.getSourceFile().toUri()).toAbsolutePath().normalize();
                Path realFilePath = toRealPathOrFallback(filePath);
                RootEntry owner = lookupByReal.get(realFilePath);
                int rootIdx = owner != null ? owner.index() : 0;
                String relativePath = owner != null
                        ? computeRelativePath(owner.normalizedRoot(), owner.realRoot(), filePath, realFilePath)
                        : (filePath.getFileName() != null ? filePath.getFileName().toString() : filePath.toString());
                units.add(new ParsedUnit(filePath, relativePath, rootIdx, cu, sourcePositions));
            }
        }

        List<String> warningMessages = new ArrayList<>();
        for (Diagnostic<? extends JavaFileObject> diag : diagnosticCollector.getDiagnostics()) {
            if (diag.getKind() == Diagnostic.Kind.ERROR) {
                String source = diag.getSource() != null ? diag.getSource().getName() : "<unknown>";
                warningMessages.add(source + ":" + diag.getLineNumber() + " - " + diag.getMessage(null));
            }
        }

        // Preserve source.root priority order first, then sort deterministically by relativePath
        units.sort(Comparator.comparingInt(ParsedUnit::rootIndex).thenComparing(ParsedUnit::relativePath));
        return new ParseResult(List.copyOf(units), List.copyOf(warningMessages));
    }

    private List<Path> collectJavaFilesForRoot(Path sourceRoot, List<String> basePackages) throws IOException {
        List<Path> searchDirs = new ArrayList<>();
        boolean walkWholeRoot = false;

        if (basePackages == null || basePackages.isEmpty()) {
            walkWholeRoot = true;
        } else {
            for (String pkg : basePackages) {
                if (pkg == null || pkg.isEmpty()) {
                    walkWholeRoot = true;
                    break;
                }
                Path pkgDir = sourceRoot.resolve(pkg.replace('.', '/'));
                if (Files.exists(pkgDir) && Files.isDirectory(pkgDir)) {
                    searchDirs.add(pkgDir);
                }
            }
            if (!walkWholeRoot && searchDirs.isEmpty()) {
                // None of the expected package directories existed -> fall back to walking root
                walkWholeRoot = true;
            }
        }

        List<Path> targetDirs = walkWholeRoot ? List.of(sourceRoot) : searchDirs;
        List<Path> collected = new ArrayList<>();
        for (Path dir : targetDirs) {
            try (Stream<Path> stream = Files.walk(dir)) {
                stream.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().endsWith(".java"))
                        .sorted()
                        .forEach(collected::add);
            }
        }
        return collected;
    }

    private static Path toRealPathOrFallback(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException e) {
            return path;
        }
    }

    private static String computeRelativePath(
            Path normalizedRoot,
            Path realRoot,
            Path filePath,
            Path realFilePath
    ) {
        Path rel;
        if (realFilePath.startsWith(realRoot)) {
            rel = realRoot.relativize(realFilePath);
        } else if (filePath.startsWith(normalizedRoot)) {
            rel = normalizedRoot.relativize(filePath);
        } else {
            rel = filePath.getFileName() != null ? filePath.getFileName() : filePath;
        }
        return rel.toString().replace('\\', '/');
    }

    public static boolean matchesBasePackage(CompilationUnitTree cu, String basePackage) {
        return matchesAnyBasePackage(cu, basePackage == null ? List.of() : List.of(basePackage));
    }

    public static boolean matchesAnyBasePackage(CompilationUnitTree cu, List<String> basePackages) {
        if (basePackages == null || basePackages.isEmpty()) {
            return true;
        }
        ExpressionTree pkgTree = cu.getPackageName();
        String pkg = pkgTree == null ? "" : pkgTree.toString();
        for (String base : basePackages) {
            if (base == null || base.isEmpty()) {
                return true;
            }
            if (pkg.equals(base) || pkg.startsWith(base + ".")) {
                return true;
            }
        }
        return false;
    }
}
