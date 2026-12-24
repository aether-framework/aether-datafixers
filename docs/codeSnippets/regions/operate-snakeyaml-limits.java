static Object readYaml(String text) throws IOException {
    LoaderOptions limits = new LoaderOptions();
    limits.setCodePointLimit(100_000);
    limits.setNestingDepthLimit(20);
    limits.setMaxAliasesForCollections(0);
    limits.setAllowDuplicateKeys(false);
    Object settings = new Yaml(new SafeConstructor(limits)).load(text);

    // The option above does not count aliases for single values.
    for (Event event : new Yaml(limits).parse(new StringReader(text))) {
        if (event instanceof AliasEvent) {
            throw new IOException("YAML aliases are not accepted.");
        }
    }
    return settings;
}
