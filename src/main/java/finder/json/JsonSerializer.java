package finder.json;

import finder.model.CallNode;
import finder.model.CallTreeResult;
import java.util.List;

public final class JsonSerializer {

    private static final String INDENT_UNIT = "  ";
    private static final String[] INDENT_CACHE = new String[64];

    static {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < INDENT_CACHE.length; i++) {
            INDENT_CACHE[i] = sb.toString();
            sb.append(INDENT_UNIT);
        }
    }

    private JsonSerializer() {
    }

    public static String toJson(CallTreeResult result) {
        StringBuilder sb = new StringBuilder(16384);
        sb.append("{\n");
        appendIndent(sb, 1).append("\"root\": ");
        appendRoot(sb, result.root(), 1);
        sb.append(",\n");
        appendIndent(sb, 1).append("\"calls\": ");
        appendCallList(sb, result.calls(), 1);
        sb.append("\n}");
        return sb.toString();
    }

    private static void appendRoot(StringBuilder sb, CallTreeResult.RootInfo root, int level) {
        sb.append("{\n");
        appendStringField(sb, "className", root.className(), level + 1, true);
        appendStringField(sb, "methodName", root.methodName(), level + 1, true);
        appendStringField(sb, "signature", root.signature(), level + 1, true);
        appendNumberField(sb, "overloadIndex", root.overloadIndex(), level + 1, true);
        appendStringField(sb, "filePath", root.filePath(), level + 1, true);
        appendNumberField(sb, "declarationLine", root.declarationLine(), level + 1, false);
        appendIndent(sb, level).append('}');
    }

    private static void appendCallList(StringBuilder sb, List<CallNode> nodes, int level) {
        if (nodes.isEmpty()) {
            sb.append("[]");
            return;
        }
        sb.append("[\n");
        for (int i = 0; i < nodes.size(); i++) {
            appendIndent(sb, level + 1);
            appendCallNode(sb, nodes.get(i), level + 1);
            if (i < nodes.size() - 1) {
                sb.append(',');
            }
            sb.append('\n');
        }
        appendIndent(sb, level).append(']');
    }

    private static void appendCallNode(StringBuilder sb, CallNode node, int level) {
        sb.append("{\n");
        appendStringField(sb, "fromClass", node.fromClass(), level + 1, true);
        appendStringField(sb, "toClass", node.toClass(), level + 1, true);
        appendStringField(sb, "fromMethod", node.fromMethod(), level + 1, true);
        appendStringField(sb, "toMethod", node.toMethod(), level + 1, true);
        appendLongListField(sb, "callMethodLines", node.callMethodLines(), level + 1, true);
        if (node.viaInterface() != null) {
            appendStringField(sb, "viaInterface", node.viaInterface(), level + 1, true);
        }
        appendBooleanField(sb, "recursive", node.recursive(), level + 1, true);
        appendBooleanField(sb, "truncated", node.truncated(), level + 1, true);
        appendIndent(sb, level + 1).append("\"children\": ");
        appendCallList(sb, node.children(), level + 1);
        sb.append('\n');
        appendIndent(sb, level).append('}');
    }

    private static void appendStringField(StringBuilder sb, String key, String value, int level, boolean comma) {
        appendIndent(sb, level).append('"').append(key).append("\": ");
        if (value == null) {
            sb.append("null");
        } else {
            sb.append('"').append(escape(value)).append('"');
        }
        if (comma) {
            sb.append(',');
        }
        sb.append('\n');
    }

    private static void appendNumberField(StringBuilder sb, String key, long value, int level, boolean comma) {
        appendIndent(sb, level).append('"').append(key).append("\": ").append(value);
        if (comma) {
            sb.append(',');
        }
        sb.append('\n');
    }

    private static void appendBooleanField(StringBuilder sb, String key, boolean value, int level, boolean comma) {
        appendIndent(sb, level).append('"').append(key).append("\": ").append(value);
        if (comma) {
            sb.append(',');
        }
        sb.append('\n');
    }

    private static void appendLongListField(StringBuilder sb, String key, List<Long> values, int level, boolean comma) {
        appendIndent(sb, level).append('"').append(key).append("\": [");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(values.get(i));
        }
        sb.append(']');
        if (comma) {
            sb.append(',');
        }
        sb.append('\n');
    }

    private static StringBuilder appendIndent(StringBuilder sb, int level) {
        if (level < INDENT_CACHE.length) {
            return sb.append(INDENT_CACHE[level]);
        }
        sb.append(INDENT_CACHE[INDENT_CACHE.length - 1]);
        for (int i = INDENT_CACHE.length - 1; i < level; i++) {
            sb.append(INDENT_UNIT);
        }
        return sb;
    }

    public static String escape(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        // Fast-path: check if any character needs escaping before allocating StringBuilder
        int len = text.length();
        int firstSpecial = -1;
        for (int i = 0; i < len; i++) {
            char c = text.charAt(i);
            if (c == '"' || c == '\\' || c < 0x20) {
                firstSpecial = i;
                break;
            }
        }
        if (firstSpecial < 0) {
            return text;
        }

        StringBuilder sb = new StringBuilder(len + 8);
        sb.append(text, 0, firstSpecial);
        for (int i = firstSpecial; i < len; i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
