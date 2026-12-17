package finder.model;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.util.SourcePositions;
import java.util.List;
import java.util.stream.Collectors;

public record MethodInfo(
        MethodKey key,
        String className,
        String name,
        int declarationOrder,
        List<ParamInfo> parameters,
        TypeRef returnType,
        boolean constructor,
        boolean isStatic,
        boolean isAbstract,
        boolean isDefault,
        boolean trivialAccessor,
        long declarationLine,
        MethodTree astNode,
        CompilationUnitTree compilationUnit,
        SourcePositions sourcePositions
) {
    public MethodInfo {
        parameters = parameters == null ? List.of() : List.copyOf(parameters);
    }

    public boolean hasBody() {
        return astNode != null && astNode.getBody() != null;
    }

    public boolean hasVarArgs() {
        return !parameters.isEmpty() && parameters.get(parameters.size() - 1).varArgs();
    }

    public boolean matchesArity(int argCount) {
        if (hasVarArgs()) {
            return argCount >= parameters.size() - 1;
        }
        return parameters.size() == argCount;
    }

    public String signature() {
        String paramList = parameters.stream()
                .map(ParamInfo::displayType)
                .collect(Collectors.joining(", "));
        return name + "(" + paramList + ")";
    }
}
