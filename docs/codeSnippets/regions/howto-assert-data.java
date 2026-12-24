assertThat(settings)
        .isMap()
        .hasOnlyFields("theme", "fontSize", "zoom", "autoSave", "window",
                "recent")
        .doesNotHaveField("colorScheme")
        .hasStringField("theme", "dark")
        .hasIntField("fontSize", 14)
        .hasDoubleField("zoom", 1.25, 0.001)
        .hasBooleanField("autoSave", true);
