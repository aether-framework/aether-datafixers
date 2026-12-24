sealed interface Entry permits FileEntry, ProjectEntry {
}

record FileEntry(String path) implements Entry {
}

record ProjectEntry(String folder) implements Entry {
}

static final Prism<Entry, Entry, FileEntry, FileEntry> FILE = Prism.of("file",
        entry -> entry instanceof FileEntry file
                ? Optional.of(file)
                : Optional.empty(),
        file -> file);

static Entry archive(Entry entry) {
    return FILE.modify(entry, file -> new FileEntry("archive/" + file.path()));
}
