@Override
public void registerFixes(FixRegistrar fixes) {
    fixes.register(SETTINGS, new AutoSaveToBoolean(schemas)); // unchanged
    fixes.register(SETTINGS, new AutoSaveOffToBoolean(schemas));
}
