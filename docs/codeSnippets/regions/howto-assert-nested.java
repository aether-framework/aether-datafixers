assertThat(settings).field("window").hasIntField("width", 1280);
assertThat(settings).atPath("window.size.height").hasIntValue(800);
assertThat(settings).field("recent")
        .isList()
        .hasSize(2)
        .containsStringValues("notes.md", "todo.md");
assertThat(settings).field("recent").atIndex(0).hasStringValue("notes.md");
