public static void print(DataFixerBootstrap migrations) {
    ConventionRules names = ConventionRules.builder()
            .typeNamePattern(Pattern.compile("[a-z]+"))
            .fieldNamePattern(Pattern.compile("[a-z]+([A-Z][a-z]+)*"))
            .treatViolationsAsErrors(true)
            .build();

    ValidationResult result = SchemaValidator.forBootstrap(migrations)
            .validateConventions()
            .withConventions(names)
            .validate();
    result.issues().forEach(System.out::println);
}
