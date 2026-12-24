private static <T> Dynamic<T> renamePaths(Dynamic<T> settings) {
    Dynamic<T> files = settings.get("file");
    if (files == null) {
        return settings; // no file element at all
    }
    Optional<Stream<Dynamic<T>>> entries = files.asListStream().result();
    if (entries.isEmpty()) {
        return settings.set("file", rename(files)); // exactly one file
    }
    return settings.set("file", files.createList(
            entries.get().map(XmlRenameFilePath::rename)));
}

private static <T> Dynamic<T> rename(Dynamic<T> file) {
    Dynamic<T> path = file.get("path");
    return path == null ? file : file.remove("path").set("location", path);
}
