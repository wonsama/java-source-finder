package finder.index;

import com.sun.source.tree.AnnotatedTypeTree;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ArrayTypeTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.ImportTree;
import com.sun.source.tree.LineMap;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ParameterizedTypeTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.StatementTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.tree.WildcardTree;
import com.sun.source.util.SourcePositions;
import finder.model.ClassInfo;
import finder.model.FieldInfo;
import finder.model.MethodInfo;
import finder.model.MethodKey;
import finder.model.ParamInfo;
import finder.model.TypeRef;
import finder.parser.JavaSourceParser.ParsedUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.lang.model.element.Modifier;

public final class ProjectIndexer {

    public ProjectIndex index(String basePackage, List<ParsedUnit> parsedUnits) {
        return index(List.of(basePackage), parsedUnits);
    }

    public ProjectIndex index(List<String> basePackages, List<ParsedUnit> parsedUnits) {
        Map<String, ClassInfo> classesByFqn = new LinkedHashMap<>();
        Map<String, List<ClassInfo>> classesBySimpleName = new LinkedHashMap<>();
        Map<MethodKey, MethodInfo> methodsByKey = new LinkedHashMap<>();
        List<String> duplicateWarnings = new ArrayList<>();

        // Pass 1: Index all classes, fields, methods, imports (first source.root wins on duplicate FQN)
        for (ParsedUnit unit : parsedUnits) {
            CompilationUnitTree cu = unit.compilationUnit();
            String packageName = cu.getPackageName() == null ? "" : cu.getPackageName().toString();
            ImportGroups imports = extractImports(cu);

            for (Tree typeDecl : cu.getTypeDecls()) {
                if (typeDecl instanceof ClassTree classTree) {
                    indexClassTree(
                            classTree,
                            packageName,
                            null,
                            unit,
                            imports,
                            classesByFqn,
                            classesBySimpleName,
                            methodsByKey,
                            duplicateWarnings
                    );
                }
            }
        }

        // Build temporary index to resolve type names in class hierarchy
        Map<String, List<String>> directSubtypes = new LinkedHashMap<>();
        ProjectIndex preliminary = new ProjectIndex(
                basePackages, classesByFqn, classesBySimpleName, directSubtypes, methodsByKey, duplicateWarnings
        );

        // Pass 2: Resolve superclass and implemented interfaces within basePackages
        for (ClassInfo classInfo : classesByFqn.values()) {
            if (classInfo.getSuperClassRef() != null && !classInfo.getSuperClassRef().isUnknown()) {
                preliminary.resolveTypeName(classInfo.getSuperClassRef().rawName(), classInfo)
                        .ifPresent(superClass -> {
                            classInfo.setResolvedSuperClassFqn(superClass.getFqn());
                            directSubtypes.computeIfAbsent(superClass.getFqn(), k -> new ArrayList<>())
                                    .add(classInfo.getFqn());
                        });
            }
            for (TypeRef ifaceRef : classInfo.getInterfaceRefs()) {
                preliminary.resolveTypeName(ifaceRef.rawName(), classInfo)
                        .ifPresent(iface -> {
                            classInfo.addResolvedInterfaceFqn(iface.getFqn());
                            directSubtypes.computeIfAbsent(iface.getFqn(), k -> new ArrayList<>())
                                    .add(classInfo.getFqn());
                        });
            }
        }

        return new ProjectIndex(
                basePackages, classesByFqn, classesBySimpleName, directSubtypes, methodsByKey, duplicateWarnings
        );
    }

