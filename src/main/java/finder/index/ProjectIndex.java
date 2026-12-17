package finder.index;

import finder.model.ClassInfo;
import finder.model.FieldInfo;
import finder.model.MethodInfo;
import finder.model.MethodKey;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class ProjectIndex {

    private final String basePackage;
    private final Map<String, ClassInfo> classesByFqn;
    private final Map<String, List<ClassInfo>> classesBySimpleName;
    private final Map<String, List<String>> directSubtypes;
    private final Map<MethodKey, MethodInfo> methodsByKey;

    public ProjectIndex(
            String basePackage,
            Map<String, ClassInfo> classesByFqn,
            Map<String, List<ClassInfo>> classesBySimpleName,
            Map<String, List<String>> directSubtypes,
            Map<MethodKey, MethodInfo> methodsByKey
    ) {
        this.basePackage = basePackage;
        this.classesByFqn = Collections.unmodifiableMap(new LinkedHashMap<>(classesByFqn));
        this.classesBySimpleName = Collections.unmodifiableMap(new LinkedHashMap<>(classesBySimpleName));
        this.directSubtypes = Collections.unmodifiableMap(new LinkedHashMap<>(directSubtypes));
        this.methodsByKey = Collections.unmodifiableMap(new LinkedHashMap<>(methodsByKey));
    }

    public String getBasePackage() {
        return basePackage;
    }

    public boolean isInBasePackage(String fqn) {
        return fqn != null && classesByFqn.containsKey(fqn);
    }

    public ClassInfo getClassByFqn(String fqn) {
        return fqn == null ? null : classesByFqn.get(fqn);
    }

    public List<ClassInfo> getClassesBySimpleName(String simpleName) {
        return classesBySimpleName.getOrDefault(simpleName, List.of());
    }

    public MethodInfo getMethod(MethodKey key) {
        return methodsByKey.get(key);
    }

    public int classCount() {
        return classesByFqn.size();
    }

    public ClassInfo resolveStartClass(String classNameInput) {
        ClassInfo exact = classesByFqn.get(classNameInput);
        if (exact != null) {
            return exact;
        }

        // Also try basePackage + "." + classNameInput
        String prefixed = basePackage + "." + classNameInput;
        ClassInfo withBase = classesByFqn.get(prefixed);
        if (withBase != null) {
            return withBase;
        }

        // Try simple name lookup
        List<ClassInfo> matches = classesBySimpleName.getOrDefault(classNameInput, List.of());
        if (matches.size() == 1) {
            return matches.get(0);
        }
        if (matches.size() > 1) {
            StringBuilder sb = new StringBuilder();
            sb.append("단순 클래스명 '").append(classNameInput)
                    .append("'에 해당하는 클래스가 여러 개 존재합니다. FQN으로 지정해 주세요:\n");
            for (ClassInfo candidate : matches) {
                sb.append("  - ").append(candidate.getFqn())
                        .append(" (").append(candidate.getRelativeFilePath()).append(")\n");
            }
            throw new IllegalArgumentException(sb.toString().trim());
        }

        // Try matching nested suffix like Outer.Inner
        List<ClassInfo> suffixMatches = new ArrayList<>();
        String dotSuffix = "." + classNameInput;
        for (ClassInfo info : classesByFqn.values()) {
            if (info.getFqn().endsWith(dotSuffix)) {
                suffixMatches.add(info);
            }
        }
        if (suffixMatches.size() == 1) {
            return suffixMatches.get(0);
        }
        if (suffixMatches.size() > 1) {
            StringBuilder sb = new StringBuilder();
            sb.append("클래스명 '").append(classNameInput)
                    .append("'에 해당하는 클래스가 여러 개 존재합니다. FQN으로 지정해 주세요:\n");
            for (ClassInfo candidate : suffixMatches) {
                sb.append("  - ").append(candidate.getFqn()).append("\n");
            }
            throw new IllegalArgumentException(sb.toString().trim());
        }

        throw new IllegalArgumentException(
                "패키지 '" + basePackage + "' 하위에서 클래스를 찾을 수 없습니다: " + classNameInput
        );
    }

    public MethodInfo resolveStartMethod(ClassInfo startClass, String methodNameInput, Integer overloadIndex) {
        String lookupName = methodNameInput;
        if (methodNameInput.equals(startClass.getSimpleName())) {
            lookupName = "<init>";
        }

        List<MethodInfo> candidates = startClass.getMethodsByName(lookupName);
        if (candidates.isEmpty() && "<init>".equals(lookupName)) {
            throw new IllegalArgumentException(
                    "클래스 '" + startClass.getFqn() + "'에 명시적으로 선언된 생성자가 없습니다."
            );
        }
        if (candidates.isEmpty()) {
            throw new IllegalArgumentException(
                    "클래스 '" + startClass.getFqn() + "'에서 메소드 '" + methodNameInput + "'을(를) 찾을 수 없습니다."
            );
        }

        if (overloadIndex != null) {
            if (overloadIndex < 1 || overloadIndex > candidates.size()) {
                throw new IllegalArgumentException(
                        formatOverloadList(
                                "오버로드 번호(" + overloadIndex + ")가 범위를 벗어났습니다 (1.." + candidates.size() + ").",
                                startClass,
                                candidates
                        )
                );
            }
            return candidates.get(overloadIndex - 1);
        }

        if (candidates.size() == 1) {
            return candidates.get(0);
        }

        throw new IllegalArgumentException(
                formatOverloadList(
                        "클래스 '" + startClass.getFqn() + "'에 동일한 이름의 메소드가 "
                                + candidates.size() + "개 존재합니다. settings.ini에서 overload.index = <1.."
                                + candidates.size() + "> 또는 start.method = " + methodNameInput + "#<번호>로 지정해 주세요:",
                        startClass,
                        candidates
                )
        );
    }

    private String formatOverloadList(String header, ClassInfo clazz, List<MethodInfo> candidates) {
        StringBuilder sb = new StringBuilder(header).append('\n');
        for (MethodInfo m : candidates) {
            sb.append("  ")
                    .append(m.declarationOrder())
                    .append(". ")
                    .append(m.signature())
                    .append("  (")
                    .append(clazz.getRelativeFilePath())
                    .append(":")
                    .append(m.declarationLine())
                    .append(")\n");
        }
        return sb.toString().trim();
    }

    public Optional<ClassInfo> resolveTypeName(String rawTypeName, ClassInfo contextClass) {
        if (rawTypeName == null || rawTypeName.isEmpty()) {
            return Optional.empty();
        }

        // 1. Direct FQN match
        ClassInfo direct = classesByFqn.get(rawTypeName);
        if (direct != null) {
            return Optional.of(direct);
        }

        if (contextClass == null) {
            return Optional.empty();
        }

        // 2. Same class or nested class inside contextClass / enclosing chain
        String currentFqn = contextClass.getFqn();
        while (currentFqn != null) {
            ClassInfo current = classesByFqn.get(currentFqn);
            if (current != null && current.getSimpleName().equals(rawTypeName)) {
                return Optional.of(current);
            }
            ClassInfo nested = classesByFqn.get(currentFqn + "." + rawTypeName);
            if (nested != null) {
                return Optional.of(nested);
            }
            currentFqn = current != null ? current.getEnclosingClassFqn() : null;
        }

        // 3. Explicit imports (handles both Foo and Outer.Inner where Outer is imported)
        int dotIdx = rawTypeName.indexOf('.');
        String firstSegment = dotIdx > 0 ? rawTypeName.substring(0, dotIdx) : rawTypeName;
        String remainder = dotIdx > 0 ? rawTypeName.substring(dotIdx) : "";

        for (String imp : contextClass.getExplicitImports()) {
            if (imp.endsWith("." + firstSegment) || imp.equals(firstSegment)) {
                ClassInfo found = classesByFqn.get(imp + remainder);
                if (found != null) {
                    return Optional.of(found);
                }
            }
        }

        // 4. Same package
        if (!contextClass.getPackageName().isEmpty()) {
            ClassInfo samePkg = classesByFqn.get(contextClass.getPackageName() + "." + rawTypeName);
            if (samePkg != null) {
                return Optional.of(samePkg);
            }
        }

        // 5. Wildcard imports
        for (String pkg : contextClass.getWildcardImports()) {
            ClassInfo found = classesByFqn.get(pkg + "." + rawTypeName);
            if (found != null) {
                return Optional.of(found);
            }
        }

        // 6. Nested class in superclass chain
        String superFqn = contextClass.getResolvedSuperClassFqn();
        Set<String> visited = new LinkedHashSet<>();
        while (superFqn != null && visited.add(superFqn)) {
            ClassInfo nestedInSuper = classesByFqn.get(superFqn + "." + rawTypeName);
            if (nestedInSuper != null) {
                return Optional.of(nestedInSuper);
            }
            ClassInfo superClass = classesByFqn.get(superFqn);
            superFqn = superClass != null ? superClass.getResolvedSuperClassFqn() : null;
        }

        return Optional.empty();
    }

    public FieldInfo findFieldInHierarchy(ClassInfo startClass, String fieldName) {
        if (startClass == null || fieldName == null) {
            return null;
        }
        Set<String> visited = new LinkedHashSet<>();
        Deque<ClassInfo> queue = new ArrayDeque<>();
        queue.add(startClass);

        while (!queue.isEmpty()) {
            ClassInfo current = queue.poll();
            if (!visited.add(current.getFqn())) {
                continue;
            }
            FieldInfo field = current.getField(fieldName);
            if (field != null) {
                return field;
            }
            if (current.getResolvedSuperClassFqn() != null) {
                ClassInfo sup = classesByFqn.get(current.getResolvedSuperClassFqn());
                if (sup != null) {
                    queue.add(sup);
                }
            }
            for (String ifaceFqn : current.getResolvedInterfaceFqns()) {
                ClassInfo iface = classesByFqn.get(ifaceFqn);
                if (iface != null) {
                    queue.add(iface);
                }
            }
        }
        return null;
    }

    public List<ClassInfo> findConcreteSubtypes(String typeFqn) {
        List<ClassInfo> result = new ArrayList<>();
        Set<String> visited = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.addAll(directSubtypes.getOrDefault(typeFqn, List.of()));

        while (!queue.isEmpty()) {
            String subFqn = queue.poll();
            if (!visited.add(subFqn)) {
                continue;
            }
            ClassInfo sub = classesByFqn.get(subFqn);
            if (sub == null) {
                continue;
            }
            if (!sub.isInterface() && !sub.isAbstract()) {
                result.add(sub);
            }
            queue.addAll(directSubtypes.getOrDefault(subFqn, List.of()));
        }
        return result;
    }

    public List<ClassInfo> findAllSubtypes(String typeFqn) {
        List<ClassInfo> result = new ArrayList<>();
        Set<String> visited = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.addAll(directSubtypes.getOrDefault(typeFqn, List.of()));

        while (!queue.isEmpty()) {
            String subFqn = queue.poll();
            if (!visited.add(subFqn)) {
                continue;
            }
            ClassInfo sub = classesByFqn.get(subFqn);
            if (sub != null) {
                result.add(sub);
                queue.addAll(directSubtypes.getOrDefault(subFqn, List.of()));
            }
        }
        return result;
    }
}
