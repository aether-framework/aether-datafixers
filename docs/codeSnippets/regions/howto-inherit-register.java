public static void register(SchemaRegistry schemas) {
    Schema version1 = new Version1();
    schemas.register(version1);
    schemas.register(new Version2(version1));
}
