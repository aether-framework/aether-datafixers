static void check(TypeTemplate template, Dynamic<?> data) {
    Type<?> type = template.apply(TypeFamily.empty());
    type.read(data).ifError(message ->
            System.out.println("Does not match: " + message));
}
