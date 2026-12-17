package finder.model;

import java.util.List;

public record CallNode(
        String fromClass,
        String fromMethod,
        String toClass,
        String toMethod,
        List<Long> callMethodLines,
        String viaInterface,
        boolean recursive,
        boolean truncated,
        List<CallNode> children
) {
    public CallNode {
        callMethodLines = callMethodLines == null ? List.of() : List.copyOf(callMethodLines);
        children = children == null ? List.of() : List.copyOf(children);
    }
}
