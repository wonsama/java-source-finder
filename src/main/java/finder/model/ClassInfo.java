package finder.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ClassInfo {

    public enum Kind {
        CLASS,
        INTERFACE,
        ENUM,
        RECORD,
        ANNOTATION
    }

    private final String fqn;
    private final String simpleName;
    private final String packageName;
    private final String relativeFilePath;
    private final Kind kind;
    private final boolean isAbstract;
    private final String enclosingClassFqn;
    private final List<String> explicitImports;
    private final List<String> wildcardImports;
    private final List<String> staticExplicitImports;
    private final List<String> staticWildcardImports;
    private final TypeRef superClassRef;
    private final List<TypeRef> interfaceRefs;
    private final boolean hasLombokGetter;
    private final boolean hasLombokSetter;

    private String resolvedSuperClassFqn;
    private final List<String> resolvedInterfaceFqns = new ArrayList<>();
    private final Map<String, FieldInfo> fields = new LinkedHashMap<>();
    private final List<MethodInfo> methods = new ArrayList<>();
    private final Map<String, List<MethodInfo>> methodsByName = new LinkedHashMap<>();
    private final Set<String> recordComponents = new LinkedHashSet<>();
    private boolean hasExplicitConstructor;

    public ClassInfo(
            String fqn,
            String simpleName,
            String packageName,
            String relativeFilePath,
            Kind kind,
            boolean isAbstract,
            String enclosingClassFqn,
            List<String> explicitImports,
            List<String> wildcardImports,
            List<String> staticExplicitImports,
            List<String> staticWildcardImports,
            TypeRef superClassRef,
            List<TypeRef> interfaceRefs,
            boolean hasLombokGetter,
            boolean hasLombokSetter
    ) {
        this.fqn = fqn;
        this.simpleName = simpleName;
        this.packageName = packageName;
        this.relativeFilePath = relativeFilePath;
        this.kind = kind;
        this.isAbstract = isAbstract;
        this.enclosingClassFqn = enclosingClassFqn;
        this.explicitImports = List.copyOf(explicitImports);
        this.wildcardImports = List.copyOf(wildcardImports);
        this.staticExplicitImports = List.copyOf(staticExplicitImports);
        this.staticWildcardImports = List.copyOf(staticWildcardImports);
        this.superClassRef = superClassRef;
        this.interfaceRefs = List.copyOf(interfaceRefs);
        this.hasLombokGetter = hasLombokGetter;
        this.hasLombokSetter = hasLombokSetter;
    }

    public String getFqn() {
        return fqn;
    }

    public String getSimpleName() {
        return simpleName;
    }

    public String getPackageName() {
        return packageName;
    }

    public String getRelativeFilePath() {
        return relativeFilePath;
    }

    public Kind getKind() {
        return kind;
    }

    public boolean isInterface() {
        return kind == Kind.INTERFACE;
    }

    public boolean isRecord() {
        return kind == Kind.RECORD;
    }

    public boolean isAbstract() {
        return isAbstract || kind == Kind.INTERFACE;
    }

    public String getEnclosingClassFqn() {
        return enclosingClassFqn;
    }

    public List<String> getExplicitImports() {
        return explicitImports;
    }

    public List<String> getWildcardImports() {
        return wildcardImports;
    }

    public List<String> getStaticExplicitImports() {
        return staticExplicitImports;
    }

    public List<String> getStaticWildcardImports() {
        return staticWildcardImports;
    }

    public TypeRef getSuperClassRef() {
        return superClassRef;
    }

    public List<TypeRef> getInterfaceRefs() {
        return interfaceRefs;
    }

    public boolean hasLombokGetter() {
        return hasLombokGetter;
    }

    public boolean hasLombokSetter() {
        return hasLombokSetter;
    }

    public String getResolvedSuperClassFqn() {
        return resolvedSuperClassFqn;
    }

    public void setResolvedSuperClassFqn(String resolvedSuperClassFqn) {
        this.resolvedSuperClassFqn = resolvedSuperClassFqn;
    }

    public List<String> getResolvedInterfaceFqns() {
        return Collections.unmodifiableList(resolvedInterfaceFqns);
    }

    public void addResolvedInterfaceFqn(String ifaceFqn) {
        if (!resolvedInterfaceFqns.contains(ifaceFqn)) {
            resolvedInterfaceFqns.add(ifaceFqn);
        }
    }

    public Map<String, FieldInfo> getFields() {
        return Collections.unmodifiableMap(fields);
    }

    public void addField(FieldInfo field) {
        fields.put(field.name(), field);
    }

    public FieldInfo getField(String name) {
        return fields.get(name);
    }

    public Set<String> getRecordComponents() {
        return Collections.unmodifiableSet(recordComponents);
    }

    public void addRecordComponent(String name) {
        recordComponents.add(name);
    }

    public List<MethodInfo> getMethods() {
        return Collections.unmodifiableList(methods);
    }

    public void addMethod(MethodInfo method) {
        methods.add(method);
        methodsByName.computeIfAbsent(method.name(), k -> new ArrayList<>()).add(method);
        if (method.constructor()) {
            hasExplicitConstructor = true;
        }
    }

    public List<MethodInfo> getMethodsByName(String name) {
        return methodsByName.getOrDefault(name, List.of());
    }

    public boolean hasExplicitConstructor() {
        return hasExplicitConstructor;
    }
}
