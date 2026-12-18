package finder.config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public record FinderConfig(
        List<Path> sourceRoots,
        List<String> basePackages,
        String startClass,
        String startMethod,
        Integer overloadIndex,
        Path outputPath,
        int maxDepth
) {
    public static final int DEFAULT_MAX_DEPTH = 50;
    public static final Path DEFAULT_SETTINGS_PATH = Paths.get("settings.ini");

    private static final Set<String> KNOWN_KEYS = Set.of(
            "source.root",
            "base.package",
            "start.class",
            "start.method",
            "overload.index",
            "output.file",
            "max.depth"
    );

    public FinderConfig {
        sourceRoots = sourceRoots == null ? List.of() : List.copyOf(sourceRoots);
        basePackages = basePackages == null ? List.of() : List.copyOf(basePackages);
    }

    public Path sourceRoot() {
        return sourceRoots.get(0);
    }

    public String basePackage() {
        return basePackages.get(0);
    }

    public static FinderConfig loadDefault() throws IOException {
        return loadFromFile(DEFAULT_SETTINGS_PATH);
    }

    public static FinderConfig loadFromFile(Path iniPath) throws IOException {
        Path normalizedIni = iniPath.toAbsolutePath().normalize();
        if (!Files.exists(normalizedIni) || !Files.isRegularFile(normalizedIni)) {
            throw new IllegalArgumentException(
                    "설정 파일을 찾을 수 없습니다: " + normalizedIni
                            + "\n프로젝트 루트의 settings.ini.sample을 복사하여 settings.ini를 생성해 주세요."
            );
        }

        Map<String, String> props = parseIni(normalizedIni);
        Path baseDir = normalizedIni.getParent() != null
                ? normalizedIni.getParent()
                : Paths.get("").toAbsolutePath().normalize();

        String rootStr = props.get("source.root");
        String basePackageStr = props.get("base.package");
        String startClass = props.get("start.class");
        String startMethod = props.get("start.method");
        String overloadStr = props.get("overload.index");
        String outStr = props.get("output.file");
        String maxDepthStr = props.get("max.depth");

        if (isBlank(rootStr)) {
            throw new IllegalArgumentException("settings.ini에 필수 항목 'source.root'가 비어 있습니다.");
        }
        if (isBlank(basePackageStr)) {
            throw new IllegalArgumentException("settings.ini에 필수 항목 'base.package'가 비어 있습니다.");
        }
        if (isBlank(startClass)) {
            throw new IllegalArgumentException("settings.ini에 필수 항목 'start.class'가 비어 있습니다.");
        }
        if (isBlank(startMethod)) {
            throw new IllegalArgumentException("settings.ini에 필수 항목 'start.method'가 비어 있습니다.");
        }

        List<Path> sourceRoots = parseSourceRoots(baseDir, rootStr);
        List<String> basePackages = parseBasePackages(basePackageStr);

        Integer overloadIndex = null;
        if (!isBlank(overloadStr)) {
            overloadIndex = parsePositiveInt(overloadStr.trim(), "overload.index");
        }

        int maxDepth = DEFAULT_MAX_DEPTH;
        if (!isBlank(maxDepthStr)) {
            try {
                maxDepth = Integer.parseInt(maxDepthStr.trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("max.depth 값은 정수여야 합니다: " + maxDepthStr);
            }
        }

        // Optional shorthand: start.method = methodName#2
        int hashIdx = startMethod.indexOf('#');
        if (hashIdx >= 0) {
            String methodPart = startMethod.substring(0, hashIdx).trim();
            String indexPart = startMethod.substring(hashIdx + 1).trim();
            if (methodPart.isEmpty() || indexPart.isEmpty()) {
                throw new IllegalArgumentException("start.method 형식이 올바르지 않습니다: " + startMethod);
            }
            int parsed = parsePositiveInt(indexPart, "start.method (#index)");
            if (overloadIndex != null && overloadIndex != parsed) {
                throw new IllegalArgumentException(
                        "start.method의 인덱스(" + parsed + ")와 overload.index(" + overloadIndex + ")가 일치하지 않습니다."
                );
            }
            startMethod = methodPart;
            overloadIndex = parsed;
        }

        Path outputPath = isBlank(outStr) ? null : resolvePath(baseDir, outStr.trim());

        return new FinderConfig(
                sourceRoots,
                basePackages,
                startClass.trim(),
                startMethod.trim(),
                overloadIndex,
                outputPath,
                maxDepth
        );
    }

    private static List<Path> parseSourceRoots(Path baseDir, String rawValue) {
        List<String> tokens = splitCommaList(rawValue);
        if (tokens.isEmpty()) {
            throw new IllegalArgumentException("settings.ini에 필수 항목 'source.root'가 비어 있습니다.");
        }
        Set<Path> uniqueRoots = new LinkedHashSet<>();
        for (String token : tokens) {
            Path resolved = resolvePath(baseDir, token);
            if (!Files.exists(resolved) || !Files.isDirectory(resolved)) {
                throw new IllegalArgumentException("source.root 디렉터리가 존재하지 않습니다: " + resolved);
            }
            uniqueRoots.add(resolved);
        }
        return List.copyOf(uniqueRoots);
    }

    private static List<String> parseBasePackages(String rawValue) {
        List<String> tokens = splitCommaList(rawValue);
        if (tokens.isEmpty()) {
            throw new IllegalArgumentException("settings.ini에 필수 항목 'base.package'가 비어 있습니다.");
        }
        Set<String> uniquePackages = new LinkedHashSet<>();
        for (String token : tokens) {
            if (!token.isEmpty()) {
                uniquePackages.add(token);
            }
        }
        if (uniquePackages.isEmpty()) {
            throw new IllegalArgumentException("settings.ini에 필수 항목 'base.package'가 비어 있습니다.");
        }
        return List.copyOf(uniquePackages);
    }

    static List<String> splitCommaList(String raw) {
        List<String> items = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        char activeQuote = 0;

        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (activeQuote != 0) {
                if (c == activeQuote) {
                    activeQuote = 0;
                }
                current.append(c);
            } else if (c == '"' || c == '\'') {
                activeQuote = c;
                current.append(c);
            } else if (c == ',') {
                String token = unquote(current.toString().trim());
                if (!token.isEmpty()) {
                    items.add(token);
                }
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        String last = unquote(current.toString().trim());
        if (!last.isEmpty()) {
            items.add(last);
        }
        return items;
    }

    private static Map<String, String> parseIni(Path iniPath) throws IOException {
        List<String> lines = Files.readAllLines(iniPath, StandardCharsets.UTF_8);
        Map<String, String> result = new LinkedHashMap<>();

        for (int i = 0; i < lines.size(); i++) {
            String rawLine = lines.get(i);
            if (i == 0 && !rawLine.isEmpty() && rawLine.charAt(0) == '\uFEFF') {
                rawLine = rawLine.substring(1);
            }
            String trimmed = rawLine.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith(";")) {
                continue;
            }
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                continue;
            }

            int eqIdx = trimmed.indexOf('=');
            if (eqIdx <= 0) {
                throw new IllegalArgumentException(
                        iniPath.getFileName() + ":" + (i + 1) + " - 'key = value' 형식이 아닙니다: " + rawLine
                );
            }

            String key = trimmed.substring(0, eqIdx).trim();
            String rawVal = trimmed.substring(eqIdx + 1).trim();
            // For comma-separated multi-value keys, preserve per-item quotes for splitCommaList
            String value = ("source.root".equals(key) || "base.package".equals(key))
                    ? rawVal
                    : unquote(rawVal);

            if (!KNOWN_KEYS.contains(key)) {
                throw new IllegalArgumentException(
                        iniPath.getFileName() + ":" + (i + 1) + " - 알 수 없는 설정 키입니다: " + key
                );
            }
            result.put(key, value);
        }
        return result;
    }

    private static String unquote(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }

    private static Path resolvePath(Path baseDir, String rawPath) {
        boolean isWindows = File.separatorChar == '\\';
        String candidate = rawPath;

        if (!isWindows) {
            if (isWindowsAbsolutePath(candidate)) {
                throw new IllegalArgumentException(
                        "Windows 전용 경로는 현재 OS에서 사용할 수 없습니다: " + rawPath
                                + " (현재 OS에 맞는 경로 또는 상대 경로를 사용해 주세요.)"
                );
            }
            // Allow Windows-style relative separators (e.g. src\main\java) on macOS/Linux
            candidate = candidate.replace('\\', '/');
        }

        Path p = Paths.get(candidate);
        if (p.isAbsolute()) {
            return p.normalize();
        }
        return baseDir.resolve(p).normalize();
    }

    static boolean isWindowsAbsolutePath(String path) {
        if (path == null || path.length() < 2) {
            return false;
        }
        // Drive letter path: C:\... or C:/... or C:
        char first = path.charAt(0);
        boolean isDriveLetter = (first >= 'A' && first <= 'Z') || (first >= 'a' && first <= 'z');
        if (isDriveLetter && path.charAt(1) == ':') {
            return path.length() == 2 || path.charAt(2) == '\\' || path.charAt(2) == '/';
        }
        // UNC path: \\server\share
        return path.startsWith("\\\\");
    }

    private static int parsePositiveInt(String val, String key) {
        try {
            int n = Integer.parseInt(val);
            if (n < 1) {
                throw new IllegalArgumentException(key + " 값은 1 이상이어야 합니다: " + val);
            }
            return n;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " 값은 1 이상의 정수여야 합니다: " + val);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
