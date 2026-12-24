public static TaggedDynamic migrateOrReport(AetherDataFixer fixer,
                                            TaggedDynamic settings) {
    try {
        return fixer.update(settings, new DataVersion(1),
                fixer.currentVersion());
    } catch (FixException e) {
        System.out.println("Fix: " + e.getFixName());
        System.out.println("Cause: " + e.getCause().getMessage());
        return settings; // the old data is unchanged
    }
}
