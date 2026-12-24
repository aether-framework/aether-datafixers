public final class MergeRecentFiles<T> implements DataFix<T> {
    @Override public String name() { return "merge-recent-files"; }
    @Override public DataVersion fromVersion() { return new DataVersion(1); }
    @Override public DataVersion toVersion() { return new DataVersion(2); }

    @Override
    public Dynamic<T> apply(TypeReference type, Dynamic<T> settings,
                            DataFixerContext context) {
        Optional<List<Dynamic<T>>> paths = list(settings, "recent");
        if (paths.isEmpty()) {
            return settings; // no list of files, nothing to merge
        }
        List<Dynamic<T>> lines = list(settings, "lines").orElse(List.of());
        List<Dynamic<T>> files = new ArrayList<>();
        for (Dynamic<T> path : paths.get()) {
            int i = files.size();
            Dynamic<T> file = settings.emptyMap().set("path", path);
            files.add(i < lines.size() ? file.set("line", lines.get(i)) : file);
        }
        return settings.remove("lines")
                .set("recent", settings.createList(files.stream()));
    }

    private Optional<List<Dynamic<T>>> list(Dynamic<T> data, String field) {
        return data.getOptional(field)
                .flatMap(value -> value.asListStream().result())
                .map(Stream::toList);
    }
}
