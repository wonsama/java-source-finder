package finder.model;

public record ParamInfo(
        String name,
        TypeRef type,
        boolean varArgs
) {
    public String displayType() {
        if (varArgs && type.arrayDimensions() > 0) {
            return type.elementType().displayName() + "...";
        }
        return type.displayName();
    }
}