    private void indexClassTree(
            ClassTree classTree,
            String packageName,
            String enclosingFqn,
            ParsedUnit unit,
            ImportGroups imports,
            Map<String, ClassInfo> classesByFqn,
            Map<String, List<ClassInfo>> classesBySimpleName,
            Map<MethodKey, MethodInfo> methodsByKey,
            List<String> duplicateWarnings
    ) {
        String simpleName = classTree.getSimpleName().toString();
        if (simpleName.isEmpty()) {
            return;
        }
        String fqn;
        if (enclosingFqn != null) {
            fqn = enclosingFqn + "." + simpleName;
        } else if (!packageName.isEmpty()) {
            fqn = packageName + "." + simpleName;
        } else {
            fqn = simpleName;
        }

        // Classpath precedence: first source.root wins on duplicate FQN
        if (classesByFqn.containsKey(fqn)) {
            duplicateWarnings.add(
                    "중복 클래스 FQN 무시 (앞선 source.root 우선): " + fqn + " (" + unit.filePath() + ")"
            );
            return;
        }

        ClassInfo.Kind kind = toClassKind(classTree.getKind());
        Set<Modifier> modifiers = classTree.getModifiers().getFlags();
        boolean isAbstract = modifiers.contains(Modifier.ABSTRACT) || kind == ClassInfo.Kind.INTERFACE;

        LombokFlags lombokFlags = inspectLombokAnnotations(classTree.getModifiers().getAnnotations());

        TypeRef superClassRef = classTree.getExtendsClause() != null
                ? toTypeRef(classTree.getExtendsClause())
                : null;
        List<TypeRef> interfaceRefs = new ArrayList<>();
        for (Tree implTree : classTree.getImplementsClause()) {
            interfaceRefs.add(toTypeRef(implTree));
        }

        ClassInfo classInfo = new ClassInfo(
                fqn,
                simpleName,
                packageName,
                unit.relativePath(),
                kind,
                isAbstract,
                enclosingFqn,
                imports.explicit(),
                imports.wildcard(),
                imports.staticExplicit(),
                imports.staticWildcard(),
                superClassRef,
                interfaceRefs,
                lombokFlags.getter(),
                lombokFlags.setter()
        );

        classesByFqn.put(fqn, classInfo);
        classesBySimpleName.computeIfAbsent(simpleName, k -> new ArrayList<>()).add(classInfo);

        Map<String, Integer> overloadCounters = new HashMap<>();
        CompilationUnitTree cu = unit.compilationUnit();
        SourcePositions positions = unit.sourcePositions();
        LineMap lineMap = cu.getLineMap();

        for (Tree member : classTree.getMembers()) {
            if (member instanceof VariableTree varTree) {
                boolean isStatic = varTree.getModifiers().getFlags().contains(Modifier.STATIC);
                String fieldName = varTree.getName().toString();
                TypeRef fieldType = toTypeRef(varTree.getType());
                classInfo.addField(new FieldInfo(fieldName, fieldType, isStatic));
                if (kind == ClassInfo.Kind.RECORD && !isStatic) {
                    classInfo.addRecordComponent(fieldName);
                }
            } else if (member instanceof MethodTree methodTree) {
                MethodInfo methodInfo = buildMethodInfo(
                        methodTree, classInfo, overloadCounters, cu, positions, lineMap
                );
                classInfo.addMethod(methodInfo);
                methodsByKey.put(methodInfo.key(), methodInfo);
            } else if (member instanceof ClassTree nestedClass) {
                indexClassTree(
                        nestedClass,
                        packageName,
                        fqn,
                        unit,
                        imports,
                        classesByFqn,
                        classesBySimpleName,
                        methodsByKey,
                        duplicateWarnings
                );
            }
        }
    }

    private MethodInfo buildMethodInfo(
            MethodTree methodTree,
            ClassInfo owner,
            Map<String, Integer> overloadCounters,
            CompilationUnitTree cu,
            SourcePositions positions,
            LineMap lineMap
    ) {
        String name = methodTree.getName().toString();
        boolean isConstructor = "<init>".equals(name);
        int declarationOrder = overloadCounters.merge(name, 1, Integer::sum);

        List<ParamInfo> params = new ArrayList<>();
        List<? extends VariableTree> paramTrees = methodTree.getParameters();
        for (int i = 0; i < paramTrees.size(); i++) {
            VariableTree paramTree = paramTrees.get(i);
            TypeRef paramType = toTypeRef(paramTree.getType());
            boolean isVarArgs = (i == paramTrees.size() - 1) && isVarArgsParam(paramTree);
            params.add(new ParamInfo(paramTree.getName().toString(), paramType, isVarArgs));
        }

        TypeRef returnType = isConstructor
                ? new TypeRef(owner.getFqn(), List.of(), 0)
                : toTypeRef(methodTree.getReturnType());

        Set<Modifier> flags = methodTree.getModifiers().getFlags();
        boolean isStatic = flags.contains(Modifier.STATIC);
        boolean isDefault = flags.contains(Modifier.DEFAULT);
        boolean isAbstract = flags.contains(Modifier.ABSTRACT)
                || (owner.isInterface() && methodTree.getBody() == null);

        boolean trivialAccessor = !isConstructor && isTrivialGetterOrSetter(
                name, params, returnType, methodTree.getBody(), owner
        );

        long startPos = positions.getStartPosition(cu, methodTree);
        long line = (startPos >= 0 && lineMap != null) ? lineMap.getLineNumber(startPos) : -1;

        MethodKey key = new MethodKey(owner.getFqn(), name, declarationOrder);
        return new MethodInfo(
                key,
                owner.getFqn(),
                name,
                declarationOrder,
                params,
                returnType,
                isConstructor,
                isStatic,
                isAbstract,
                isDefault,
                trivialAccessor,
                line,
                methodTree,
                cu,
                positions
        );
    }

