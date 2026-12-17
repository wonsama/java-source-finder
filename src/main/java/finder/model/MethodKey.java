package finder.model;

public record MethodKey(
        String className,
        String methodName,
        int declarationOrder
) {
}
