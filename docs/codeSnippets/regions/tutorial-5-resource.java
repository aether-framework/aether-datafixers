private static Path resource(String name) throws URISyntaxException {
    String path = "/old-settings/" + name;
    return Path.of(OldSettingsTest.class.getResource(path).toURI());
}