    private static boolean isVarArgsParam(VariableTree paramTree) {
        if (paramTree.getType() == null || paramTree.getType().getKind() != Tree.Kind.ARRAY_TYPE) {
            return false;
        }
        String text = paramTree.toString();
        int nameIdx = text.lastIndexOf(paramTree.getName().toString());
        String beforeName = nameIdx > 0 ? text.substring(0, nameIdx) : text;
        return beforeName.contains("...");
    }

    public static boolean isGetterName(String name) {
        if (name == null) {
            return false;
        }
        if (name.length() > 3 && name.startsWith("get") && Character.isUpperCase(name.charAt(3))) {
            return true;
        }
        return name.length() > 2 && name.startsWith("is") && Character.isUpperCase(name.charAt(2));
    }

    public static boolean isSetterName(String name) {
        return name != null && name.length() > 3 && name.startsWith("set") && Character.isUpperCase(name.charAt(3));
    }

    public static String extractPropertyNameFromAccessor(String methodName) {
        if (methodName == null) {
            return null;
        }
        String raw = null;
        if (methodName.length() > 3 && (methodName.startsWith("get") || methodName.startsWith("set"))
                && Character.isUpperCase(methodName.charAt(3))) {
            raw = methodName.substring(3);
        } else if (methodName.length() > 2 && methodName.startsWith("is")
                && Character.isUpperCase(methodName.charAt(2))) {
            raw = methodName.substring(2);
        }
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        return Character.toLowerCase(raw.charAt(0)) + raw.substring(1);
    }

    private static boolean isTrivialGetterOrSetter(
            String name,
            List<ParamInfo> params,
            TypeRef returnType,
            BlockTree body,
            ClassInfo owner
    ) {
        if (body == null) {
            return false;
        }
        List<? extends StatementTree> statements = body.getStatements();

        // Getter: 0 params, non-void, name getXxx/isXxx (or record component), body is `return field;` or `return this.field;`
        if (params.isEmpty() && !returnType.isVoid()) {
            boolean matchesGetterPattern = isGetterName(name)
                    || (owner.isRecord() && owner.getRecordComponents().contains(name));
            if (matchesGetterPattern && statements.size() == 1 && statements.get(0) instanceof ReturnTree returnTree) {
                ExpressionTree expr = returnTree.getExpression();
                if (isSimpleFieldAccess(expr)) {
                    return true;
                }
            }
        }

        // Setter: 1 param, name setXxx, body is `this.field = param;` (optionally followed by `return this;`)
        if (params.size() == 1 && isSetterName(name)) {
            String paramName = params.get(0).name();
            if (statements.size() == 1 && isSimpleFieldAssignment(statements.get(0), paramName)) {
                return true;
            }
            if (statements.size() == 2
                    && isSimpleFieldAssignment(statements.get(0), paramName)
                    && isReturnThis(statements.get(1))) {
                return true;
            }
        }

        return false;
    }

    private static boolean isSimpleFieldAccess(ExpressionTree expr) {
        if (expr instanceof IdentifierTree) {
            return true;
        }
        if (expr instanceof MemberSelectTree ms) {
            return ms.getExpression() instanceof IdentifierTree id && "this".equals(id.getName().toString());
        }
        return false;
    }

