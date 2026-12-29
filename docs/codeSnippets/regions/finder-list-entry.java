private static final Finder<?> FIRST_PATH = Finder.field("recent")
        .then(Finder.index(0))
        .then(Finder.field("path"));

static boolean hasRecentFile(Dynamic<?> settings) {
    return FIRST_PATH.getOptional(settings).isPresent();
}

static Dynamic<?> archive(Dynamic<?> settings) {
    return FIRST_PATH.update(settings, path -> {
        if (!path.isString()) {
            return path; // not a text: keep it
        }
        return path.createString("archive/" + path.asString().orElse(""));
    });
}
