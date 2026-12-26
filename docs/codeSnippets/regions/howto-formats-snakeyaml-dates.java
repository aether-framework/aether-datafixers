private static Yaml yaml() {
    DumperOptions style = new DumperOptions();
    style.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
    style.setNonPrintableStyle(DumperOptions.NonPrintableStyle.ESCAPE);
    Resolver datesAsText = new Resolver() {
        @Override
        public void addImplicitResolver(
                Tag tag, Pattern regexp, String first, int limit) {
            if (!Tag.TIMESTAMP.equals(tag)) {
                super.addImplicitResolver(tag, regexp, first, limit);
            }
        }
    };
    return new Yaml(new SafeConstructor(new LoaderOptions()),
            new Representer(style), style, datesAsText);
}