    private static boolean isSimpleFieldAssignment(StatementTree stmt, String paramName) {
        if (!(stmt instanceof ExpressionStatementTree exprStmt)) {
            return false;
        }
        if (!(exprStmt.getExpression() instanceof AssignmentTree assign)) {
            return false;
        }
        if (!isSimpleFieldAccess(assign.getVariable())) {
            return false;
        }
        return assign.getExpression() instanceof IdentifierTree rhs && paramName.equals(rhs.getName().toString());
    }

    private static boolean isReturnThis(StatementTree stmt) {
        return stmt instanceof ReturnTree ret
                && ret.getExpression() instanceof IdentifierTree id
                && "this".equals(id.getName().toString());
    }

    private static ClassInfo.Kind toClassKind(Tree.Kind treeKind) {
        return switch (treeKind) {
            case INTERFACE -> ClassInfo.Kind.INTERFACE;
            case ENUM -> ClassInfo.Kind.ENUM;
            case RECORD -> ClassInfo.Kind.RECORD;
            case ANNOTATION_TYPE -> ClassInfo.Kind.ANNOTATION;
            default -> ClassInfo.Kind.CLASS;
        };
    }

    private record ImportGroups(
            List<String> explicit,
            List<String> wildcard,
            List<String> staticExplicit,
            List<String> staticWildcard
    ) {
    }

    private static ImportGroups extractImports(CompilationUnitTree cu) {
        List<String> explicit = new ArrayList<>();
        List<String> wildcard = new ArrayList<>();
        List<String> staticExplicit = new ArrayList<>();
        List<String> staticWildcard = new ArrayList<>();

        for (ImportTree imp : cu.getImports()) {
            String qualified = imp.getQualifiedIdentifier().toString();
            boolean isWildcard = qualified.endsWith(".*");
            String trimmed = isWildcard ? qualified.substring(0, qualified.length() - 2) : qualified;

            if (imp.isStatic()) {
                if (isWildcard) {
                    staticWildcard.add(trimmed);
                } else {
                    staticExplicit.add(trimmed);
                }
            } else {
                if (isWildcard) {
                    wildcard.add(trimmed);
                } else {
                    explicit.add(trimmed);
                }
            }
        }
        return new ImportGroups(explicit, wildcard, staticExplicit, staticWildcard);
    }

    private record LombokFlags(boolean getter, boolean setter) {
    }

    private static LombokFlags inspectLombokAnnotations(List<? extends AnnotationTree> annotations) {
        boolean getter = false;
        boolean setter = false;
        for (AnnotationTree ann : annotations) {
            String name = ann.getAnnotationType().toString();
            int lastDot = name.lastIndexOf('.');
            String simple = lastDot >= 0 ? name.substring(lastDot + 1) : name;
            switch (simple) {
                case "Getter", "Value" -> getter = true;
                case "Setter" -> setter = true;
                case "Data" -> {
                    getter = true;
                    setter = true;
                }
                default -> {
                    // ignore other annotations
                }
            }
        }
        return new LombokFlags(getter, setter);
    }

    public static TypeRef toTypeRef(Tree typeTree) {
        if (typeTree == null) {
            return TypeRef.VOID;
        }
        if (typeTree instanceof AnnotatedTypeTree annotated) {
            return toTypeRef(annotated.getUnderlyingType());
        }
        if (typeTree instanceof ArrayTypeTree arrayType) {
            TypeRef inner = toTypeRef(arrayType.getType());
            return new TypeRef(inner.rawName(), inner.typeArguments(), inner.arrayDimensions() + 1);
        }
        if (typeTree instanceof ParameterizedTypeTree paramType) {
            TypeRef base = toTypeRef(paramType.getType());
            List<TypeRef> args = new ArrayList<>();
            for (Tree arg : paramType.getTypeArguments()) {
                args.add(toTypeRef(arg));
            }
            return new TypeRef(base.rawName(), args, base.arrayDimensions());
        }
        if (typeTree instanceof WildcardTree wildcard) {
            return wildcard.getBound() != null ? toTypeRef(wildcard.getBound()) : TypeRef.UNKNOWN;
        }
        String raw = typeTree.toString();
        if ("void".equals(raw)) {
            return TypeRef.VOID;
        }
        return new TypeRef(raw, List.of(), 0);
    }
}
