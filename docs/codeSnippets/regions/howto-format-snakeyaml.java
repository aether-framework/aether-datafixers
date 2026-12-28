private static Yaml yaml() {
    DumperOptions style = new DumperOptions();
    style.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
    style.setNonPrintableStyle(DumperOptions.NonPrintableStyle.ESCAPE);
    style.setDereferenceAliases(true);
    return new Yaml(new SafeConstructor(new LoaderOptions()),
            new Representer(style), style);
}

public static String migrate(AetherDataFixer fixer, String text) {
    Object old = SnakeYamlOps.wrap(yaml().load(text));
    TaggedDynamic settings = new TaggedDynamic(
            new TypeReference("settings"),
            new Dynamic<>(SnakeYamlOps.INSTANCE, old));

    TaggedDynamic current = fixer.update(
            settings, new DataVersion(1), new DataVersion(2));
    return yaml().dump(SnakeYamlOps.unwrap(current.value().value()));
}
