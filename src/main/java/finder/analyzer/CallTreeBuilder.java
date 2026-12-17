package finder.analyzer;

import com.sun.source.tree.BlockTree;
import com.sun.source.tree.CatchTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ForLoopTree;
import com.sun.source.tree.IfTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.LineMap;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreeScanner;
import finder.index.ProjectIndex;
import finder.index.ProjectIndexer;
import finder.model.CallNode;
import finder.model.CallTreeResult;
import finder.model.ClassInfo;
import finder.model.MethodInfo;
import finder.model.MethodKey;
import finder.model.ParamInfo;
import finder.model.TypeRef;
import finder.resolver.TypeResolver;
import finder.resolver.TypeResolver.ResolvedCallTarget;
import finder.resolver.TypeResolver.Scope;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public final class CallTreeBuilder {

    private final ProjectIndex index;
    private final TypeResolver typeResolver;
    private final int maxDepth;
    private final Map<MethodKey, List<DirectEdge>> directEdgesCache = new HashMap<>();

    public CallTreeBuilder(ProjectIndex index, int maxDepth) {
        this.index = index;
        this.typeResolver = new TypeResolver(index);
        this.maxDepth = maxDepth;
    }

    public CallTreeResult build(ClassInfo startClass, MethodInfo startMethod) {
        Set<MethodKey> activeStack = new HashSet<>();
        activeStack.add(startMethod.key());

        List<CallNode> calls = exploreMethod(startClass, startMethod, activeStack, 1);

        CallTreeResult.RootInfo rootInfo = new CallTreeResult.RootInfo(
                startClass.getFqn(),
                startMethod.name(),
                startMethod.signature(),
                startMethod.declarationOrder(),
                startClass.getRelativeFilePath(),
                startMethod.declarationLine());
        return new CallTreeResult(rootInfo, calls);
    }

    private List<CallNode> exploreMethod(
            ClassInfo ownerClass,
            MethodInfo method,
            Set<MethodKey> activeStack,
            int depth) {
        if (method == null || !method.hasBody()) {
            return List.of();
        }

        List<DirectEdge> directEdges = directEdgesCache.computeIfAbsent(
                method.key(), k -> scanDirectEdges(ownerClass, method));
        if (directEdges.isEmpty()) {
            return List.of();
        }

        List<CallNode> children = new ArrayList<>(directEdges.size());
        for (DirectEdge edge : directEdges) {
            ResolvedCallTarget target = edge.target();
            List<Long> lines = edge.lines();

            MethodInfo targetMethod = target.targetMethod();
            MethodKey targetKey = targetMethod != null
                    ? targetMethod.key()
                    : new MethodKey(target.toClass(), target.toMethod(), 0);

            boolean isRecursive = activeStack.contains(targetKey);
            boolean isTruncated = !isRecursive && maxDepth > 0 && depth >= maxDepth
                    && targetMethod != null && targetMethod.hasBody();

            List<CallNode> nested = List.of();
            if (!isRecursive && !isTruncated && targetMethod != null && targetMethod.hasBody()) {
                ClassInfo targetOwner = index.getClassByFqn(targetMethod.className());
                if (targetOwner != null) {
                    activeStack.add(targetKey);
                    nested = exploreMethod(targetOwner, targetMethod, activeStack, depth + 1);
                    activeStack.remove(targetKey);
                }
            }

            children.add(new CallNode(
                    ownerClass.getFqn(),
                    method.name(),
                    target.toClass(),
                    target.toMethod(),
                    lines,
                    target.viaInterface(),
                    isRecursive,
                    isTruncated,
                    nested));
        }
        return children;
    }

    private List<DirectEdge> scanDirectEdges(ClassInfo ownerClass, MethodInfo method) {
        Scope rootScope = new Scope(null);
        for (ParamInfo param : method.parameters()) {
            rootScope.define(param.name(), param.type());
        }

        Map<EdgeKey, EdgeAccumulator> edgeMap = new LinkedHashMap<>();
        MethodBodyScanner scanner = new MethodBodyScanner(
                ownerClass,
                method.compilationUnit(),
                method.sourcePositions(),
                edgeMap);
        scanner.scan(method.astNode().getBody(), rootScope);

        if (edgeMap.isEmpty()) {
            return List.of();
        }

        List<EdgeAccumulator> orderedEdges = new ArrayList<>(edgeMap.values());
        orderedEdges.sort((a, b) -> {
            long lineA = a.lines.isEmpty() ? Long.MAX_VALUE : a.lines.first();
            long lineB = b.lines.isEmpty() ? Long.MAX_VALUE : b.lines.first();
            return Long.compare(lineA, lineB);
        });

        List<DirectEdge> result = new ArrayList<>(orderedEdges.size());
        for (EdgeAccumulator acc : orderedEdges) {
            result.add(new DirectEdge(acc.target, List.copyOf(acc.lines)));
        }
        return List.copyOf(result);
    }

    private record DirectEdge(ResolvedCallTarget target, List<Long> lines) {
    }

    private record EdgeKey(
            String toClass,
            String toMethod,
            int declarationOrder,
            String viaInterface) {
    }

    private static final class EdgeAccumulator {
        final ResolvedCallTarget target;
        final TreeSet<Long> lines = new TreeSet<>();

        EdgeAccumulator(ResolvedCallTarget target) {
            this.target = target;
        }
    }

    private final class MethodBodyScanner extends TreeScanner<Void, Scope> {
        private final ClassInfo contextClass;
        private final CompilationUnitTree cu;
        private final SourcePositions sourcePositions;
        private final LineMap lineMap;
        private final Map<EdgeKey, EdgeAccumulator> edgeMap;

        MethodBodyScanner(
                ClassInfo contextClass,
                CompilationUnitTree cu,
                SourcePositions sourcePositions,
                Map<EdgeKey, EdgeAccumulator> edgeMap) {
            this.contextClass = contextClass;
            this.cu = cu;
            this.sourcePositions = sourcePositions;
            this.lineMap = cu != null ? cu.getLineMap() : null;
            this.edgeMap = edgeMap;
        }

        @Override
        public Void visitBlock(BlockTree node, Scope scope) {
            return super.visitBlock(node, new Scope(scope));
        }

        @Override
        public Void visitIf(IfTree node, Scope scope) {
            // Condition + then share a child scope so JDK 17 instanceof pattern variables
            // stay visible in then-branch
            Scope thenScope = new Scope(scope);
            scan(node.getCondition(), thenScope);
            scan(node.getThenStatement(), thenScope);
            if (node.getElseStatement() != null) {
                scan(node.getElseStatement(), new Scope(scope));
            }
            return null;
        }

        @Override
        public Void visitForLoop(ForLoopTree node, Scope scope) {
            return super.visitForLoop(node, new Scope(scope));
        }

        @Override
        public Void visitEnhancedForLoop(EnhancedForLoopTree node, Scope scope) {
            Scope loopScope = new Scope(scope);
            VariableTree varTree = node.getVariable();
            boolean isVar = varTree.getType() == null || ProjectIndexer.toTypeRef(varTree.getType()).isVar();
            if (isVar) {
                TypeRef iterType = typeResolver.inferExpressionType(node.getExpression(), contextClass, scope);
                TypeRef elemType = iterType.elementType();
                loopScope.define(varTree.getName().toString(), elemType);
            } else {
                loopScope.define(varTree.getName().toString(), ProjectIndexer.toTypeRef(varTree.getType()));
            }
            scan(node.getExpression(), scope);
            scan(node.getStatement(), loopScope);
            return null;
        }

        @Override
        public Void visitTry(TryTree node, Scope scope) {
            return super.visitTry(node, new Scope(scope));
        }

        @Override
        public Void visitCatch(CatchTree node, Scope scope) {
            return super.visitCatch(node, new Scope(scope));
        }

        @Override
        public Void visitLambdaExpression(LambdaExpressionTree node, Scope scope) {
            Scope lambdaScope = new Scope(scope);
            for (VariableTree param : node.getParameters()) {
                if (param.getType() != null) {
                    TypeRef paramType = ProjectIndexer.toTypeRef(param.getType());
                    if (!paramType.isVar() && !paramType.isUnknown()) {
                        lambdaScope.define(param.getName().toString(), paramType);
                    }
                }
            }
            scan(node.getBody(), lambdaScope);
            return null;
        }

        @Override
        public Void visitVariable(VariableTree node, Scope scope) {
            boolean isVar = node.getType() == null || ProjectIndexer.toTypeRef(node.getType()).isVar();
            if (isVar) {
                if (node.getInitializer() != null) {
                    TypeRef inferred = typeResolver.inferExpressionType(node.getInitializer(), contextClass, scope);
                    scope.define(node.getName().toString(), inferred);
                }
            } else {
                TypeRef declared = ProjectIndexer.toTypeRef(node.getType());
                if (!declared.isUnknown()) {
                    scope.define(node.getName().toString(), declared);
                }
            }
            return super.visitVariable(node, scope);
        }

        @Override
        public Void visitClass(ClassTree node, Scope scope) {
            // Anonymous / local class inside method body: scan its members within a fresh
            // child scope
            return super.visitClass(node, new Scope(scope));
        }

        @Override
        public Void visitMethodInvocation(MethodInvocationTree node, Scope scope) {
            // Scan receiver and arguments first so same-line chained calls keep natural
            // left-to-right order
            super.visitMethodInvocation(node, scope);
            long line = getLineNumber(node);
            List<ResolvedCallTarget> targets = typeResolver.resolveMethodInvocation(node, contextClass, scope);
            for (ResolvedCallTarget target : targets) {
                recordEdge(target, line);
            }
            return null;
        }

        @Override
        public Void visitMemberReference(MemberReferenceTree node, Scope scope) {
            long line = getLineNumber(node);
            List<ResolvedCallTarget> targets = typeResolver.resolveMemberReference(node, contextClass, scope);
            for (ResolvedCallTarget target : targets) {
                recordEdge(target, line);
            }
            return super.visitMemberReference(node, scope);
        }

        private void recordEdge(ResolvedCallTarget target, long line) {
            if ("<init>".equals(target.toMethod())) {
                return;
            }
            int declOrder = target.targetMethod() != null ? target.targetMethod().declarationOrder() : 0;
            EdgeKey key = new EdgeKey(
                    target.toClass(),
                    target.toMethod(),
                    declOrder,
                    target.viaInterface());
            EdgeAccumulator acc = edgeMap.computeIfAbsent(key, k -> new EdgeAccumulator(target));
            if (line > 0) {
                acc.lines.add(line);
            }
        }

        private long getLineNumber(Tree node) {
            if (cu == null || sourcePositions == null || lineMap == null) {
                return -1;
            }
            // For chained calls like a()\n .b(), getStartPosition on MemberSelect points to
            // `a`,
            // while for the actual invocation line we prefer the end of methodSelect or
            // start of node.
            long pos = sourcePositions.getStartPosition(cu, node);
            if (node instanceof MethodInvocationTree inv
                    && inv.getMethodSelect() instanceof com.sun.source.tree.MemberSelectTree ms) {
                long endOfRecv = sourcePositions.getEndPosition(cu, ms.getExpression());
                long endOfSelect = sourcePositions.getEndPosition(cu, ms);
                if (endOfSelect > 0 && endOfRecv > 0 && endOfSelect > endOfRecv) {
                    // Use the line of the method name itself (handles multiline fluent chains
                    // accurately!)
                    pos = endOfSelect - 1;
                }
            }
            return pos >= 0 ? lineMap.getLineNumber(pos) : -1;
        }
    }
}
