public static JsonElement convert(String yamlText) {
    Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
    Object loaded = SnakeYamlOps.wrap(yaml.load(yamlText));

    Dynamic<Object> settings = new Dynamic<>(SnakeYamlOps.INSTANCE, loaded);
    return settings.convert(GsonOps.INSTANCE).value();
}
