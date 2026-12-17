package finder.resolver;

import com.sun.source.tree.ArrayAccessTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.TypeCastTree;
import finder.index.ProjectIndex;
import finder.index.ProjectIndexer;
import finder.model.ClassInfo;
import finder.model.FieldInfo;
import finder.model.MethodInfo;
import finder.model.ParamInfo;
import finder.model.TypeRef;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class TypeResolver {

    public static final class Scope {
        private final Scope parent;
        private final Map<String, TypeRef> variables = new HashMap<>();

        public Scope(Scope parent) {
            this.parent = parent;
        }

        public void define(String name, TypeRef type) {
            if (name != null && !name.isEmpty() && type != null && !type.isUnknown()) {
                variables.put(name, type);
            }
        }

        public TypeRef lookup(String name) {
            TypeRef local = variables.get(name);
            if (local != null) {
                return local;
            }
            return parent != null ? parent.lookup(name) : null;
        }
    }

    public record ResolvedCallTarget(
            String toClass,
            String toMethod,
            String viaInterface,
            MethodInfo targetMethod
    ) {
    }

    private final ProjectIndex index;

    public TypeResolver(ProjectIndex index) {
        this.index = index;
    }

    public TypeRef inferExpressionType(ExpressionTree expr, ClassInfo contextClass, Scope scope) {
        if (expr == null) {
            return TypeRef.UNKNOWN;
        }

        if (expr instanceof ParenthesizedTree paren) {
            return inferExpressionType(paren.getExpression(), contextClass, scope);
        }

        if (expr instanceof TypeCastTree cast) {
            return ProjectIndexer.toTypeRef(cast.getType());
        }

        if (expr instanceof NewClassTree newClass) {
            return ProjectIndexer.toTypeRef(newClass.getIdentifier());
        }

        if (expr instanceof ConditionalExpressionTree cond) {
            TypeRef trueType = inferExpressionType(cond.getTrueExpression(), contextClass, scope);
            if (!trueType.isUnknown()) {
                return trueType;
            }
            return inferExpressionType(cond.getFalseExpression(), contextClass, scope);
        }

        if (expr instanceof ArrayAccessTree arrayAccess) {
            TypeRef arrType = inferExpressionType(arrayAccess.getExpression(), contextClass, scope);
            return arrType.elementType();
        }

        if (expr instanceof LiteralTree literal) {
            return inferLiteralType(literal);
        }

        if (expr instanceof IdentifierTree id) {
            return inferIdentifierType(id.getName().toString(), contextClass, scope);
        }

        if (expr instanceof MemberSelectTree select) {
            return inferMemberSelectType(select, contextClass, scope);
        }

        if (expr instanceof MethodInvocationTree invocation) {
            return inferMethodInvocationReturnType(invocation, contextClass, scope);
        }

        return TypeRef.UNKNOWN;
    }

    private TypeRef inferLiteralType(LiteralTree literal) {
        return switch (literal.getKind()) {
            case STRING_LITERAL -> new TypeRef("String", List.of(), 0);
            case INT_LITERAL -> new TypeRef("int", List.of(), 0);
            case LONG_LITERAL -> new TypeRef("long", List.of(), 0);
            case FLOAT_LITERAL -> new TypeRef("float", List.of(), 0);
            case DOUBLE_LITERAL -> new TypeRef("double", List.of(), 0);
            case BOOLEAN_LITERAL -> new TypeRef("boolean", List.of(), 0);
            case CHAR_LITERAL -> new TypeRef("char", List.of(), 0);
            default -> TypeRef.UNKNOWN;
        };
    }

    private TypeRef inferIdentifierType(String name, ClassInfo contextClass, Scope scope) {
        if ("this".equals(name)) {
            return contextClass != null ? new TypeRef(contextClass.getFqn(), List.of(), 0) : TypeRef.UNKNOWN;
        }
        if ("super".equals(name)) {
            if (contextClass != null && contextClass.getResolvedSuperClassFqn() != null) {
                return new TypeRef(contextClass.getResolvedSuperClassFqn(), List.of(), 0);
            }
            return TypeRef.UNKNOWN;
        }

        // 1. Local variable or parameter
        if (scope != null) {
            TypeRef local = scope.lookup(name);
            if (local != null) {
                return local;
            }
        }

        // 2. Field in contextClass or its hierarchy / enclosing classes
        ClassInfo current = contextClass;
        while (current != null) {
            FieldLookup fieldLookup = findFieldWithOwnerInHierarchy(current, name);
            if (fieldLookup != null) {
                return qualifyTypeRef(fieldLookup.field().type(), fieldLookup.owner());
            }
            current = current.getEnclosingClassFqn() != null
                    ? index.getClassByFqn(current.getEnclosingClassFqn())
                    : null;
        }

        // 3. Class name (for static method/field access)
        Optional<ClassInfo> resolvedClass = index.resolveTypeName(name, contextClass);
        if (resolvedClass.isPresent()) {
            return new TypeRef(resolvedClass.get().getFqn(), List.of(), 0);
        }

        return TypeRef.UNKNOWN;
    }

    private TypeRef inferMemberSelectType(MemberSelectTree select, ClassInfo contextClass, Scope scope) {
        ExpressionTree receiver = select.getExpression();
        String memberName = select.getIdentifier().toString();

        // Outer.this
        if ("this".equals(memberName) && isStaticNameChain(receiver)) {
            Optional<ClassInfo> outer = index.resolveTypeName(receiver.toString(), contextClass);
            if (outer.isPresent()) {
                return new TypeRef(outer.get().getFqn(), List.of(), 0);
            }
        }

        // Only stringify select when it could be a qualified class name (e.g. com.example.Foo or Outer.Inner)
        if (isStaticNameChain(receiver)) {
            String fullText = select.toString();
            Optional<ClassInfo> asClass = index.resolveTypeName(fullText, contextClass);
            if (asClass.isPresent()) {
                return new TypeRef(asClass.get().getFqn(), List.of(), 0);
            }
        }

        TypeRef receiverType = inferExpressionType(receiver, contextClass, scope);
        Optional<ClassInfo> receiverClass = resolveClassInfo(receiverType, contextClass);
        if (receiverClass.isPresent()) {
            FieldLookup fieldLookup = findFieldWithOwnerInHierarchy(receiverClass.get(), memberName);
            if (fieldLookup != null) {
                return qualifyTypeRef(fieldLookup.field().type(), fieldLookup.owner());
            }
        }
        return TypeRef.UNKNOWN;
    }

    private static boolean isStaticNameChain(ExpressionTree expr) {
        ExpressionTree cur = expr;
        while (cur instanceof MemberSelectTree ms) {
            cur = ms.getExpression();
        }
        if (cur instanceof IdentifierTree id) {
            String name = id.getName().toString();
            return !"this".equals(name) && !"super".equals(name);
        }
        return false;
    }

    private TypeRef inferMethodInvocationReturnType(
            MethodInvocationTree invocation,
            ClassInfo contextClass,
            Scope scope
    ) {
        ExpressionTree methodSelect = invocation.getMethodSelect();
        List<? extends ExpressionTree> args = invocation.getArguments();

        if (methodSelect instanceof IdentifierTree id) {
            String methodName = id.getName().toString();
            if ("this".equals(methodName) || "super".equals(methodName)) {
                return TypeRef.VOID;
            }
            Optional<MethodInfo> found = findMethodInContextOrStaticImports(methodName, args, contextClass, scope);
            if (found.isPresent()) {
                ClassInfo owner = index.getClassByFqn(found.get().className());
                return qualifyTypeRef(found.get().returnType(), owner != null ? owner : contextClass);
            }
            // Fallback: implicit getter / record accessor on contextClass
            return inferAccessorReturnType(contextClass, methodName, args.size());
        }

        if (methodSelect instanceof MemberSelectTree select) {
            ExpressionTree receiver = select.getExpression();
            String methodName = select.getIdentifier().toString();
            TypeRef receiverType = inferExpressionType(receiver, contextClass, scope);
            if (receiverType.isUnknown()) {
                return TypeRef.UNKNOWN;
            }

            // 1. Check if receiver is a class in basePackage
            Optional<ClassInfo> targetClassOpt = resolveClassInfo(receiverType, contextClass);
            if (targetClassOpt.isPresent()) {
                ClassInfo targetClass = targetClassOpt.get();
                Optional<MethodInfo> matched = matchMethodInHierarchy(targetClass, methodName, args, contextClass, scope);
                if (matched.isPresent()) {
                    ClassInfo owner = index.getClassByFqn(matched.get().className());
                    return qualifyTypeRef(matched.get().returnType(), owner != null ? owner : targetClass);
                }
                // Lombok @Getter / @Data / record accessor return type inference (for chained calls!)
                TypeRef accessorType = inferAccessorReturnType(targetClass, methodName, args.size());
                if (!accessorType.isUnknown()) {
                    return accessorType;
                }
            }

            // 2. JDK standard container/wrapper type-argument unwrapping (Optional<T>, List<T>, Map<K, V>, etc.)
            return inferStandardContainerReturnType(receiverType, methodName, args.size());
        }

        return TypeRef.UNKNOWN;
    }

    private TypeRef inferAccessorReturnType(ClassInfo targetClass, String methodName, int argCount) {
        if (targetClass == null || argCount != 0) {
            return TypeRef.UNKNOWN;
        }
        // Record component accessor: rec.customer()
        if (targetClass.isRecord() && targetClass.getRecordComponents().contains(methodName)) {
            FieldInfo f = targetClass.getField(methodName);
            if (f != null) {
                return qualifyTypeRef(f.type(), targetClass);
            }
        }
        // Standard or Lombok getter: obj.getCustomer() / obj.isActive()
        if (ProjectIndexer.isGetterName(methodName)) {
            String propName = ProjectIndexer.extractPropertyNameFromAccessor(methodName);
            if (propName != null) {
                FieldLookup fieldLookup = findFieldWithOwnerInHierarchy(targetClass, propName);
                if (fieldLookup != null) {
                    return qualifyTypeRef(fieldLookup.field().type(), fieldLookup.owner());
                }
            }
        }
        return TypeRef.UNKNOWN;
    }

    private record FieldLookup(ClassInfo owner, FieldInfo field) {
    }

    private FieldLookup findFieldWithOwnerInHierarchy(ClassInfo startClass, String fieldName) {
        if (startClass == null || fieldName == null) {
            return null;
        }
        // Fast-path: no resolved hierarchy inside basePackage
        if (startClass.getResolvedSuperClassFqn() == null && startClass.getResolvedInterfaceFqns().isEmpty()) {
            FieldInfo direct = startClass.getField(fieldName);
            return direct != null ? new FieldLookup(startClass, direct) : null;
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
                return new FieldLookup(current, field);
            }
            if (current.getResolvedSuperClassFqn() != null) {
                ClassInfo sup = index.getClassByFqn(current.getResolvedSuperClassFqn());
                if (sup != null) {
                    queue.add(sup);
                }
            }
            for (String ifaceFqn : current.getResolvedInterfaceFqns()) {
                ClassInfo iface = index.getClassByFqn(ifaceFqn);
                if (iface != null) {
                    queue.add(iface);
                }
            }
        }
        return null;
    }

    private TypeRef qualifyTypeRef(TypeRef typeRef, ClassInfo declaringClass) {
        if (typeRef == null || typeRef.isUnknown() || typeRef.isVoid() || declaringClass == null) {
            return typeRef == null ? TypeRef.UNKNOWN : typeRef;
        }
        String qualifiedRaw = index.resolveTypeName(typeRef.rawName(), declaringClass)
                .map(ClassInfo::getFqn)
                .orElse(typeRef.rawName());

        List<TypeRef> qualifiedArgs = List.of();
        if (!typeRef.typeArguments().isEmpty()) {
            qualifiedArgs = new ArrayList<>(typeRef.typeArguments().size());
            for (TypeRef arg : typeRef.typeArguments()) {
                qualifiedArgs.add(qualifyTypeRef(arg, declaringClass));
            }
        }
        return new TypeRef(qualifiedRaw, qualifiedArgs, typeRef.arrayDimensions());
    }

    private TypeRef inferStandardContainerReturnType(TypeRef receiverType, String methodName, int argCount) {
        String raw = simpleTypeName(receiverType.rawName());
        List<TypeRef> typeArgs = receiverType.typeArguments();
        if (typeArgs.isEmpty()) {
            return TypeRef.UNKNOWN;
        }

        return switch (raw) {
            case "Optional" -> switch (methodName) {
                case "get", "orElse", "orElseGet", "orElseThrow" -> typeArgs.get(0);
                case "filter" -> receiverType;
                default -> TypeRef.UNKNOWN;
            };
            case "List", "ArrayList", "LinkedList", "CopyOnWriteArrayList" -> switch (methodName) {
                case "get", "remove" -> typeArgs.get(0);
                case "stream", "parallelStream" -> new TypeRef("Stream", List.of(typeArgs.get(0)), 0);
                case "iterator", "listIterator" -> new TypeRef("Iterator", List.of(typeArgs.get(0)), 0);
                default -> TypeRef.UNKNOWN;
            };
            case "Set", "HashSet", "LinkedHashSet", "TreeSet", "Collection", "Iterable", "Queue", "Deque", "ArrayDeque" ->
                    switch (methodName) {
                        case "stream", "parallelStream" -> new TypeRef("Stream", List.of(typeArgs.get(0)), 0);
                        case "iterator" -> new TypeRef("Iterator", List.of(typeArgs.get(0)), 0);
                        case "peek", "poll", "pop", "getFirst", "getLast", "first", "last" -> typeArgs.get(0);
                        default -> TypeRef.UNKNOWN;
                    };
            case "Iterator", "ListIterator", "Enumeration" ->
                    ("next".equals(methodName) || "previous".equals(methodName) || "nextElement".equals(methodName))
                            ? typeArgs.get(0) : TypeRef.UNKNOWN;
            case "Stream" -> switch (methodName) {
                case "filter", "distinct", "sorted", "limit", "skip", "peek", "sequential", "parallel" -> receiverType;
                case "findFirst", "findAny" -> new TypeRef("Optional", List.of(typeArgs.get(0)), 0);
                case "toList" -> new TypeRef("List", List.of(typeArgs.get(0)), 0);
                default -> TypeRef.UNKNOWN;
            };
            case "Map", "HashMap", "LinkedHashMap", "TreeMap", "ConcurrentHashMap" -> {
                if (typeArgs.size() >= 2) {
                    yield switch (methodName) {
                        case "get", "getOrDefault", "remove", "put", "putIfAbsent", "computeIfAbsent" -> typeArgs.get(1);
                        case "values" -> new TypeRef("Collection", List.of(typeArgs.get(1)), 0);
                        case "keySet" -> new TypeRef("Set", List.of(typeArgs.get(0)), 0);
                        default -> TypeRef.UNKNOWN;
                    };
                }
                yield TypeRef.UNKNOWN;
            }
            case "Supplier", "Future", "CompletableFuture", "AtomicReference", "ThreadLocal", "Provider" ->
                    ("get".equals(methodName) || "join".equals(methodName) || "getNow".equals(methodName))
                            ? typeArgs.get(0) : TypeRef.UNKNOWN;
            default -> TypeRef.UNKNOWN;
        };
    }

    public List<ResolvedCallTarget> resolveMethodInvocation(
            MethodInvocationTree invocation,
            ClassInfo contextClass,
            Scope scope
    ) {
        ExpressionTree methodSelect = invocation.getMethodSelect();
        List<? extends ExpressionTree> args = invocation.getArguments();

        if (methodSelect instanceof IdentifierTree id) {
            String methodName = id.getName().toString();

            // Constructor chaining this(...) / super(...) targets <init> and is excluded from tracking
            if ("this".equals(methodName) || "super".equals(methodName)) {
                return List.of();
            }

            // Unqualified call in current class, superclass, enclosing classes, or static imports
            return resolveUnqualifiedCall(methodName, args, contextClass, scope);
        }

        if (methodSelect instanceof MemberSelectTree select) {
            ExpressionTree receiver = select.getExpression();
            String methodName = select.getIdentifier().toString();

            // super.method(...)
            if (receiver instanceof IdentifierTree id && "super".equals(id.getName().toString())) {
                ClassInfo superClass = index.getClassByFqn(contextClass.getResolvedSuperClassFqn());
                if (superClass == null) {
                    return List.of();
                }
                return dispatchOnTargetClass(superClass, methodName, args, contextClass, scope, false);
            }

            TypeRef receiverType = inferExpressionType(receiver, contextClass, scope);
            Optional<ClassInfo> targetClassOpt = resolveClassInfo(receiverType, contextClass);
            if (targetClassOpt.isEmpty()) {
                return List.of();
            }
            return dispatchOnTargetClass(targetClassOpt.get(), methodName, args, contextClass, scope, true);
        }

        return List.of();
    }

    public List<ResolvedCallTarget> resolveMemberReference(
            MemberReferenceTree memberRef,
            ClassInfo contextClass,
            Scope scope
    ) {
        // Constructor reference (Foo::new) targets <init> and is excluded from tracking
        if (memberRef.getMode() == MemberReferenceTree.ReferenceMode.NEW) {
            return List.of();
        }

        TypeRef qualifierType = inferExpressionType(memberRef.getQualifierExpression(), contextClass, scope);
        Optional<ClassInfo> targetClassOpt = resolveClassInfo(qualifierType, contextClass);
        if (targetClassOpt.isEmpty()) {
            return List.of();
        }
        ClassInfo targetClass = targetClassOpt.get();

        String methodName = memberRef.getName().toString();
        List<MethodInfo> candidates = findAllMethodsByNameInHierarchy(targetClass, methodName);
        if (candidates.isEmpty()) {
            return List.of();
        }

        List<ResolvedCallTarget> results = new ArrayList<>();
        for (MethodInfo m : candidates) {
            if (m.trivialAccessor() || "<init>".equals(m.name())) {
                continue;
            }
            if (targetClass.isInterface() || m.isAbstract() || !m.hasBody()) {
                results.addAll(dispatchAbstractOrInterface(targetClass, m, null, contextClass, scope));
            } else {
                results.add(new ResolvedCallTarget(m.className(), m.name(), null, m));
            }
        }
        return deduplicateTargets(results);
    }

    private List<ResolvedCallTarget> resolveUnqualifiedCall(
            String methodName,
            List<? extends ExpressionTree> args,
            ClassInfo contextClass,
            Scope scope
    ) {
        // 1. Search contextClass and enclosing classes (including their superclasses/interfaces)
        ClassInfo current = contextClass;
        while (current != null) {
            Optional<MethodInfo> matched = matchMethodInHierarchy(current, methodName, args, contextClass, scope);
            if (matched.isPresent()) {
                return dispatchMatchedMethod(current, matched.get(), args, contextClass, scope, true);
            }
            current = current.getEnclosingClassFqn() != null
                    ? index.getClassByFqn(current.getEnclosingClassFqn())
                    : null;
        }

        // 2. Search explicit static imports: import static com.pkg.Util.helper;
        for (String staticImp : contextClass.getStaticExplicitImports()) {
            int lastDot = staticImp.lastIndexOf('.');
            if (lastDot <= 0) {
                continue;
            }
            String importedMethod = staticImp.substring(lastDot + 1);
            if (!importedMethod.equals(methodName)) {
                continue;
            }
            String ownerFqn = staticImp.substring(0, lastDot);
            ClassInfo ownerClass = index.getClassByFqn(ownerFqn);
            if (ownerClass != null) {
                Optional<MethodInfo> matched = matchMethodInHierarchy(ownerClass, methodName, args, contextClass, scope);
                if (matched.isPresent()) {
                    return dispatchMatchedMethod(ownerClass, matched.get(), args, contextClass, scope, false);
                }
            }
        }

        // 3. Search wildcard static imports: import static com.pkg.Util.*;
        for (String ownerFqn : contextClass.getStaticWildcardImports()) {
            ClassInfo ownerClass = index.getClassByFqn(ownerFqn);
            if (ownerClass != null) {
                Optional<MethodInfo> matched = matchMethodInHierarchy(ownerClass, methodName, args, contextClass, scope);
                if (matched.isPresent()) {
                    return dispatchMatchedMethod(ownerClass, matched.get(), args, contextClass, scope, false);
                }
            }
        }

        return List.of();
    }

    private List<ResolvedCallTarget> dispatchOnTargetClass(
            ClassInfo targetClass,
            String methodName,
            List<? extends ExpressionTree> args,
            ClassInfo contextClass,
            Scope scope,
            boolean allowPolymorphicDispatch
    ) {
        Optional<MethodInfo> matched = matchMethodInHierarchy(targetClass, methodName, args, contextClass, scope);
        if (matched.isEmpty()) {
            // Unresolved call on targetClass (e.g. Lombok getter/setter, record accessor, Object.toString) -> skip
            return List.of();
        }
        return dispatchMatchedMethod(targetClass, matched.get(), args, contextClass, scope, allowPolymorphicDispatch);
    }

    private List<ResolvedCallTarget> dispatchMatchedMethod(
            ClassInfo targetClass,
            MethodInfo method,
            List<? extends ExpressionTree> args,
            ClassInfo contextClass,
            Scope scope,
            boolean allowPolymorphicDispatch
    ) {
        if (method.trivialAccessor()) {
            return List.of();
        }

        // Interface or abstract method dispatch into concrete implementations
        if (allowPolymorphicDispatch && (targetClass.isInterface() || method.isAbstract() || !method.hasBody())) {
            return dispatchAbstractOrInterface(targetClass, method, args, contextClass, scope);
        }

        return List.of(new ResolvedCallTarget(method.className(), method.name(), null, method));
    }

    private List<ResolvedCallTarget> dispatchAbstractOrInterface(
            ClassInfo abstractOrInterface,
            MethodInfo declaredMethod,
            List<? extends ExpressionTree> args,
            ClassInfo contextClass,
            Scope scope
    ) {
        List<ClassInfo> concreteSubtypes = index.findConcreteSubtypes(abstractOrInterface.getFqn());
        List<ResolvedCallTarget> targets = new ArrayList<>();
        boolean sawAnySubtypeMethod = false;

        for (ClassInfo subtype : concreteSubtypes) {
            Optional<MethodInfo> implOpt = (args != null)
                    ? matchMethodInHierarchy(subtype, declaredMethod.name(), args, contextClass, scope)
                    : matchMethodByArityInHierarchy(subtype, declaredMethod.name(), declaredMethod.parameters().size());

            if (implOpt.isPresent()) {
                MethodInfo impl = implOpt.get();
                sawAnySubtypeMethod = true;
                if (impl.trivialAccessor()) {
                    continue;
                }
                if (impl.hasBody()) {
                    String via = abstractOrInterface.getFqn().equals(impl.className())
                            ? null
                            : abstractOrInterface.getFqn();
                    targets.add(new ResolvedCallTarget(impl.className(), impl.name(), via, impl));
                }
            }
        }

        if (!targets.isEmpty()) {
            return deduplicateTargets(targets);
        }

        // All implementations were trivial getters/setters -> exclude completely
        if (sawAnySubtypeMethod) {
            return List.of();
        }

        // If interface has a default method body and no overriding subtype
        if (declaredMethod.isDefault() && declaredMethod.hasBody()) {
            return List.of(new ResolvedCallTarget(
                    declaredMethod.className(), declaredMethod.name(), null, declaredMethod
            ));
        }

        // No implementation in basePackage (e.g. Mapper / JPA Repository interface):
        // Exclude if signature is clearly a getter/setter, otherwise keep as boundary leaf
        if (isAbstractAccessorSignature(declaredMethod)) {
            return List.of();
        }

        return List.of(new ResolvedCallTarget(
                declaredMethod.className(), declaredMethod.name(), null, declaredMethod
        ));
    }

    private static boolean isAbstractAccessorSignature(MethodInfo method) {
        if (method.parameters().isEmpty() && !method.returnType().isVoid()
                && ProjectIndexer.isGetterName(method.name())) {
            return true;
        }
        return method.parameters().size() == 1
                && method.returnType().isVoid()
                && ProjectIndexer.isSetterName(method.name());
    }

    private Optional<MethodInfo> findMethodInContextOrStaticImports(
            String methodName,
            List<? extends ExpressionTree> args,
            ClassInfo contextClass,
            Scope scope
    ) {
        ClassInfo current = contextClass;
        while (current != null) {
            Optional<MethodInfo> matched = matchMethodInHierarchy(current, methodName, args, contextClass, scope);
            if (matched.isPresent()) {
                return matched;
            }
            current = current.getEnclosingClassFqn() != null
                    ? index.getClassByFqn(current.getEnclosingClassFqn())
                    : null;
        }
        for (String staticImp : contextClass.getStaticExplicitImports()) {
            int lastDot = staticImp.lastIndexOf('.');
            if (lastDot > 0 && staticImp.substring(lastDot + 1).equals(methodName)) {
                ClassInfo owner = index.getClassByFqn(staticImp.substring(0, lastDot));
                if (owner != null) {
                    Optional<MethodInfo> matched = matchMethodInHierarchy(owner, methodName, args, contextClass, scope);
                    if (matched.isPresent()) {
                        return matched;
                    }
                }
            }
        }
        for (String ownerFqn : contextClass.getStaticWildcardImports()) {
            ClassInfo owner = index.getClassByFqn(ownerFqn);
            if (owner != null) {
                Optional<MethodInfo> matched = matchMethodInHierarchy(owner, methodName, args, contextClass, scope);
                if (matched.isPresent()) {
                    return matched;
                }
            }
        }
        return Optional.empty();
    }

    private Optional<MethodInfo> matchMethodInHierarchy(
            ClassInfo startClass,
            String methodName,
            List<? extends ExpressionTree> args,
            ClassInfo contextClass,
            Scope scope
    ) {
        if (startClass == null) {
            return Optional.empty();
        }
        // Fast-path: no resolved hierarchy inside basePackage
        if (startClass.getResolvedSuperClassFqn() == null && startClass.getResolvedInterfaceFqns().isEmpty()) {
            return selectBestOverload(startClass.getMethodsByName(methodName), args, contextClass, scope);
        }
        Set<String> visited = new LinkedHashSet<>();
        Deque<ClassInfo> queue = new ArrayDeque<>();
        queue.add(startClass);

        while (!queue.isEmpty()) {
            ClassInfo current = queue.poll();
            if (!visited.add(current.getFqn())) {
                continue;
            }
            List<MethodInfo> candidates = current.getMethodsByName(methodName);
            Optional<MethodInfo> matched = selectBestOverload(candidates, args, contextClass, scope);
            if (matched.isPresent()) {
                return matched;
            }
            if (current.getResolvedSuperClassFqn() != null) {
                ClassInfo sup = index.getClassByFqn(current.getResolvedSuperClassFqn());
                if (sup != null) {
                    queue.add(sup);
                }
            }
            for (String ifaceFqn : current.getResolvedInterfaceFqns()) {
                ClassInfo iface = index.getClassByFqn(ifaceFqn);
                if (iface != null) {
                    queue.add(iface);
                }
            }
        }
        return Optional.empty();
    }

    private Optional<MethodInfo> matchMethodByArityInHierarchy(
            ClassInfo startClass,
            String methodName,
            int arity
    ) {
        if (startClass == null) {
            return Optional.empty();
        }
        if (startClass.getResolvedSuperClassFqn() == null && startClass.getResolvedInterfaceFqns().isEmpty()) {
            for (MethodInfo m : startClass.getMethodsByName(methodName)) {
                if (m.matchesArity(arity)) {
                    return Optional.of(m);
                }
            }
            return Optional.empty();
        }
        Set<String> visited = new LinkedHashSet<>();
        Deque<ClassInfo> queue = new ArrayDeque<>();
        queue.add(startClass);

        while (!queue.isEmpty()) {
            ClassInfo current = queue.poll();
            if (!visited.add(current.getFqn())) {
                continue;
            }
            for (MethodInfo m : current.getMethodsByName(methodName)) {
                if (m.matchesArity(arity)) {
                    return Optional.of(m);
                }
            }
            if (current.getResolvedSuperClassFqn() != null) {
                ClassInfo sup = index.getClassByFqn(current.getResolvedSuperClassFqn());
                if (sup != null) {
                    queue.add(sup);
                }
            }
            for (String ifaceFqn : current.getResolvedInterfaceFqns()) {
                ClassInfo iface = index.getClassByFqn(ifaceFqn);
                if (iface != null) {
                    queue.add(iface);
                }
            }
        }
        return Optional.empty();
    }

    private List<MethodInfo> findAllMethodsByNameInHierarchy(ClassInfo startClass, String methodName) {
        List<MethodInfo> result = new ArrayList<>();
        Set<String> visited = new LinkedHashSet<>();
        Deque<ClassInfo> queue = new ArrayDeque<>();
        queue.add(startClass);

        while (!queue.isEmpty()) {
            ClassInfo current = queue.poll();
            if (!visited.add(current.getFqn())) {
                continue;
            }
            List<MethodInfo> methods = current.getMethodsByName(methodName);
            if (!methods.isEmpty()) {
                result.addAll(methods);
                continue;
            }
            if (current.getResolvedSuperClassFqn() != null) {
                ClassInfo sup = index.getClassByFqn(current.getResolvedSuperClassFqn());
                if (sup != null) {
                    queue.add(sup);
                }
            }
            for (String ifaceFqn : current.getResolvedInterfaceFqns()) {
                ClassInfo iface = index.getClassByFqn(ifaceFqn);
                if (iface != null) {
                    queue.add(iface);
                }
            }
        }
        return result;
    }

    private Optional<MethodInfo> selectBestOverload(
            List<MethodInfo> candidates,
            List<? extends ExpressionTree> args,
            ClassInfo contextClass,
            Scope scope
    ) {
        if (candidates.isEmpty()) {
            return Optional.empty();
        }

        List<MethodInfo> exactArity = new ArrayList<>();
        List<MethodInfo> varArgMatches = new ArrayList<>();
        for (MethodInfo m : candidates) {
            if (!m.hasVarArgs() && m.parameters().size() == args.size()) {
                exactArity.add(m);
            } else if (m.hasVarArgs() && m.matchesArity(args.size())) {
                varArgMatches.add(m);
            }
        }

        List<MethodInfo> pool = !exactArity.isEmpty() ? exactArity : varArgMatches;
        if (pool.isEmpty()) {
            return Optional.empty();
        }
        if (pool.size() == 1) {
            return Optional.of(pool.get(0));
        }

        // Infer argument types to pick best overload
        List<TypeRef> argTypes = new ArrayList<>(args.size());
        for (ExpressionTree arg : args) {
            argTypes.add(inferExpressionType(arg, contextClass, scope));
        }

        MethodInfo best = pool.get(0);
        int bestScore = Integer.MIN_VALUE;
        for (MethodInfo candidate : pool) {
            int score = scoreOverload(candidate, argTypes, contextClass);
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return Optional.of(best);
    }

    private int scoreOverload(MethodInfo candidate, List<TypeRef> argTypes, ClassInfo contextClass) {
        int score = 0;
        List<ParamInfo> params = candidate.parameters();
        for (int i = 0; i < argTypes.size(); i++) {
            TypeRef argType = argTypes.get(i);
            if (argType.isUnknown()) {
                continue;
            }
            int paramIdx = Math.min(i, params.size() - 1);
            ParamInfo param = params.get(paramIdx);
            TypeRef paramType = (param.varArgs() && i >= params.size() - 1 && param.type().arrayDimensions() > 0)
                    ? param.type().elementType()
                    : param.type();

            String argSimple = simpleTypeName(argType.rawName());
            String paramSimple = simpleTypeName(paramType.rawName());

            if (argSimple.equals(paramSimple)) {
                score += 10;
            } else if (isBoxedMatch(argSimple, paramSimple)) {
                score += 7;
            } else if (isSubtypeOf(argType, paramType, contextClass)) {
                score += 5;
            } else if ("Object".equals(paramSimple)) {
                score += 1;
            }
        }
        return score;
    }

    private boolean isSubtypeOf(TypeRef argType, TypeRef paramType, ClassInfo contextClass) {
        Optional<ClassInfo> argClass = resolveClassInfo(argType, contextClass);
        Optional<ClassInfo> paramClass = resolveClassInfo(paramType, contextClass);
        if (argClass.isEmpty() || paramClass.isEmpty()) {
            return false;
        }
        String targetFqn = paramClass.get().getFqn();
        for (ClassInfo sub : index.findAllSubtypes(targetFqn)) {
            if (sub.getFqn().equals(argClass.get().getFqn())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBoxedMatch(String a, String b) {
        return (a.equals("int") && (b.equals("Integer") || b.equals("long") || b.equals("Long") || b.equals("double") || b.equals("Double")))
                || (a.equals("Integer") && b.equals("int"))
                || (a.equals("long") && (b.equals("Long") || b.equals("double") || b.equals("Double")))
                || (a.equals("Long") && b.equals("long"))
                || (a.equals("boolean") && b.equals("Boolean"))
                || (a.equals("Boolean") && b.equals("boolean"))
                || (a.equals("double") && b.equals("Double"))
                || (a.equals("Double") && b.equals("double"))
                || (a.equals("float") && (b.equals("Float") || b.equals("double") || b.equals("Double")))
                || (a.equals("Float") && b.equals("float"))
                || (a.equals("char") && b.equals("Character"))
                || (a.equals("Character") && b.equals("char"));
    }

    private Optional<ClassInfo> resolveClassInfo(TypeRef typeRef, ClassInfo contextClass) {
        if (typeRef == null || typeRef.isUnknown() || typeRef.arrayDimensions() > 0) {
            return Optional.empty();
        }
        return index.resolveTypeName(typeRef.rawName(), contextClass);
    }

    private static String simpleTypeName(String raw) {
        if (raw == null) {
            return "";
        }
        int lastDot = raw.lastIndexOf('.');
        return lastDot >= 0 ? raw.substring(lastDot + 1) : raw;
    }

    private static List<ResolvedCallTarget> deduplicateTargets(List<ResolvedCallTarget> list) {
        Map<String, ResolvedCallTarget> unique = new LinkedHashMap<>();
        for (ResolvedCallTarget t : list) {
            String key = t.toClass() + "#" + t.toMethod() + "#"
                    + (t.targetMethod() != null ? t.targetMethod().declarationOrder() : 0);
            unique.putIfAbsent(key, t);
        }
        return new ArrayList<>(unique.values());
    }
}
