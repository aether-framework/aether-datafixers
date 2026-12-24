static void print(Dynamic<?> settings) {
    Finder<?> firstFile = Finder.field("recent")
            .then(Finder.index(0))
            .then(Finder.field("path"));

    System.out.println("Found: " + firstFile.getOptional(settings).isPresent());

    Dynamic<?> changed = firstFile.update(settings,
            path -> path.createString("archive/" + path.asString().orElse("")));
    System.out.println(changed.value());
}
