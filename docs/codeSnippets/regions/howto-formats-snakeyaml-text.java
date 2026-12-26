private static Yaml yaml() {
    DumperOptions style = new DumperOptions();
    style.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
    style.setNonPrintableStyle(DumperOptions.NonPrintableStyle.ESCAPE);
    Representer quoteNel = new Representer(style) {
        @Override
        protected Node representScalar(
                Tag tag, String value, DumperOptions.ScalarStyle how) {
            return super.representScalar(tag, value,
                    value.indexOf('\u0085') >= 0
                            ? DumperOptions.ScalarStyle.DOUBLE_QUOTED : how);
        }
    };
    return new Yaml(new SafeConstructor(new LoaderOptions()),
            quoteNel, style);
}

public static String dump(Object data) {
    String text = yaml().dump(data);
    return text.startsWith("\uFEFF") ? "---\n" + text : text;
}
