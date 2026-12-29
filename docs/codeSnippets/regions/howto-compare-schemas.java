public static void print(Schema oldSchema, Schema newSchema) {
    SchemaDiff diff = SchemaDiffer.compare(oldSchema, newSchema)
            .includeFieldLevel(true)
            .diff();

    diff.addedTypes()
            .forEach(type -> System.out.println("New type: " + type.getId()));
    diff.removedTypes()
            .forEach(type -> System.out.println("Removed: " + type.getId()));
    for (TypeDiff type : diff.typeDiffs().values()) {
        System.out.println("Changed type: " + type.reference().getId());
        type.removedFields()
                .forEach(field -> System.out.println("  " + field));
        type.addedFields()
                .forEach(field -> System.out.println("  " + field));
        type.modifiedFields()
                .forEach(field -> System.out.println("  " + field));
    }
}
