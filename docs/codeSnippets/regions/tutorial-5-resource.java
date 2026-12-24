    private static Path resource(String name) throws URISyntaxException {
        return Path.of(OldSettingsTest.class.getResource("/docs/tutorial/part5/" + name).toURI());
    }
}
