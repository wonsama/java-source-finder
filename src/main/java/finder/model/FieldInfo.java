package finder.model;

public record FieldInfo(
        String name,
        TypeRef type,
        boolean isStatic
) {
}
