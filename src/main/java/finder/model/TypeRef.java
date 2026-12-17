package finder.model;

import java.util.List;

public record TypeRef(
        String rawName,
        List<TypeRef> typeArguments,
        int arrayDimensions
) {
    public static final TypeRef VOID = new TypeRef("void", List.of(), 0);
    public static final TypeRef UNKNOWN = new TypeRef("", List.of(), 0);

    public TypeRef {
        rawName = rawName == null ? "" : rawName;
        typeArguments = typeArguments == null ? List.of() : List.copyOf(typeArguments);
    }

    public boolean isVar() {
        return "var".equals(rawName) && arrayDimensions == 0;
    }

    public boolean isVoid() {
        return "void".equals(rawName) && arrayDimensions == 0;
    }

    public boolean isUnknown() {
        return rawName.isEmpty();
    }

    public boolean isBoolean() {
        return ("boolean".equals(rawName) || "Boolean".equals(rawName) || "java.lang.Boolean".equals(rawName))
                && arrayDimensions == 0;
    }

    public TypeRef elementType() {
        if (arrayDimensions > 0) {
            return new TypeRef(rawName, typeArguments, arrayDimensions - 1);
        }
        if (!typeArguments.isEmpty()) {
            return typeArguments.get(0);
        }
        return UNKNOWN;
    }

    public String displayName() {
        if (rawName.isEmpty()) {
            return "?";
        }
        StringBuilder sb = new StringBuilder(rawName);
        if (!typeArguments.isEmpty()) {
            sb.append('<');
            for (int i = 0; i < typeArguments.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(typeArguments.get(i).displayName());
            }
            sb.append('>');
        }
        for (int i = 0; i < arrayDimensions; i++) {
            sb.append("[]");
        }
        return sb.toString();
    }
}
