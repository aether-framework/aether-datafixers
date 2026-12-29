private static final Pattern DECIMAL =
        Pattern.compile("[-+]?[0-9]*\\.?[0-9]*([eE][-+]?[0-9]+)?");

static final class ExactDecimals extends SafeConstructor {
    ExactDecimals() {
        super(new LoaderOptions());
        yamlConstructors.put(Tag.FLOAT, new ConstructYamlFloat() {
            @Override
            public Object construct(Node node) {
                Double value = (Double) super.construct(node);
                String text = constructScalar((ScalarNode) node)
                        .replace("_", "");
                if (value.isNaN() || !DECIMAL.matcher(text).matches()) {
                    return value; // .nan, .inf, 1:30
                }
                BigDecimal exact = new BigDecimal(text);
                boolean fits = exact.signum() == 0
                        || Double.isFinite(value) && exact.compareTo(
                                new BigDecimal(value.toString())) == 0;
                return fits ? value : exact;
            }
        });
    }
}

private static Yaml yaml() {
    DumperOptions style = new DumperOptions();
    style.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
    return new Yaml(new ExactDecimals(), new Representer(style), style);
}
