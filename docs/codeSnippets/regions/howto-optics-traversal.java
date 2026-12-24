static final Traversal<List<Entry>, List<Entry>, Entry, Entry> EACH =
        Traversal.of("each", List::stream,
                (entries, change) -> entries.stream().map(change).toList());

static List<Entry> archiveAll(List<Entry> entries) {
    return EACH.modify(entries, SettingsOptics::archive);
}
