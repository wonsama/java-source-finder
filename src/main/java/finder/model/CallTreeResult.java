package finder.model;

import java.util.List;

public record CallTreeResult(
        RootInfo root,
        List<CallNode> calls
) {
    public CallTreeResult {
        calls = calls == null ? List.of() : List.copyOf(calls);
    }

    public record RootInfo(
            String className,
            String methodName,
            String signature,
            int overloadIndex,
            String filePath,
            long declarationLine
    ) {
    }
}
